package de.steppicrew.kladde.vault

import com.goterl.lazysodium.SodiumAndroid
import de.steppicrew.kladde.crypto.LazySodium
import de.steppicrew.kladde.crypto.Sodium

private val native by lazy { SodiumAndroid() }

/** [LazySodium] on Android: lazysodium-android bundles libsodium for each ABI. */
class AndroidSodium : Sodium by LazySodium(native)
