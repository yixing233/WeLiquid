"""Isolated custom wallpaper and global background checks against host doubles."""
import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]

SOURCES = {
    "dev/weliquid/feature/FacingGroupGlass.java": "package dev.weliquid.feature; class FacingGroupGlass { void sync(android.view.View root) {} void restore() {} }",
    "android/graphics/drawable/GradientDrawable.java": "package android.graphics.drawable; public class GradientDrawable extends Drawable {}",
    "dev/weliquid/feature/SettingsTheme.java": "package dev.weliquid.feature; class SettingsTheme { static boolean isDark(android.content.Context c) { return false; } }",
    "dev/weliquid/feature/NavigationBarFeature.java": "package dev.weliquid.feature; class NavigationBarFeature { static class Config { boolean enabled=true, floating=true; } static Config config(){ return new Config(); } }",
    "android/widget/ListView.java": """package android.widget;
public class ListView extends AbsListView {
    public ListView(android.content.Context c) { super(c); }
    public int getHeaderViewsCount() { return 1; }
    public int getFirstVisiblePosition() { return 0; }
}""",
    "android/widget/AbsListView.java": "package android.widget; public class AbsListView extends android.view.ViewGroup { public AbsListView(android.content.Context c) { super(c); } }",
    "android/graphics/drawable/ColorDrawable.java": "package android.graphics.drawable; public class ColorDrawable extends Drawable { int color; public ColorDrawable(int c) {color=c;} public int getColor(){return color;} public void setColor(int c){color=c;} }",
    "android/widget/TextView.java": "package android.widget; public class TextView extends android.view.View { public TextView(android.content.Context c) { super(c); } }",
    "android/R.java": """package android;
public final class R {
    public static final class attr { public static final int windowIsTranslucent = 16842840; }
    public static final class id { public static final int content = 16908290; }
}""",
    "android/content/res/Resources.java": """package android.content.res;
public class Resources {
    public static class Theme {
        public boolean translucent;
        public boolean resolveAttribute(int id, android.util.TypedValue out, boolean refs) {
            out.data = translucent ? 1 : 0;
            return id == android.R.attr.windowIsTranslucent;
        }
    }
    public android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
    public android.util.DisplayMetrics getDisplayMetrics() { return dm; }
}""",
    "android/util/TypedValue.java": "package android.util; public class TypedValue { public int data; }",
    "android/util/DisplayMetrics.java": """package android.util;
public class DisplayMetrics { public float density = 3f; }""",
    "android/content/Context.java": """package android.content;
public class Context {
    public android.content.res.Resources res = new android.content.res.Resources();
    public android.content.res.Resources getResources() { return res; }
    public String getPackageName() { return "com.tencent.mm"; }
}""",
    "android/content/ContextWrapper.java": """package android.content;
public class ContextWrapper extends Context {
    private Context base;
    public ContextWrapper(Context base) { this.base = base; }
    public Context getBaseContext() { return base; }
    @Override public android.content.res.Resources getResources() { return base != null ? base.getResources() : super.getResources(); }
}""",
    "android/os/Looper.java": """package android.os;
public class Looper {
    private static final Looper MAIN = new Looper();
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return MAIN; }
}""",
    "android/os/Handler.java": """package android.os;
import java.util.*;
public class Handler {
    private static final List<Runnable> QUEUE = new ArrayList<>();
    public Handler(Looper looper) { }
    public boolean post(Runnable r) { QUEUE.add(r); return true; }
    public static void drain() {
        int limit = 64;
        while (!QUEUE.isEmpty()) {
            if (--limit < 0) throw new AssertionError("handler loop");
            List<Runnable> batch = new ArrayList<>(QUEUE);
            QUEUE.clear();
            for (Runnable r : batch) r.run();
        }
    }
    public static void clear() { QUEUE.clear(); }
}""",
    "android/graphics/Color.java": """package android.graphics;
public final class Color {
    public static final int TRANSPARENT = 0;
}""",
    "android/graphics/Rect.java": """package android.graphics;
public class Rect { public int left, top, right, bottom; }""",
    "android/graphics/RectF.java": """package android.graphics;
public class RectF {
    public float left, top, right, bottom;
    public RectF(float l, float t, float r, float b) { left=l; top=t; right=r; bottom=b; }
}""",
    "android/graphics/Paint.java": """package android.graphics;
public class Paint {
    public static final int FILTER_BITMAP_FLAG = 2;
    public Paint() { }
    public Paint(int flags) { }
}""",
    "android/graphics/Bitmap.java": """package android.graphics;
public class Bitmap {
    public enum Config { ARGB_8888 }
    private final int width, height;
    public final String signature;
    private boolean recycled;
    public Bitmap(int w, int h, String sig) { width = w; height = h; signature = sig; }
    public static Bitmap createBitmap(int w, int h, Config cfg) { return new Bitmap(w, h, "created"); }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean isRecycled() { return recycled; }
    public void recycle() { recycled = true; }
}""",
    "android/graphics/BitmapFactory.java": """package android.graphics;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
public class BitmapFactory {
    public static int decodeCalls;
    public static class Options {
        public boolean inJustDecodeBounds;
        public int inSampleSize = 1;
        public int outWidth, outHeight;
    }
    public static Bitmap decodeFile(String path, Options opts) {
        if (path == null) return null;
        File f = new File(path);
        if (!f.exists()) return null;
        try {
            byte[] data = Files.readAllBytes(f.toPath());
            if (data.length == 0) return null;
            if (opts != null && opts.inJustDecodeBounds) {
                opts.outWidth = 1080;
                opts.outHeight = 1920;
                return null;
            }
            decodeCalls++;
            return new Bitmap(1080, 1920, new String(data, StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            return null;
        }
    }
}""",
    "android/graphics/Canvas.java": """package android.graphics;
public class Canvas {
    public Canvas(Bitmap b) { }
    public void drawBitmap(Bitmap b, Rect src, RectF dst, Paint p) { }
}""",
    "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
public class Drawable {
    public static abstract class ConstantState { public abstract Drawable newDrawable(); }
    public ConstantState getConstantState() { return null; }
    public boolean isStateful() { return false; }
    public Drawable mutate() { return this; }
    public void setAlpha(int alpha) {}
    public void setBounds(int l, int t, int r, int b) { }
}""",
    "android/graphics/drawable/BitmapDrawable.java": """package android.graphics.drawable;
import android.content.res.Resources;
import android.graphics.Bitmap;
public class BitmapDrawable extends Drawable {
    private final Bitmap bitmap;
    public BitmapDrawable(Resources res, Bitmap b) { bitmap = b; }
    public Bitmap getBitmap() { return bitmap; }
    public void setGravity(int gravity) { }
}""",
    "android/view/Gravity.java": """package android.view;
public class Gravity { public static final int FILL = 119; }""",
    "android/view/ViewParent.java": """package android.view;
public interface ViewParent { }""",
    "android/view/ViewTreeObserver.java": """package android.view;
import java.util.*;
public class ViewTreeObserver {
    public interface OnPreDrawListener { boolean onPreDraw(); }
    public final List<OnPreDrawListener> draws = new ArrayList<>();
    public void addOnPreDrawListener(OnPreDrawListener l) { draws.add(l); }
    public void removeOnPreDrawListener(OnPreDrawListener l) { draws.remove(l); }
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public final List<OnGlobalLayoutListener> globals = new ArrayList<>();
    public boolean isAlive() { return true; }
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { globals.add(l); }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { globals.remove(l); }
    public void dispatchGlobalLayout() {
        for (OnGlobalLayoutListener l : new ArrayList<>(globals)) l.onGlobalLayout();
    }
}""",
    "android/view/View.java": """package android.view;
import android.content.Context;
import java.util.*;
public class View implements ViewParent {
    private android.graphics.drawable.Drawable background;
    public android.graphics.drawable.Drawable getBackground() { return background; }
    public int backgroundWrites;
    private int left, top, right, bottom;
    public int getPaddingLeft() { return left; }
    public int getPaddingTop() { return top; }
    public int getPaddingRight() { return right; }
    public int getPaddingBottom() { return bottom; }
    public void setPadding(int l,int t,int r,int b) { left=l; top=t; right=r; bottom=b; }
    public void setBackground(android.graphics.drawable.Drawable value) { background=value; backgroundWrites++; }
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8;
    public static final int IMPORTANT_FOR_ACCESSIBILITY_NO = 2;
    public final Context context;
    public ViewParent parent;
    public ViewGroup.LayoutParams params;
    public int visibility = VISIBLE;
    public float alpha = 1f, elevation;
    public int width = 1200, height = 2670;
    public boolean clickable = true, focusable = true, attached = true;
    public int importantForAccessibility;
    public int id = -1;
    private Object tag;
    private final Map<Integer, Object> tags = new HashMap<>();
    public final List<OnAttachStateChangeListener> attachListeners = new ArrayList<>();
    public final ViewTreeObserver observer = new ViewTreeObserver();
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View v);
        void onViewDetachedFromWindow(View v);
    }
    public View(Context c) { context = c; }
    public Context getContext() { return context; }
    public android.content.res.Resources getResources() { return context.getResources(); }
    public ViewParent getParent() { return parent; }
    public View getRootView() {
        View cur = this;
        while (cur.parent instanceof View) cur = (View) cur.parent;
        return cur;
    }
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public void setId(int id) { this.id = id; }
    public int getId() { return id; }
    public View findViewById(int id) {
        if (this.id == id) return this;
        if (this instanceof ViewGroup) {
            for (View child : ((ViewGroup) this).children) {
                View found = child.findViewById(id);
                if (found != null) return found;
            }
        }
        return null;
    }
    public void setTag(Object t) { tag = t; }
    public Object getTag() { return tag; }
    public void setTag(int key, Object val) { tags.put(key, val); }
    public Object getTag(int key) { return tags.get(key); }
    public View findViewWithTag(Object t) {
        if (t != null && t.equals(tag)) return this;
        if (this instanceof ViewGroup) {
            for (View child : ((ViewGroup) this).children) {
                View found = child.findViewWithTag(t);
                if (found != null) return found;
            }
        }
        return null;
    }
    public void setLayoutParams(ViewGroup.LayoutParams lp) { params = lp; }
    public ViewGroup.LayoutParams getLayoutParams() { return params; }
    public void setClickable(boolean v) { clickable = v; }
    public void setFocusable(boolean v) { focusable = v; }
    public void setImportantForAccessibility(int mode) { importantForAccessibility = mode; }
    public int x, invalidations;
    public void getLocationInWindow(int[] at) { at[0] = x; at[1] = 0; }
    public void invalidate() { invalidations++; }
    public void postInvalidateOnAnimation() { invalidate(); }
    public float translationZ;
    public void setTranslationZ(float z) { translationZ = z; }
    public void setElevation(float e) { elevation = e; }
    public void setAlpha(float a) { alpha = a; }
    public float getAlpha() { return alpha; }
    public void setVisibility(int v) { visibility = v; }
    public int getVisibility() { return visibility; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean isAttachedToWindow() { return attached; }
    public boolean isShown() {
        for (View v = this; v != null; v = v.parent instanceof View ? (View) v.parent : null) {
            if (!v.attached || v.visibility != VISIBLE) return false;
        }
        return true;
    }
    public boolean getGlobalVisibleRect(android.graphics.Rect r) { return isShown() && alpha > 0f; }
    public void bringToFront() {
        if (parent instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) parent;
            if (g.children.remove(this)) g.children.add(this);
        }
    }
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener l) { attachListeners.add(l); }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener l) { attachListeners.remove(l); }
    public void dispatchAttached() {
        attached = true;
        for (OnAttachStateChangeListener l : new ArrayList<>(attachListeners)) l.onViewAttachedToWindow(this);
    }
    public void dispatchDetached() {
        attached = false;
        for (OnAttachStateChangeListener l : new ArrayList<>(attachListeners)) l.onViewDetachedFromWindow(this);
    }
}""",
    "android/view/ViewGroup.java": """package android.view;
