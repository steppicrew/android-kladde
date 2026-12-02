# R8 rules for the release build. Libraries that ship their own rules (SQLCipher, Room,
# kotlinx.serialization, AndroidX) need nothing here.

# libsodium through Lazysodium and JNA: JNA binds native functions to Java methods by name and
# builds structures and callbacks by reflection, so neither may be renamed or removed. Without
# these the release build crashes when it creates or opens the vault.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class com.goterl.lazysodium.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**

# Stack traces in the Play Console stay readable with the uploaded mapping file.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
