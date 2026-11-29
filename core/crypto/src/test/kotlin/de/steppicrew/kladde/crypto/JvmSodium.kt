package de.steppicrew.kladde.crypto

import com.goterl.lazysodium.SodiumJava

private val native by lazy { SodiumJava() }

/** [LazySodium] on the JVM: lazysodium-java bundles libsodium for the desktop. */
class JvmSodium : Sodium by LazySodium(native)
