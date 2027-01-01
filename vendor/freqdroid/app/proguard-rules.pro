# JNA — uses reflection internally to load native methods and bind callbacks.
# Without these rules, lazysodium throws on first call (LazySodium parent class
# gets stripped, JNA classes get renamed and can't be found by Class.forName).
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-dontwarn java.awt.**
-dontwarn javax.swing.**

# Lazysodium — JNA bindings for libsodium; classes referenced by name.
-keep class com.goterl.lazysodium.** { *; }
-keepclassmembers class com.goterl.lazysodium.** { *; }

# GlitchTip groups crashes by exception type: keep our own Throwables' names
-keepnames class com.codeskraps.** extends java.lang.Throwable
