package android.content.pm;

public class PackageManager {
    public static final int PERMISSION_GRANTED = 0;
    public final java.util.Map<String, PackageInfo> packages = new java.util.HashMap<>();
    public final java.util.Map<String, ApplicationInfo> apps = new java.util.HashMap<>();
    public PackageManager() {
        packages.put("dev.weliquid", new PackageInfo("1.0.0", 1));
        apps.put("dev.weliquid", new ApplicationInfo());
    }
    public ApplicationInfo getApplicationInfo(String name, int flags) throws NameNotFoundException {
        ApplicationInfo info = apps.get(name);
        if (info == null) throw new NameNotFoundException();
        return info;
    }
    public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
        PackageInfo info = packages.get(name);
        if (info == null) throw new NameNotFoundException();
        return info;
    }
    public android.content.Intent getLaunchIntentForPackage(String name) {
        return packages.containsKey(name) ? new android.content.Intent(name) : null;
    }
    public android.graphics.drawable.Drawable getApplicationIcon(String name) throws NameNotFoundException { getPackageInfo(name,0);return new android.graphics.drawable.ColorDrawable(0xFF2C6E49); }
    public static class NameNotFoundException extends Exception {}
}
