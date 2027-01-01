# Keep Kotlin coroutines & Compose essentials
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# Keep PTP core model & USB classes from aggressive obfuscation if needed for diagnostics
-keep class com.muratgul.xt5tether.ptp.** { *; }
