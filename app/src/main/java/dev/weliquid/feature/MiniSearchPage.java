package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;

import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedHelpers;

/** AppBrand search has native controls above one XWeb results surface. */
public final class MiniSearchPage implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private static final int TAG = 0x7e031034;
    private static final int SEARCH = 0x7f0971a9;
    private static final int HEADER = 0x7f0932aa;
    private static final int SEARCH_INPUT = 0x7f09327c;
    private static final int INPUT_ROW = 0x7f096626;
    private static final int WEB_RESULTS = 0x7f0941f0;
    private static final String SEARCH_TAB = "com.tencent.mm.plugin.webview.ui.tools.fts.MMFTSSearchTabWebViewUI";
    private static WeakReference<View> entry = new WeakReference<>(null);
    private static long entryDeadline;
    private static WeakReference<Activity> searchTab = new WeakReference<>(null);
    private final View root;
    private final IdentityHashMap<View, Drawable> saved = new IdentityHashMap<>();
    private View field, inputRow, web;
    private ViewOutlineProvider originalOutline, fieldOutline;
    private boolean originalClip;
    private WallpaperGlass glass;
    private RenderEffect effect;
    private boolean attempted;

    static void registerEntry(View box) { entry = new WeakReference<>(box); }

    // The same activity serves other search categories. Claim only launches from
    // the visible mini-program search box and subsequent resumes of that activity.
    static void trackEntry(Activity home, MotionEvent event) {
        entryDeadline = 0;
        View box = entry.get();
        if (box == null || !box.isShown() || box.getRootView() != home.getWindow().peekDecorView()) return;
        Rect bounds = new Rect();
        if (box.getGlobalVisibleRect(bounds) && bounds.contains((int) event.getX(), (int) event.getY()))
            entryDeadline = event.getEventTime() + 3000;
    }

    public static void init(boolean toolsProcess) {
        XposedHelpers.findAndHookMethod(Activity.class, "onPostResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Activity activity = (Activity) param.thisObject;
                String page = activity.getClass().getName();
                if (page.equals(SEARCH_TAB)) {
                    if (entryDeadline > SystemClock.uptimeMillis()) searchTab = new WeakReference<>(activity);
                    entryDeadline = 0;
                    if (searchTab.get() != activity) return;
                } else if (!page.equals("com.tencent.mm.plugin.appbrand.ui.AppBrandSearchUI")
                        && !page.equals("com.tencent.mm.plugin.appbrand.ui.MMAppBrandSearchUI")) return;
                if (toolsProcess) {
                    WexStore.INSTANCE.invalidateCache();
                    GlassMaterialSettings.refresh();
                    LiquidGlassSettings.refresh();
                    GlobalBackgroundFeature.apply(activity);
                }
                View root = activity.getWindow().getDecorView();
                if (root.getTag(TAG) instanceof MiniSearchPage previous) previous.dispose();
                if (WexStore.INSTANCE.getBool("mini_search_enabled", false)) new MiniSearchPage(root);
            }
        });
    }

    private MiniSearchPage(View root) {
        this.root = root;
        root.setTag(TAG, this);
        root.addOnAttachStateChangeListener(this);
        if (root.isAttachedToWindow()) onViewAttachedToWindow(root);
    }

    @Override public void onViewAttachedToWindow(View view) {
        root.getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override public void onViewDetachedFromWindow(View view) { dispose(); }

    private void dispose() {
        if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(this);
        root.removeOnAttachStateChangeListener(this);
        root.setTag(TAG, null);
        restore();
    }

    private void restore() {
        if (web != null && effect != null) web.setRenderEffect(null);
        if (field != null && fieldOutline != null && field.getOutlineProvider() == fieldOutline) {
            field.setOutlineProvider(originalOutline);
            field.setClipToOutline(originalClip);
        }
        originalOutline = fieldOutline = null;
        attempted = false;
        effect = null;
        if (glass != null) glass.release();
        saved.forEach((view, original) -> {
            if (view.getBackground() == null || view.getBackground() == glass)
                DiscoverPageCards.setBackgroundKeepingPadding(view, original);
        });
        saved.clear();
        field = inputRow = web = null;
        glass = null;
    }

    @Override public boolean onPreDraw() {
        try {
            if (WallpaperUnderlay.find(root) == null) {
                if (field != null) restore();
                return true;
            }
            if (field == null || !field.isAttachedToWindow()
                    || field.getId() == SEARCH && field.findViewById(SEARCH_INPUT) != null) {
                View search = root.findViewById(SEARCH);
                View input = search == null ? null : search.findViewById(SEARCH_INPUT);
                restore();
                if (search == null) return true;
                field = input == null ? search : input;
                float radius = 16 * root.getResources().getDisplayMetrics().density;
                glass = new WallpaperGlass(field, "page_cards", radius, SettingsTheme.isDark(root.getContext())).liquid();
                if (input != null) {
                    originalOutline = field.getOutlineProvider();
                    originalClip = field.getClipToOutline();
                    fieldOutline = new ViewOutlineProvider() {
                        @Override public void getOutline(View view, Outline outline) {
                            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                        }
                    };
                    field.setOutlineProvider(fieldOutline);
                    field.setClipToOutline(true);
                }
            }
            replace(field, glass);
            if (inputRow == null || !inputRow.isAttachedToWindow()) inputRow = field.findViewById(INPUT_ROW);
            for (View layer = inputRow; layer != null && layer != field && layer.getParent() instanceof View parent; layer = parent)
                replace(layer, null);
            clearPath(field);
            if (web == null || !web.isAttachedToWindow()) {
                // XWeb may swap renderers while keeping the same results wrapper.
                web = root.findViewById(WEB_RESULTS);
                if (web != null && web.isHardwareAccelerated()) {
                    if (!attempted) {
                        attempted = true;
                        effect = paperEffect(SettingsTheme.isDark(root.getContext()));
                    }
                    if (effect != null) web.setRenderEffect(effect);
                }
            }
            if (web != null) clearPath(web);
        } catch (Throwable unavailable) {
            dispose();
        }
        return true;
    }

    private void clearPath(View child) {
        for (View v = child; v.getParent() instanceof View parent && parent != root; v = parent) {
            if (parent != field && (parent.getId() == HEADER || parent.getId() == SEARCH
                    || parent.getId() == 0x7f097199 || parent.getBackground() instanceof ColorDrawable))
                replace(parent, null);
        }
    }

    private void replace(View view, Drawable fill) {
        if (view.getBackground() == fill) return;
        saved.put(view, view.getBackground());
        DiscoverPageCards.setBackgroundKeepingPadding(view, fill);
    }

    // Only fade near-neutral paper pixels. Text, colored icons and the search button keep their contrast.
    private static RenderEffect paperEffect(boolean dark) {
        try {
            RuntimeShader shader = new RuntimeShader("""
                    uniform shader page;
                    uniform float night;
                    float4 main(float2 xy) {
                        float4 c = page.eval(xy);
                        float low = min(c.r, min(c.g, c.b));
                        float high = max(c.r, max(c.g, c.b));
                        float neutral = 1.0 - smoothstep(0.025, 0.095, high - low);
                        float tone = mix(low, 1.0 - high, night);
                        float paper = neutral * smoothstep(0.80, 0.90, tone);
                        float ink = neutral * smoothstep(0.24, 0.68, tone);
                        float3 contrast = mix(c.rgb, float3(night * c.a), 0.22 * ink);
                        float4 sheet = float4(float3(1.0 - night), 1.0) * (0.26 * c.a);
                        return mix(float4(contrast, c.a), sheet, paper);
                    }
                    """);
            shader.setFloatUniform("night", dark ? 1f : 0f);
            return RenderEffect.createRuntimeShaderEffect(shader, "page");
        } catch (RuntimeException unsupported) {
            return null;
        }
    }
}
