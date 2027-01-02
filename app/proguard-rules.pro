# Keep Kotlin coroutines & Compose essentials
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# Keep PTP core model, Wi-Fi & Recipe Studio classes from aggressive obfuscation
-keep class com.muratgul.xt5tether.ptp.** { *; }
-keep class com.muratgul.xt5tether.wifi.** { *; }
-keep class com.muratgul.xt5tether.recipe.** { *; }

# Keep enum names persisted via valueOf/name in SharedPreferences
-keep enum com.muratgul.xt5tether.ui.theme.AppThemeMode { *; }
