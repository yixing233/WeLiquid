package android.content;

import android.content.res.Resources;

public class Context {
    public static final String CLIPBOARD_SERVICE = "clipboard";
    public static final String ACTIVITY_SERVICE = "activity";
    private final Resources resources = new Resources();
    private final android.content.pm.PackageManager packages = new android.content.pm.PackageManager();
    private final ClipboardManager clipboard = new ClipboardManager();
    private final android.app.ActivityManager activityManager = new android.app.ActivityManager();

    public Resources getResources() { return resources; }
    public android.content.res.AssetManager getAssets() { return new android.content.res.AssetManager(); }
    public android.content.pm.PackageManager getPackageManager() { return packages; }
    public String getPackageName() { return "dev.mindlink"; }
    public android.content.pm.ApplicationInfo getApplicationInfo() { return new android.content.pm.ApplicationInfo(); }
    public Object getSystemService(String name) {
        if (CLIPBOARD_SERVICE.equals(name)) return clipboard;
        if (ACTIVITY_SERVICE.equals(name)) return activityManager;
        return null;
    }
}