import android.content.Context;
import java.util.*;
public class ViewGroup extends View {
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
        public int width, height;
        public LayoutParams(int w, int h) { width = w; height = h; }
    }
    public final List<View> children = new ArrayList<>();
    public ViewGroup(Context c) { super(c); }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int i) { return children.get(i); }
    public void addView(View v) {
        addView(v, children.size());
    }
    public void addView(View v, int index) {
        children.add(index, v);
        v.parent = this;
        if (attached) v.dispatchAttached();
    }
    public void removeView(View v) {
        if (children.remove(v)) {
            v.dispatchDetached();
            v.parent = null;
        }
    }
}""",
    "android/widget/FrameLayout.java": """package android.widget;
import android.content.Context;
public class FrameLayout extends android.view.ViewGroup {
    public FrameLayout(Context c) { super(c); }
}""",
    "androidx/appcompat/widget/ActionBarOverlayLayout.java": """package androidx.appcompat.widget;
import android.content.Context;
public class ActionBarOverlayLayout extends android.view.ViewGroup {
    public ActionBarOverlayLayout(Context c) { super(c); }
}""",
    "android/widget/ImageView.java": """package android.widget;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
public class ImageView extends View {
    public enum ScaleType { CENTER_CROP }
    private Drawable drawable;
    public ScaleType scaleType;
    public int drawableWrites;
    public ImageView(Context c) { super(c); }
    private int imageAlpha = 255;
    public void setImageAlpha(int value) { imageAlpha = value; }
    public int getImageAlpha() { return imageAlpha; }
    public void setScaleType(ScaleType st) { scaleType = st; }
    public ScaleType getScaleType() { return scaleType; }
    public void setImageDrawable(Drawable d) { drawable = d; drawableWrites++; }
    public Drawable getDrawable() { return drawable; }
}""",
    "android/view/Window.java": """package android.view;
