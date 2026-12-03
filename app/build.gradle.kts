import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.play.publisher)
}

/*
 * Signing and publishing secrets live in .env (gitignored, see .env.sample). ./gw exports it;
 * reading the file as well keeps a bare ./gradlew working. Without a keystore (a fresh clone, CI)
 * release falls back to debug signing so the project always builds; Play rejects such a bundle,
 * and ./scripts/check-keystore.sh verifies the real key before a release.
 */
val dotEnv =
    Properties().apply {
        rootProject
            .file(".env")
            .takeIf { it.isFile }
            ?.inputStream()
            ?.use { load(it) }
    }

// Quotes stripped as the shell does when ./gw sources .env, which Properties would keep.
// $HOME is expanded too, as the shell would, for a bare ./gradlew.
fun env(key: String): String? =
    (
        System.getenv(key) ?: dotEnv
            .getProperty(key)
            ?.trim()
            ?.removeSurrounding("\"")
            ?.removeSurrounding("'")
    )?.replace("\$HOME", System.getProperty("user.home"))
        ?.takeIf { it.isNotBlank() }

val releaseKeystore = env("KEYSTORE_PATH")?.let(::file)?.takeIf { it.isFile }

play {
    // Uploads are opt-in: without a service account this stays inert rather than failing.
    val serviceAccount = env("PLAY_SERVICE_ACCOUNT_JSON")
    enabled.set(serviceAccount != null)
    if (serviceAccount != null) serviceAccountCredentials.set(file(serviceAccount))
    defaultToAppBundles.set(true)
    // Internal unless overridden (-Pplay.track=production), so a bare publish never goes public.
    track.set(providers.gradleProperty("play.track").orElse("internal"))
}

android {
    namespace = "de.steppicrew.kladde"
    compileSdk {
        // 37.1 or later: current AndroidX (Compose 1.13) needs it.
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "de.steppicrew.kladde"
        minSdk = 26
        targetSdk = 37
        versionCode = 4
        versionName = "1.0.2"
        // The languages Kladde is translated into (res/xml/locales_config.xml lists the same).
        // Without this the APK also carries some eighty AndroidX translations it never shows.
        androidResources.localeFilters +=
            listOf("en", "de", "es", "fr", "it", "pt-rBR", "nl", "pl", "tr", "ru", "ja", "ko", "zh-rCN", "zh-rTW", "hi", "in", "ar")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // core/crypto's Lazysodium adapter, compiled here against lazysodium-android.
    sourceSets.getByName("main") {
        kotlin.directories.add("$rootDir/core/crypto/src/lazysodium/kotlin")
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = env("KEYSTORE_PASSWORD")
                keyAlias = env("KEY_ALIAS")
                keyPassword = env("KEY_PASSWORD") ?: env("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // R8 removes the unused bulk of Compose, Guava and Health Connect (dex ~32 MB before).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Required by ADX (java.time below API 26 in its own minSdk).
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":integration:adx"))
    implementation(project(":feature:routines"))
    implementation(project(":feature:diary"))
    implementation(project(":core:crypto"))
    // Lazysodium pulls in JNA's desktop jar; Android needs JNA's aar with its native part.
    implementation(libs.lazysodium.android) { exclude(group = "net.java.dev.jna") }
    implementation(variantOf(libs.jna) { artifactType("aar") })
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    debugImplementation(libs.compose.ui.tooling)
    // The debug-only sleep:demo command writes a made-up night into Health Connect.
    debugImplementation(libs.health.connect.client)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

// ADX is built from a source checkout shared with Beer Counter (settings.gradle.kts). Debug builds take
// it as it is, half-edited files included. A release must be rebuildable, so before any work its ADX has
// to be committed and on origin/main; each artefact this run built gets a <artefact>.adx-commit record.
val adxDir = file(gradle.extra["adxDir"] as String)
val releaseTasks = setOf(":app:bundleRelease", ":app:assembleRelease")
val releaseStarted = System.currentTimeMillis()

fun adxGit(vararg args: String): String {
    val process = ProcessBuilder("git", "-C", adxDir.path, *args).redirectErrorStream(true).start()
    val out =
        process.inputStream
            .bufferedReader()
            .readText()
            .trim()
    if (process.waitFor() != 0) throw GradleException("git ${args.joinToString(" ")} in $adxDir failed:\n$out")
    return out
}

gradle.taskGraph.whenReady {
    if (releaseTasks.none { hasTask(it) }) return@whenReady
    if (!adxDir.resolve(".git").exists()) throw GradleException("ADX checkout not found at $adxDir: set ADX_DIR (see .env.sample).")
    val dirty = adxGit("status", "--short", "--untracked-files=no")
    if (dirty.isNotEmpty()) throw GradleException("ADX at $adxDir has uncommitted changes; commit them before a release build:\n$dirty")
    adxGit("fetch", "--quiet", "origin", "main")
    val pushed = ProcessBuilder("git", "-C", adxDir.path, "merge-base", "--is-ancestor", "HEAD", "origin/main").start().waitFor() == 0
    val short = adxGit("rev-parse", "--short", "HEAD")
    if (!pushed) throw GradleException("ADX commit $short is not on origin/main; push it before a release build.")
    logger.lifecycle("ADX $short from $adxDir")
}

tasks.matching { it.path in releaseTasks }.configureEach {
    doLast {
        val commit = adxGit("rev-parse", "HEAD")
        layout.buildDirectory
            .dir("outputs")
            .get()
            .asFile
            .walk()
            .filter { (it.extension == "aab" || it.extension == "apk") && "release" in it.path && it.lastModified() >= releaseStarted }
            .forEach { File("${it.path}.adx-commit").writeText("$commit\n") }
    }
}
