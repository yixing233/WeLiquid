package android.app;

public class Activity extends android.content.Context {
    private final android.view.Window window = new android.view.Window(this);
    private final android.window.OnBackInvokedDispatcher back = new android.window.OnBackInvokedDispatcher();
    public android.window.OnBackInvokedDispatcher getOnBackInvokedDispatcher() { return back; }
    public void setContentView(android.view.View view) { ((android.view.ViewGroup)window.getDecorView()).removeAllViews(); ((android.view.ViewGroup)window.getDecorView()).addView(view); }
    private boolean finishing, destroyed;
    public boolean throwOnStart;
    public int transitionCalls, finishedTasks;
    private android.content.Intent intent;
    public final java.util.List<android.content.Intent> launches = new java.util.ArrayList<>();
    public android.view.Window getWindow() { return window; }
    public ClassLoader getClassLoader() { return getClass().getClassLoader(); }
    public void setIntent(android.content.Intent value) { intent = value; }
    public android.content.Intent getIntent() { return intent; }
    public void startActivity(android.content.Intent intent) {
        if (throwOnStart) throw new RuntimeException("startActivity blocked in test");
        launches.add(intent);
    }
    public void overridePendingTransition(int enterAnim, int exitAnim) { transitionCalls++; }
    public boolean isFinishing() { return finishing; }
    public boolean isDestroyed() { return destroyed; }
    public void finish() { finishing = true; }
    public void finishAffinity() { finishing = true; }
    public void finishAndRemoveTask() { finishing = true; finishedTasks++; }
    public void onResume() {}
    public void onPause() {}
    public void onDestroy() { destroyed = true; }
    public void destroyForTest() { destroyed = true; }
}