import android.content.Context;
public class Window {
    public final ViewGroup decor;
    private int statusColor = 0xFFEDEDED;
    public Window(Context c) { decor = new ViewGroup(c); }
    public View getDecorView() { return decor; }
    public int getStatusBarColor() { return statusColor; }
    public void setStatusBarColor(int c) { statusColor = c; }
}""",
    "android/app/Activity.java": """package android.app;
import android.content.Context;
import android.view.Window;
public class Activity extends Context {
    private final android.content.res.Resources.Theme theme = new android.content.res.Resources.Theme();
    public android.content.res.Resources.Theme getTheme() { return theme; }
    public final Window window = new Window(this);
    public boolean finishing, destroyed;
    public Window getWindow() { return window; }
    public android.view.View findViewById(int id) { return window.decor.findViewById(id); }
    public ClassLoader getClassLoader() { return getClass().getClassLoader(); }
    public boolean isFinishing() { return finishing; }
    public boolean isDestroyed() { return destroyed; }
}""",
    "dev/weliquid/xposed/XC_MethodHook.java": """package dev.weliquid.xposed;
public class XC_MethodHook {
    public static class MethodHookParam {
        public Object thisObject;
        public Object[] args = new Object[0];
        public Throwable throwable;
        public boolean hasThrowable() { return throwable != null; }
    }
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable { }
    protected void afterHookedMethod(MethodHookParam param) throws Throwable { }
}""",
    "dev/weliquid/xposed/XposedBridge.java": """package dev.weliquid.xposed;
