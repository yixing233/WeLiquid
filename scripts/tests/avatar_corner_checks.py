"""Isolated AvatarCornerFeature classification, home ConversationListView, outline, RoundAvatar ratio and DexKit checks."""
import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
FEATURE = ROOT / "app/src/main/java/dev/mindlink/feature"

SOURCES = {
"android/os/Looper.java": r'''package android.os;
public class Looper {
    static final Looper MAIN = new Looper();
    public static boolean main = true;
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return main ? MAIN : null; }
}''',
"android/os/Handler.java": r'''package android.os;
import java.util.*;
public class Handler {
    static final ArrayDeque<Runnable> immediate = new ArrayDeque<>();
    public Handler(Looper l) {}
    public boolean post(Runnable r) { immediate.add(r); return true; }
    public static void drain() {
        int cap = 200;
        while (!immediate.isEmpty()) {
            if (--cap < 0) throw new AssertionError("unbounded handler loop");
            immediate.remove().run();
        }
    }
}''',
"android/util/DisplayMetrics.java": r'''package android.util;
public class DisplayMetrics {
    public float density = 1f;
}''',
"android/content/res/Resources.java": r'''package android.content.res;
import java.util.*;
public class Resources {
    public final android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
    public final Map<Integer, String> entryNames = new HashMap<>();
    public android.util.DisplayMetrics getDisplayMetrics() { return metrics; }
    public String getResourceEntryName(int id) { return entryNames.get(id); }
}''',
"android/graphics/Outline.java": r'''package android.graphics;
public class Outline {
    public int left, top, right, bottom;
    public float radius;
    public boolean empty;
    public void setRoundRect(int l, int t, int r, int b, float radius) {
        this.left = l; this.top = t; this.right = r; this.bottom = b;
        this.radius = radius; this.empty = false;
    }
    public void setEmpty() {
        left = top = right = bottom = 0; radius = 0f; empty = true;
    }
}''',
"android/view/ViewOutlineProvider.java": r'''package android.view;
public abstract class ViewOutlineProvider {
    public abstract void getOutline(View view, android.graphics.Outline outline);
}''',
"android/view/ViewParent.java": r'''package android.view;
public interface ViewParent {}''',
"android/view/View.java": r'''package android.view;
import java.util.*;
public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8, NO_ID = -1;
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob);
    }
    private int l, t, r, b, pl, pt, pr, pb, id = NO_ID, visibility = VISIBLE, scrollX;
    public ViewParent parent;
    private ViewOutlineProvider outlineProvider;
    private boolean clipToOutline;
    private final android.content.res.Resources resources = new android.content.res.Resources();
    private final List<OnLayoutChangeListener> layoutListeners = new ArrayList<>();
    public int outlineInvalidations, invalidations;
    public void layout(int l, int t, int r, int b) {
        int ol = this.l, ot = this.t, or = this.r, ob = this.b;
        this.l = l; this.t = t; this.r = r; this.b = b;
        for (OnLayoutChangeListener listener : new ArrayList<>(layoutListeners)) {
            listener.onLayoutChange(this, l, t, r, b, ol, ot, or, ob);
        }
    }
    public int getLeft() { return l; }
    public int getTop() { return t; }
    public int getRight() { return r; }
    public int getBottom() { return b; }
    public int getWidth() { return r - l; }
    public int getHeight() { return b - t; }
    public int getScrollX() { return scrollX; }
    public void setScrollX(int x) { scrollX = x; }
    public ViewParent getParent() { return parent; }
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public int getVisibility() { return visibility; }
    public void setVisibility(int v) { visibility = v; }
    public android.content.res.Resources getResources() { return resources; }
    public void setPadding(int pl, int pt, int pr, int pb) { this.pl = pl; this.pt = pt; this.pr = pr; this.pb = pb; }
    public int getPaddingLeft() { return pl; }
    public int getPaddingTop() { return pt; }
    public int getPaddingRight() { return pr; }
    public int getPaddingBottom() { return pb; }
    public ViewOutlineProvider getOutlineProvider() { return outlineProvider; }
    public void setOutlineProvider(ViewOutlineProvider provider) { this.outlineProvider = provider; }
    public boolean getClipToOutline() { return clipToOutline; }
    public void setClipToOutline(boolean clip) { this.clipToOutline = clip; }
    public void invalidateOutline() { outlineInvalidations++; }
    public void invalidate() { invalidations++; }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l) {
        if (l != null && !layoutListeners.contains(l)) layoutListeners.add(l);
    }
}''',
"android/view/ViewGroup.java": r'''package android.view;
import java.util.*;
public class ViewGroup extends View implements ViewParent {
    private final List<View> children = new ArrayList<>();
    public void addView(View child) { child.parent = this; children.add(child); }
    public void removeAllViews() {
        for (View c : children) c.parent = null;
        children.clear();
    }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int index) { return children.get(index); }
}''',
"android/widget/AbsListView.java": r'''package android.widget;
public class AbsListView extends android.view.ViewGroup {}''',
"android/widget/ListView.java": r'''package android.widget;
public class ListView extends AbsListView {
    public int headerCount, footerCount, firstVisible, dataCount = -1;
    public int getHeaderViewsCount() { return headerCount; }
    public int getFooterViewsCount() { return footerCount; }
    public int getCount() { return dataCount >= 0 ? headerCount + dataCount + footerCount : getChildCount(); }
    public int getFirstVisiblePosition() { return firstVisible; }
}''',
"android/graphics/drawable/Drawable.java": r'''package android.graphics.drawable;
public class Drawable {
    public int invalidations;
    public void invalidateSelf() { invalidations++; }
}''',
"android/graphics/drawable/BitmapDrawable.java": r'''package android.graphics.drawable;
public class BitmapDrawable extends Drawable {}''',
"android/graphics/drawable/DrawableWrapper.java": r'''package android.graphics.drawable;
public class DrawableWrapper extends Drawable {
    private final Drawable wrapped;
    public DrawableWrapper(Drawable wrapped) { this.wrapped = wrapped; }
    public Drawable getDrawable() { return wrapped; }
}''',
"android/graphics/drawable/LayerDrawable.java": r'''package android.graphics.drawable;
public class LayerDrawable extends Drawable {
    private final Drawable[] layers;
    public LayerDrawable(Drawable[] layers) { this.layers = layers == null ? new Drawable[0] : layers; }
    public int getNumberOfLayers() { return layers.length; }
    public Drawable getDrawable(int i) { return layers[i]; }
}''',
"android/graphics/drawable/ColorDrawable.java": r'''package android.graphics.drawable;
public class ColorDrawable extends Drawable {}''',
"android/widget/ImageView.java": r'''package android.widget;
import android.graphics.drawable.Drawable;
import dev.mindlink.xposed.XposedBridge;
public class ImageView extends android.view.View {
    private Drawable drawable;
    public Drawable getDrawable() { return drawable; }
    public void setImageDrawable(Drawable d) {
        try {
            java.lang.reflect.Method m = ImageView.class.getDeclaredMethod("setImageDrawable", Drawable.class);
            Object[] args = new Object[]{d};
            XposedBridge.dispatchBefore(m, this, args);
            this.drawable = (Drawable) args[0];
            XposedBridge.dispatchAfter(m, this, args, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
}''',
"dev/mindlink/WexStore.java": r'''package dev.mindlink;
import java.util.*;
public class WexStore {
    public static final WexStore INSTANCE = new WexStore();
    public final Map<String, Boolean> flags = new HashMap<>();
    public final Map<String, String> strings = new HashMap<>();
    public boolean getBool(String key, boolean def) { return flags.getOrDefault(key, def); }
    public String getString(String key, String def) { return strings.getOrDefault(key, def); }
    public void putBool(String key, boolean val) { flags.put(key, val); }
    public void putString(String key, String val) { strings.put(key, val); }
}''',
"dev/mindlink/xposed/XC_MethodHook.java": r'''package dev.mindlink.xposed;
import java.lang.reflect.Member;
public class XC_MethodHook {
    public static class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;
        private Object result;
        public Object getResult() { return result; }
        public void setResult(Object r) { result = r; }
        public boolean hasThrowable() { return false; }
    }
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}
    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}
}''',
"dev/mindlink/xposed/XposedBridge.java": r'''package dev.mindlink.xposed;
import java.lang.reflect.Member;
import java.util.*;
public class XposedBridge {
    public static final Map<Member, List<XC_MethodHook>> hooks = new HashMap<>();
    public static final List<String> logs = new ArrayList<>();
    public static void log(String s) { logs.add(s); }
    public static void hookMethod(Member m, XC_MethodHook cb) {
        hooks.computeIfAbsent(m, k -> new ArrayList<>()).add(cb);
    }
    public static void dispatchBefore(Member m, Object receiver, Object[] args) throws Throwable {
        List<XC_MethodHook> list = hooks.get(m);
        if (list == null) return;
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.method = m; p.thisObject = receiver; p.args = args;
        for (XC_MethodHook cb : list) cb.beforeHookedMethod(p);
    }
    public static Object dispatchAfterResult(Member m, Object receiver, Object[] args, Object result) throws Throwable {
        List<XC_MethodHook> list = hooks.get(m);
        if (list == null) return result;
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.method = m; p.thisObject = receiver; p.args = args; p.setResult(result);
        for (XC_MethodHook cb : list) cb.afterHookedMethod(p);
        return p.getResult();
    }
    public static void dispatchAfter(Member m, Object receiver, Object[] args, Throwable err) throws Throwable {
        dispatchAfterResult(m, receiver, args, null);
    }
}''',
"dev/mindlink/feature/HostTargetResolver.java": r'''package dev.mindlink.feature;
import java.lang.reflect.Method;
import java.util.*;
public class HostTargetResolver {
    public static boolean throwOnResolve = false;
    public static final List<Method> lazyMethods = new ArrayList<>();
    public static final List<Method> attach2Methods = new ArrayList<>();
    public static final List<Method> attach3Methods = new ArrayList<>();
    public static final List<Method> attach4Methods = new ArrayList<>();
    public static final List<Method> featureAttach2Methods = new ArrayList<>();
    public static final List<Method> featureAttach3Methods = new ArrayList<>();
    public static final List<Method> featureAttach4Methods = new ArrayList<>();
    public static final List<Method> adapterGetViewMethods = new ArrayList<>();
    public static class MethodSpec {
        int paramCount = -1;
        String[] packages, paramTypes, classStrings;
        String name;
        public MethodSpec packages(String... v) { packages = v; return this; }
        public MethodSpec classStrings(String... v) { classStrings = v; return this; }
        public MethodSpec name(String v) { name = v; return this; }
        public MethodSpec returnType(String v) { return this; }
        public MethodSpec parameterTypes(String... v) { paramTypes = v; paramCount = v.length; return this; }
        public MethodSpec modifiers(int v) { return this; }
    }
    public static void background(Runnable r) { r.run(); }
    public static List<Method> findMethods(MethodSpec spec) throws Exception {
        if (throwOnResolve) throw new IllegalStateException("dexkit disabled in test");
        if (spec.classStrings != null) {
            for (String s : spec.classStrings) {
                if ("MicroMsg.ConversationAdapter.MvvmConversationAdapter".equals(s)) {
                    return new ArrayList<>(adapterGetViewMethods);
                }
            }
            return new ArrayList<>(lazyMethods);
        }
        boolean isFeatureAvatar = spec.packages != null && spec.packages.length == 1
                && "com.tencent.mm.feature.avatar".equals(spec.packages[0]);
        if (spec.paramCount == 2) return new ArrayList<>(isFeatureAvatar ? featureAttach2Methods : attach2Methods);
        if (spec.paramCount == 3) return new ArrayList<>(isFeatureAvatar ? featureAttach3Methods : attach3Methods);
        if (spec.paramCount == 4) return new ArrayList<>(isFeatureAvatar ? featureAttach4Methods : attach4Methods);
        return Collections.emptyList();
    }
}''',
"com/tencent/mm/pluginsdk/ui/u.java": r'''package com.tencent.mm.pluginsdk.ui;
public class u extends android.graphics.drawable.BitmapDrawable {}''',
"com/tencent/mm/pluginsdk/ui/c.java": r'''package com.tencent.mm.pluginsdk.ui;
public class c extends u {
    public float ratio = 0.1f;
    public c() {}
    public c(float ratio) { this.ratio = ratio; }
}''',
"com/tencent/mm/pluginsdk/ui/MultiFloatAvatarDrawable.java": r'''package com.tencent.mm.pluginsdk.ui;
public class MultiFloatAvatarDrawable extends u {
    public float a = 0.1f;
    public float b = 0.2f;
}''',
"com/tencent/mm/pluginsdk/ui/a.java": r'''package com.tencent.mm.pluginsdk.ui;
import android.widget.ImageView;
import dev.mindlink.xposed.XposedBridge;
public class a {
    public static float lastDeliveredRatio = -1f;
    public static void b(ImageView iv, String user) {
        try {
            java.lang.reflect.Method m = a.class.getDeclaredMethod("b", ImageView.class, String.class);
            Object[] args = new Object[]{iv, user};
            XposedBridge.dispatchBefore(m, null, args);
            iv.setImageDrawable(new u());
            XposedBridge.dispatchAfter(m, null, args, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
    public static void b(ImageView iv, String user, float roundRatio) {
        try {
            java.lang.reflect.Method m = a.class.getDeclaredMethod("b", ImageView.class, String.class, float.class);
            Object[] args = new Object[]{iv, user, roundRatio};
            XposedBridge.dispatchBefore(m, null, args);
            float effective = (Float) args[2];
            lastDeliveredRatio = effective;
            iv.setImageDrawable(new c(effective));
            XposedBridge.dispatchAfter(m, null, args, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
}''',
"com/tencent/mm/feature/avatar/w.java": r'''package com.tencent.mm.feature.avatar;
import android.widget.ImageView;
import dev.mindlink.xposed.XposedBridge;
public class w {
    public static float lastFeatureRatio = -1f;
    public void aa(ImageView iv, String user) {
        try {
            java.lang.reflect.Method m = w.class.getDeclaredMethod("aa", ImageView.class, String.class);
            Object[] args = new Object[]{iv, user};
            XposedBridge.dispatchBefore(m, this, args);
            iv.setImageDrawable(new AvatarDrawable());
            XposedBridge.dispatchAfter(m, this, args, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
    public void da(ImageView iv, String user, float roundRatio) {
        try {
            java.lang.reflect.Method m = w.class.getDeclaredMethod("da", ImageView.class, String.class, float.class);
            Object[] args = new Object[]{iv, user, roundRatio};
            XposedBridge.dispatchBefore(m, this, args);
            float effective = (Float) args[2];
            lastFeatureRatio = effective;
            iv.setImageDrawable(new AvatarDrawable());
            XposedBridge.dispatchAfter(m, this, args, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
}''',
"com/tencent/mm/ui/conversation/ConversationListView.java": r'''package com.tencent.mm.ui.conversation;
import android.widget.AbsListView;
import android.widget.ListView;
import dev.mindlink.xposed.XposedBridge;
public class ConversationListView extends ListView {
    public ConversationListView() {
        try {
            java.lang.reflect.Constructor<?> c = ConversationListView.class.getDeclaredConstructor();
            XposedBridge.dispatchAfter(c, this, new Object[0], null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
    public void onLayout(boolean changed, int l, int t, int r, int b) {
        super.layout(l, t, r, b);
        try {
            java.lang.reflect.Method m = ConversationListView.class.getDeclaredMethod(
                    "onLayout", boolean.class, int.class, int.class, int.class, int.class);
            XposedBridge.dispatchAfter(m, this, new Object[]{changed, l, t, r, b}, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
    public void onScroll(AbsListView view, int first, int visible, int total) {
        this.firstVisible = first;
        try {
            java.lang.reflect.Method m = ConversationListView.class.getDeclaredMethod(
                    "onScroll", AbsListView.class, int.class, int.class, int.class);
            XposedBridge.dispatchAfter(m, this, new Object[]{view, first, visible, total}, null);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
}''',
"com/tencent/mm/ui/conversation/MvvmConversationAdapter.java": r'''package com.tencent.mm.ui.conversation;
import android.view.View;
import android.view.ViewGroup;
import dev.mindlink.xposed.XposedBridge;
public class MvvmConversationAdapter {
    public View getView(int position, View convertView, ViewGroup parent) {
        try {
            java.lang.reflect.Method m = MvvmConversationAdapter.class.getDeclaredMethod(
                    "getView", int.class, View.class, ViewGroup.class);
            return (View) XposedBridge.dispatchAfterResult(
                    m, this, new Object[]{position, convertView, parent}, convertView);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }
}''',
"com/tencent/mm/feature/avatar/AvatarDrawable.java": r'''package com.tencent.mm.feature.avatar;
public class AvatarDrawable extends android.graphics.drawable.BitmapDrawable {}''',
"com/tencent/mm/pluginsdk/ui/chat/ChatPhotoDrawable.java": r'''package com.tencent.mm.pluginsdk.ui.chat;
public class ChatPhotoDrawable extends android.graphics.drawable.BitmapDrawable {}''',
"com/tencent/mm/pluginsdk/ui/chat/UnrelatedStaticHelper.java": r'''package com.tencent.mm.pluginsdk.ui.chat;
public class UnrelatedStaticHelper {
    public static void nope(android.widget.ImageView iv, String s, float f) {}
}''',
"com/tencent/mm/ui/chatting/view/AvatarImageView.java": r'''package com.tencent.mm.ui.chatting.view;
public class AvatarImageView extends android.widget.ImageView {}''',
"com/tencent/mm/ui/chatting/view/ChattingAvatarImageView.java": r'''package com.tencent.mm.ui.chatting.view;
public class ChattingAvatarImageView extends android.widget.ImageView {}''',
"com/tencent/mm/pluginsdk/ui/ProfileHdHeadImg.java": r'''package com.tencent.mm.pluginsdk.ui;
public class ProfileHdHeadImg extends android.widget.ImageView {}''',
"com/tencent/mm/plugin/sns/ui/MaskImageView.java": r'''package com.tencent.mm.plugin.sns.ui;
public class MaskImageView extends android.widget.ImageView {}''',
"com/tencent/mm/ui/widget/imageview/WeImageView.java": r'''package com.tencent.mm.ui.widget.imageview;
public class WeImageView extends android.widget.ImageView {}''',
"com/tencent/mm/plugin/gif/MMAnimateDrawable.java": r'''package com.tencent.mm.plugin.gif;
public class MMAnimateDrawable extends android.graphics.drawable.Drawable {}''',
"custom/dexkit/ResolvedLazyDrawable.java": r'''package custom.dexkit;
public class ResolvedLazyDrawable extends android.graphics.drawable.BitmapDrawable {
    public static void marker() {}
}''',
}


def run(command):
    result = subprocess.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace")
    print(result.stdout + result.stderr, end="")
    if result.returncode:
        raise SystemExit(result.returncode)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="mindlink-avatar-corner-") as temporary:
        base = Path(temporary)
        src, classes = base / "src", base / "classes"
        classes.mkdir(parents=True)
        for name, value in SOURCES.items():
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(value, encoding="utf-8")
        production = [FEATURE / "AvatarCornerFeature.java", FEATURE / "BubbleSettings.java"]
        test_sources = list((ROOT / "scripts/tests/avatar-corner").rglob("*.java"))
        all_sources = sorted(src.rglob("*.java")) + production + sorted(test_sources)
        run([str(args.jdk / "bin/javac.exe"), "-J-Duser.language=en", "-encoding", "UTF-8", "-d", str(classes), *map(str, all_sources)])
        run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.mindlink.feature.AvatarCornerChecks"])
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    raise SystemExit(main())
