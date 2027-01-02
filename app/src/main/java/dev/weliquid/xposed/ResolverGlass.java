package dev.weliquid.xposed;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.WeakHashMap;

/** System-owned Xiaomi chooser sheets opened by WeChat. No WeChat runtime in this process. */
final class ResolverGlass implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    static final String PACKAGE = "com.android.intentresolver";
    private static final WeakHashMap<Activity, Boolean> ATTACHED = new WeakHashMap<>();
    private final View root;
    private final IdentityHashMap<View, Surface> surfaces = new IdentityHashMap<>();
    private View panel;
    private ViewTreeObserver observer;
    private boolean failed, logged;

    static boolean isResolverProcess(String process) {
        return PACKAGE.equals(process) || process != null && process.startsWith(PACKAGE + ":");
    }

    static void install() {
        XposedBridge.hookAllMethods(Activity.class, "onPostCreate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) { attach((Activity) p.thisObject); }
        });
        XposedBridge.hookAllMethods(Activity.class, "onPostResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) { attach((Activity) p.thisObject); }
        });
    }

    private static void attach(Activity activity) {
        if (ATTACHED.containsKey(activity) || !PACKAGE.equals(activity.getPackageName())
                || activity.getWindow() == null) return;
        String name = activity.getClass().getName();
        if (!name.endsWith(".ChooserActivity") && !name.endsWith(".ResolverActivity")) return;
        try {
            Method caller = Activity.class.getDeclaredMethod("getLaunchedFromPackage");
            caller.setAccessible(true);
            if (!"com.tencent.mm".equals(caller.invoke(activity))) return;
            View root = activity.getWindow().getDecorView();
            new ResolverGlass(root);
            ATTACHED.put(activity, true);
        } catch (ReflectiveOperationException | RuntimeException error) {
            XposedBridge.log("ResolverGlass: caller unavailable " + error.getClass().getSimpleName());
        }
    }

    private ResolverGlass(View root) {
        this.root = root;
        root.addOnAttachStateChangeListener(this);
        if (root.isAttachedToWindow()) onViewAttachedToWindow(root);
    }

    @Override public void onViewAttachedToWindow(View view) {
        observer = root.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
    }

    @Override public void onViewDetachedFromWindow(View view) {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        restore();
    }

    private View find(String name) {
        int id = root.getResources().getIdentifier(name, "id", PACKAGE);
        return id == 0 ? null : root.findViewById(id);
    }

    @Override public boolean onPreDraw() {
        if (failed) return true;
        View next = find("bottom_sheet_view");
        if (next == null || !next.isShown() || next.getWidth() == 0 || next.getHeight() == 0) return true;
        // Restrict this to the Xiaomi app chooser hierarchy, preserving unrelated resolver dialogs.
        View content = find("contentPanel");
        if (!(next instanceof ViewGroup) || content == null || !contains(next, content)) return true;
        boolean dark = (root.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        try {
            if (panel != next) { restore(); panel = next; }
            Surface surface = surfaces.get(panel);
            if (surface == null || surface.dark != dark) {
                restore();
                panel = next;
                // Resolve native background blur before replacing any host backgrounds.
                surface = new Surface(panel, material(panel, dark), dark);
                surfaces.put(panel, surface);
            }
            surface.apply(panel);
            clearAncestors(content);
            View preview = root.findViewById(0x010202d5);
            if (preview != null && contains(panel, preview)) softenPreview(preview, dark);
            if (!logged) { XposedBridge.log("ResolverGlass: WeChat chooser glass attached"); logged = true; }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            restore();
            failed = true;
            XposedBridge.log("ResolverGlass: native material unavailable " + error.getClass().getSimpleName());
        }
        return true;
    }

    private void clearAncestors(View content) {
        for (View view = content; view != panel && contains(panel, view);
             view = view.getParent() instanceof View parent ? parent : panel) {
            Surface surface = surfaces.get(view);
            if (surface == null && view.getBackground() != null) {
                surface = new Surface(view, null, false);
                surfaces.put(view, surface);
            }
            if (surface != null) surface.apply(view);
        }
    }

    private void softenPreview(View view, boolean dark) {
        Surface surface = surfaces.get(view);
        if (surface == null || surface.dark != dark) {
            if (surface != null) surface.restore(view);
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(dark ? 0x28202024 : 0x30ffffff);
            fill.setCornerRadius(18 * view.getResources().getDisplayMetrics().density);
            surface = new Surface(view, fill, dark);
            surfaces.put(view, surface);
        }
        surface.apply(view);
    }

    private static Drawable material(View view, boolean dark) throws ReflectiveOperationException {
        Method getRoot = View.class.getDeclaredMethod("getViewRootImpl");
        getRoot.setAccessible(true);
        Object viewRoot = getRoot.invoke(view);
        if (viewRoot == null) throw new IllegalStateException("detached chooser");
        Method create = viewRoot.getClass().getDeclaredMethod("createBackgroundBlurDrawable");
        create.setAccessible(true);
        Drawable blur = (Drawable) create.invoke(viewRoot);
        float density = view.getResources().getDisplayMetrics().density;
        float radius = 32 * density;
        Method setBlur = blur.getClass().getMethod("setBlurRadius", int.class);
        Method setCorner = blur.getClass().getMethod("setCornerRadius", float.class);
        setBlur.invoke(blur, Math.round(20 * density));
        setCorner.invoke(blur, radius);
        GradientDrawable tint = new GradientDrawable(GradientDrawable.Orientation.TL_BR, dark
                ? new int[]{0xa4383941, 0x8020232c, 0x90333440}
                : new int[]{0xc4ffffff, 0x80f2f6ff, 0xb0ffffff});
        tint.setCornerRadius(radius);
        GradientDrawable edge = new GradientDrawable(GradientDrawable.Orientation.TL_BR, dark
                ? new int[]{0x18ffffff, 0x00ffffff, 0x10adceff}
                : new int[]{0x30ffffff, 0x00ffffff, 0x1491baff});
        edge.setCornerRadius(radius);
        edge.setStroke(Math.max(1, Math.round(density * .6f)), dark ? 0x60ffffff : 0xb0ffffff);
        return new LayerDrawable(new Drawable[]{blur, tint, edge});
    }

    private static boolean contains(View parent, View view) {
        while (view != parent && view.getParent() instanceof View next) view = next;
        return view == parent;
    }

    private void restore() {
        surfaces.forEach((view, surface) -> surface.restore(view));
        surfaces.clear();
        panel = null;
    }

    private static final class Surface {
        Drawable original;
        final Drawable material;
        final boolean dark;
        Surface(View view, Drawable material, boolean dark) {
            original = view.getBackground();
            this.material = material;
            this.dark = dark;
        }
        void apply(View view) {
            if (view.getBackground() == material) return;
            original = view.getBackground();
            setBackground(view, material);
        }
        void restore(View view) {
            if (view.getBackground() == material) setBackground(view, original);
        }
        private static void setBackground(View view, Drawable drawable) {
            int left = view.getPaddingLeft(), top = view.getPaddingTop();
            int right = view.getPaddingRight(), bottom = view.getPaddingBottom();
            view.setBackground(drawable);
            view.setPadding(left, top, right, bottom);
        }
    }
}