import java.util.*;
public final class XposedBridge {
    private static final Map<String, List<XC_MethodHook>> HOOKS = new HashMap<>();
    private static final Map<Class<?>, List<XC_MethodHook>> CTOR_HOOKS = new HashMap<>();
    public static final List<String> LOGS = new ArrayList<>();
    public static void log(String s) { LOGS.add(s); }
    public static void hookAllMethods(Class<?> c, String n, XC_MethodHook h) {
        HOOKS.computeIfAbsent(c.getName() + "#" + n, k -> new ArrayList<>()).add(h);
    }
    public static void hookAllConstructors(Class<?> c, XC_MethodHook h) {
        CTOR_HOOKS.computeIfAbsent(c, k -> new ArrayList<>()).add(h);
    }
    public static int hookCount(Class<?> c, String n) {
        return HOOKS.getOrDefault(c.getName() + "#" + n, List.of()).size();
    }
    public static void dispatchBefore(Class<?> hookClass, String name, Object target, Object... args) throws Throwable {
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.thisObject = target;
        p.args = args;
        for (XC_MethodHook h : HOOKS.getOrDefault(hookClass.getName() + "#" + name, List.of())) {
            h.beforeHookedMethod(p);
        }
    }
    public static void dispatchAfter(Class<?> hookClass, String name, Object target, Object... args) throws Throwable {
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.thisObject = target;
        p.args = args;
        for (XC_MethodHook h : HOOKS.getOrDefault(hookClass.getName() + "#" + name, List.of())) {
            h.afterHookedMethod(p);
        }
    }
    public static void dispatchCtor(Object target) throws Throwable {
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.thisObject = target;
        for (XC_MethodHook h : CTOR_HOOKS.getOrDefault(target.getClass(), List.of())) {
            h.afterHookedMethod(p);
        }
    }
}""",
    "dev/weliquid/WexStore.java": """package dev.weliquid;
