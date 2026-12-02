-dontwarn io.github.libxposed.api.**

# Xposed / LSPosed module entrypoints & manifest components
-keep class dev.weliquid.xposed.** { *; }
-keep class dev.weliquid.MainActivity { *; }
-keep class dev.weliquid.WexStore { *; }
-keep class dev.weliquid.WexCallback { *; }
-keep class dev.weliquid.core.** { *; }
-keep class dev.weliquid.feature.** { *; }

# DexKit JNI / reflective query APIs
-keep class org.luckypray.dexkit.** { *; }

# Compose UI entrypoints & vendored enums
-keep class dev.weliquid.compose.SidePanelUi { public *; }
-keep class dev.weliquid.compose.SettingsUi { public *; }
-keep class dev.weliquid.compose.DesktopUi { public *; }
-keep class androidx.compose.runtime.Composer { *; }
-keep class kotlin.Unit { *; }
-keep enum dev.weliquid.sidepanel.vendor.wekit.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepattributes Signature,InnerClasses,EnclosingMethod
