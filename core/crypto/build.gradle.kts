import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The Lazysodium adapter is shared with the app (which compiles it against lazysodium-android);
// here only the tests use it, so it stays out of the module's own classes.
sourceSets.named("test") {
    kotlin.srcDir("src/lazysodium/kotlin")
}

dependencies {
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
    // libsodium on the JVM (bundled native builds); the app uses lazysodium-android.
    testImplementation(libs.lazysodium.java)
    testImplementation(libs.jna)
}

// lazysodium-java 5.2 is built for Java 21; only the tests use it, and they run on JDK 21 (.env).
listOf("testCompileClasspath", "testRuntimeClasspath").forEach { name ->
    configurations.named(name) {
        attributes { attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 21) }
    }
}