import java.util.*;
public class WexStore {
    public static final WexStore INSTANCE = new WexStore();
    public final Map<String, Boolean> bools = new HashMap<>();
    public final Map<String, String> strings = new HashMap<>();
    public boolean getBool(String k, boolean def) { return bools.getOrDefault(k, def); }
    public String getString(String k, String def) { return strings.getOrDefault(k, def); }
    public void putBool(String k, boolean v) { bools.put(k, v); }
    public void putString(String k, String v) { strings.put(k, v); }
}""",
    "dev/weliquid/feature/ChatWindowInsetsCoordinator.java": """package dev.weliquid.feature;
public final class ChatWindowInsetsCoordinator {
    public static boolean topOwned;
    public static boolean isTopOwned(android.view.Window w) { return topOwned; }
}""",
    "com/tencent/mm/ui/HomeUI.java": """package com.tencent.mm.ui;
public class HomeUI {
    public void w(boolean changed) { }
    public void v(int color) { }
}""",
    "com/tencent/mm/ui/LauncherUI.java": """package com.tencent.mm.ui;
public class LauncherUI extends android.app.Activity {
    public boolean useGate;
    public boolean chatOpen;
    public final HomeUI homeUI = new HomeUI();
    public boolean e7() {
        if (!useGate) throw new UnsupportedOperationException("no gate");
        return chatOpen;
    }
    public HomeUI getHomeUI() { return homeUI; }
    public void closeChatting() { chatOpen = false; }
    public void onSettle(boolean open) { }
}""",
    "com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java": """package com.tencent.mm.pluginsdk.ui.chat;
public class ChattingUILayout extends android.view.ViewGroup {
    public ChattingUILayout(android.content.Context c) { super(c); }
}""",
    "com/tencent/mm/ui/tools/TestTimeForChatting.java": """package com.tencent.mm.ui.tools;
public class TestTimeForChatting extends android.widget.FrameLayout {
    public TestTimeForChatting(android.content.Context c) { super(c); }
}""",
    "com/tencent/mm/ui/MainSettingsUI.java": """package com.tencent.mm.ui;
public class MainSettingsUI extends android.app.Activity { }""",
    "com/tencent/mm/plugin/scanner/ui/BaseScanUI.java": """package com.tencent.mm.plugin.scanner.ui;
public class BaseScanUI extends android.app.Activity { }""",
    "com/tencent/mm/ui/chatting/variants/ChattingMainUI.java": """package com.tencent.mm.ui.chatting.variants;
public class ChattingMainUI extends android.app.Activity { }""",
    "com/tencent/mm/ui/halfscreen/HalfScreenTransparentActivity.java": """package com.tencent.mm.ui.halfscreen;
public class HalfScreenTransparentActivity extends android.app.Activity { }""",
    "com/tencent/mm/ui/chatting/SendImgProxyUI.java": """package com.tencent.mm.ui.chatting;
public class SendImgProxyUI extends android.app.Activity { }""",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="weliquid-wallpaper-") as temp:
        temp = Path(temp)
        files = []
        for name, content in SOURCES.items():
            file = temp / "src" / name
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(content, encoding="utf-8")
            files.append(file)
        files += [
            ROOT / "app/src/main/java/dev/weliquid/feature/GlobalWallpaper.java",
            ROOT / "app/src/main/java/dev/weliquid/feature/WallpaperUnderlay.java",
            ROOT / "app/src/main/java/dev/weliquid/feature/DeviceLoginBanner.java",
            ROOT / "app/src/main/java/dev/weliquid/feature/HomeWallpaperFeature.java",
            ROOT / "app/src/main/java/dev/weliquid/feature/GlobalBackgroundFeature.java",
            ROOT / "scripts/tests/wallpaper/dev/weliquid/feature/WallpaperChecks.java",
        ]
        classes = temp / "classes"
        classes.mkdir()
        suffix = ".exe" if (args.jdk / "bin/javac.exe").exists() else ""
        compile_res = subprocess.run(
            [str(args.jdk / f"bin/javac{suffix}"), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)],
            cwd=ROOT,
        )
        if compile_res.returncode:
            return compile_res.returncode
        return subprocess.run(
            [str(args.jdk / f"bin/java{suffix}"), "-ea", "-cp", str(classes), "dev.weliquid.feature.WallpaperChecks"],
            cwd=ROOT,
        ).returncode


if __name__ == "__main__":
    raise SystemExit(main())
