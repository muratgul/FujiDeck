# Keep Kotlin coroutines & Compose essentials
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# Keep PTP core model & Wi-Fi classes from aggressive obfuscation for diagnostics
-keep class com.muratgul.xt5tether.ptp.** { *; }
-keep class com.muratgul.xt5tether.wifi.** { *; }

# Keep enum names persisted via valueOf/name in SharedPreferences
-keep enum com.muratgul.xt5tether.ui.theme.AppThemeMode { *; }
