-dontwarn io.github.libxposed.api.**

# Xposed / LSPosed module entrypoints & manifest components
-keep class dev.mindlink.xposed.** { *; }
-keep class wex.ui.core.MainActivity { *; }
-keep class wex.ui.core.WexStore { *; }
-keep class wex.ui.core.WexCallback { *; }
-keep class wex.ui.core.xposed.** { *; }
-keep class wex.ui.core.feature.** { *; }

# DexKit JNI / reflective query APIs
-keep class org.luckypray.dexkit.** { *; }

# Compose UI entrypoints & vendored enums
-keep class dev.mindlink.compose.SidePanelUi { public *; }
-keep class dev.mindlink.compose.SettingsUi { public *; }
-keep class dev.mindlink.compose.DesktopUi { public *; }
-keep class androidx.compose.runtime.Composer { *; }
-keep class kotlin.Unit { *; }
-keep enum dev.mindlink.sidepanel.vendor.wekit.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepattributes Signature,InnerClasses,EnclosingMethod
