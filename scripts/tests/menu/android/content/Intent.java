package android.content;

public class Intent {
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public static final String ACTION_MAIN = "android.intent.action.MAIN";
    public static final String CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER";
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    public static final int FLAG_ACTIVITY_MULTIPLE_TASK = 0x08000000;
    public static final int FLAG_ACTIVITY_CLEAR_TASK = 0x00008000;
    public static final int FLAG_ACTIVITY_RESET_TASK_IF_NEEDED = 0x00200000;
    public static final int FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS = 0x00800000;
    public static final int FLAG_ACTIVITY_NO_ANIMATION = 0x00010000;
    public final String action;
    public final android.net.Uri uri;
    public String pkg, cls;
    public int flags;
    public final java.util.List<String> categories = new java.util.ArrayList<>();
    private final java.util.Map<String, android.os.Bundle> bundles = new java.util.HashMap<>();
    public Intent(String action) { this(action, null); }
    public Intent(String action, android.net.Uri uri) { this.action = action; this.uri = uri; }
    public String getAction() { return action; }
    public Intent setClassName(String pkg, String cls) { this.pkg = pkg; this.cls = cls; return this; }
    public Intent addFlags(int flags) { this.flags |= flags; return this; }
    public Intent addCategory(String category) { categories.add(category); return this; }
    public Intent putExtra(String name, android.os.Bundle value) { bundles.put(name, value); return this; }
    public android.os.Bundle getBundleExtra(String name) { return bundles.get(name); }
}
