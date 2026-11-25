# Payload entry and runtime names are loaded by string from the host loader.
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
