"""Isolated DiscoverPageCards grouping, corner geometry, inset preservation, dark/wallpaper, and restore checks."""
import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
FEATURE = ROOT / "app/src/main/java/dev/weliquid/feature"

SOURCES = {
"android/graphics/drawable/LayerDrawable.java": '''package android.graphics.drawable;public class LayerDrawable extends Drawable {public final Drawable[] layers;public LayerDrawable(Drawable[] layers){this.layers=layers;}}''',
"android/os/Looper.java": r'''package android.os;
public class Looper {
    static final Looper MAIN = new Looper();
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return MAIN; }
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
"android/os/SystemClock.java": r'''package android.os;
public class SystemClock {
    public static long now = 1000L;
    public static long uptimeMillis() { return now; }
}''',
"android/util/DisplayMetrics.java": r'''package android.util;
public class DisplayMetrics {
    public float density = 2f;
    public int widthPixels = 1080;
    public int heightPixels = 2400;
}''',
"android/content/res/Configuration.java": r'''package android.content.res;
public class Configuration { public int uiMode = 0x10; }''',
"android/content/res/Resources.java": r'''package android.content.res;
public class Resources {
    public final android.util.DisplayMetrics metrics = new android.util.DisplayMetrics();
    public final Configuration configuration = new Configuration();
    public android.util.DisplayMetrics getDisplayMetrics() { return metrics; }
    public Configuration getConfiguration() { return configuration; }
}''',
"android/content/res/ColorStateList.java": r'''package android.content.res;
public class ColorStateList {
    public final int color;
    public ColorStateList(int color) { this.color = color; }
    public static ColorStateList valueOf(int color) { return new ColorStateList(color); }
    public int getDefaultColor() { return color; }
}''',
"android/content/Context.java": r'''package android.content;
import android.content.res.Resources;
public class Context {
    private final Resources resources = new Resources();
    public Resources getResources() { return resources; }
}''',
"android/content/ContextWrapper.java": r'''package android.content;
public class ContextWrapper extends Context {
    private final Context base;
    public ContextWrapper(Context base) { this.base = base; }
    public Context getBaseContext() { return base; }
    @Override public android.content.res.Resources getResources() { return base.getResources(); }
}''',
"android/view/Window.java": r'''package android.view;
public class Window {
    private final View decorView;
    private int statusColor=0xFFFFFFFF;
    public int getStatusBarColor(){return statusColor;}public void setStatusBarColor(int color){statusColor=color;}
    public Window(View decor) { decorView = decor; }
    public View getDecorView() { return decorView; }
}''',
"android/app/Activity.java": r'''package android.app;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.View;
import android.view.Window;
public class Activity extends ContextWrapper {
    private final Window window;
    private View contentView;
    public boolean multiWindow;
    public boolean isInMultiWindowMode() { return multiWindow; }
    public Activity() {
        super(new Context());
        View decor = new android.view.ViewGroup(this);
        decor.layout(0, 0, 1080, 2400);
        this.window = new Window(decor);
    }
    public void setContentView(View v) { contentView = v; }
    public View findViewById(int id) { return id == android.R.id.content ? contentView : null; }
    public Window getWindow() { return window; }
    public boolean isFinishing() { return false; }
    public boolean isDestroyed() { return false; }
    public String getPackageName() { return "com.tencent.mm"; }
}''',
"android/R.java": r'''package android;
public final class R {
    public static final class id {
        public static final int content = 0x01020002;
        public static final int list = 0x0102000a;
    }
}''',
"android/graphics/Color.java": r'''package android.graphics;
public class Color {
    public static final int TRANSPARENT = 0, WHITE = 0xFFFFFFFF;
}''',
"android/graphics/PixelFormat.java": r'''package android.graphics;
public class PixelFormat { public static final int TRANSLUCENT = -3; }''',
"android/graphics/ColorFilter.java": r'''package android.graphics;
public class ColorFilter {}''',
"android/graphics/Rect.java": r'''package android.graphics;
public class Rect {
    public int left, top, right, bottom;
    public Rect() {}
    public Rect(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; }
    public int width() { return right - left; }
    public int height() { return bottom - top; }
    public boolean isEmpty() { return left >= right || top >= bottom; }
}''',
"android/graphics/RectF.java": r'''package android.graphics;
public class RectF {
    public float left, top, right, bottom;
    public void set(float l, float t, float r, float b) { left = l; top = t; right = r; bottom = b; }
}''',
"android/graphics/Path.java": r'''package android.graphics;
public class Path {
    public enum Direction { CW }
    public float[] lastRadii;
    public RectF lastRect = new RectF();
    public void reset() { lastRadii = null; }
    public void addRoundRect(RectF r, float[] radii, Direction d) {
        lastRect.set(r.left, r.top, r.right, r.bottom);
        lastRadii = radii == null ? null : radii.clone();
    }
}''',
"android/graphics/Paint.java": r'''package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { FILL, STROKE }
    public int color, alpha = 255;
    public float strokeWidth;
    public Style style = Style.FILL;
    public Paint() {}
    public Paint(int flags) {}
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setAlpha(int a) { alpha = a; }
    public void setStyle(Style s) { style = s; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setColorFilter(ColorFilter f) {}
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
    public void setEmpty() { left = top = right = bottom = 0; radius = 0f; empty = true; }
}''',
"android/graphics/Canvas.java": r'''package android.graphics;
import java.util.*;
public class Canvas {
    public final List<Paint> drawnFills = new ArrayList<>();
    public final List<Paint> drawnStrokes = new ArrayList<>();
    public final List<RectF> drawnRects = new ArrayList<>();
    public final List<float[]> drawnRadii = new ArrayList<>();
    private int depth = 0;
    public int save() { return ++depth; }
    public void restoreToCount(int count) { depth = Math.max(0, count - 1); }
    public void clipRect(int l, int t, int r, int b) {}
    public void drawPath(Path p, Paint paint) {
        if (p.lastRadii != null) drawnRadii.add(p.lastRadii.clone());
        if (paint.style == Paint.Style.STROKE) drawnStrokes.add(paint); else drawnFills.add(paint);
    }
    public void drawRect(float l, float t, float r, float b, Paint p) {
        RectF copy = new RectF();
        copy.set(l, t, r, b);
        drawnRects.add(copy);
        drawnFills.add(p);
    }
}''',
"android/graphics/drawable/Drawable.java": r'''package android.graphics.drawable;
import android.graphics.*;
public class Drawable {
    public Object getCallback() { return null; }
    private Rect bounds = new Rect();
    public void setBounds(int l, int t, int r, int b) { bounds = new Rect(l, t, r, b); }
    public Rect getBounds() { return bounds; }
    public void draw(Canvas canvas) {}
    public void setAlpha(int alpha) {}
    public void setColorFilter(ColorFilter filter) {}
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    public void invalidateSelf() {}
}''',
"android/graphics/drawable/ColorDrawable.java": r'''package android.graphics.drawable;
public class ColorDrawable extends Drawable {
    private int color;
    public ColorDrawable(int color) { this.color = color; }
    public int getColor() { return color; }
    public void setColor(int color) { this.color=color; }
}''',
"android/graphics/drawable/GradientDrawable.java": r'''package android.graphics.drawable;
public class GradientDrawable extends Drawable {
    public int color;
    public float[] radii;
    public void setColor(int c) { color = c; }
    public void setCornerRadii(float[] r) { radii = r == null ? null : r.clone(); }
    public void setCornerRadius(float value) { radii = new float[]{value,value,value,value,value,value,value,value}; }
}''',
"android/graphics/drawable/InsetDrawable.java": r'''package android.graphics.drawable;
public class InsetDrawable extends Drawable {
    public final Drawable drawable;
    public final int insetLeft, insetTop, insetRight, insetBottom;
    public InsetDrawable(Drawable d, int l, int t, int r, int b) {
        this.drawable = d; this.insetLeft = l; this.insetTop = t; this.insetRight = r; this.insetBottom = b;
    }
}''',
"android/graphics/drawable/RippleDrawable.java": r'''package android.graphics.drawable;
import android.content.res.ColorStateList;
public class RippleDrawable extends Drawable {
    public final ColorStateList color;
    public final Drawable content;
    public final Drawable mask;
    public RippleDrawable(ColorStateList c, Drawable content, Drawable mask) {
        this.color = c; this.content = content; this.mask = mask;
    }
}''',
"android/view/ViewParent.java": r'''package android.view;
public interface ViewParent {}''',
"android/view/ViewOutlineProvider.java": r'''package android.view;
public abstract class ViewOutlineProvider {
    public abstract void getOutline(View view, android.graphics.Outline outline);
}''',
"android/view/ViewTreeObserver.java": r'''package android.view;
import java.util.*;
public class ViewTreeObserver {
    public interface OnPreDrawListener { boolean onPreDraw(); }
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public final List<OnGlobalLayoutListener> layouts = new ArrayList<>();
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { layouts.add(l); }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { layouts.remove(l); }
    public final List<OnPreDrawListener> listeners = new ArrayList<>();
    public boolean isAlive() { return true; }
    public void addOnPreDrawListener(OnPreDrawListener l) { listeners.add(l); }
    public void removeOnPreDrawListener(OnPreDrawListener l) { listeners.remove(l); }
}''',
"android/view/View.java": r'''package android.view;
import android.content.Context;
import android.graphics.drawable.Drawable;
import java.util.*;
public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8;
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View view);
        void onViewDetachedFromWindow(View view);
    }
    private final List<OnAttachStateChangeListener> attachListeners = new ArrayList<>();
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener l) { attachListeners.add(l); }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener l) { attachListeners.remove(l); }
    public void setAttached(boolean attached) {
        attachedToWindow = attached;
        for (OnAttachStateChangeListener listener : new ArrayList<>(attachListeners)) {
            if (attached) listener.onViewAttachedToWindow(this);
            else listener.onViewDetachedFromWindow(this);
        }
    }
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob);
    }
    private final Context context;
    public ViewParent parent;
    private ViewGroup.LayoutParams params;
    private int id, l, t, r, b, pl, pt, pr, pb, minHeight, visibility = VISIBLE;
    private float translationY, alpha = 1f;
    private Object tag;
    private Drawable bg;
    private ViewOutlineProvider outlineProvider;
    private boolean clipToOutline;
    private boolean clickable;
    public boolean attachedToWindow = true;
    public boolean verticalScrollBarEnabled = true;
    private final ViewTreeObserver observer = new ViewTreeObserver();
    private final List<OnLayoutChangeListener> layoutListeners = new ArrayList<>();
    public View(Context c) { context = c; }
    public Context getContext() { return context; }
    public android.content.res.Resources getResources() { return context.getResources(); }
    public ViewParent getParent() { return parent; }
    public View getRootView() {
        View cur = this;
        while (cur.parent instanceof View) cur = (View) cur.parent;
        return cur;
    }
    public void setId(int id) { this.id = id; }
    public int getId() { return id; }
    public View findViewById(int query) {
        if (id == query) return this;
        if (this instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) this;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = group.getChildAt(i).findViewById(query);
                if (found != null) return found;
            }
        }
        return null;
    }
    public ViewGroup.LayoutParams getLayoutParams() { return params; }
    public void setLayoutParams(ViewGroup.LayoutParams p) { params = p; }
    public void layout(int l, int t, int r, int b) {
        int ol = this.l, ot = this.t, or = this.r, ob = this.b;
        this.l = l; this.t = t; this.r = r; this.b = b;
        for (OnLayoutChangeListener listener : new ArrayList<>(layoutListeners)) {
            listener.onLayoutChange(this, l, t, r, b, ol, ot, or, ob);
        }
    }
    public int getLeft() { return l; }
    public int getTop() { return t; }
    public float getTranslationY() { return translationY; }
    public void setTranslationY(float value) { translationY = value; }
    public float getAlpha() { return alpha; }
    public void setAlpha(float value) { alpha = value; }
    public int getBottom() { return b; }
    public int getWidth() { return r - l; }
    public int getHeight() { return b - t; }
    public int getMeasuredHeight() { return getHeight(); }
    public void setPadding(int pl, int pt, int pr, int pb) { this.pl = pl; this.pt = pt; this.pr = pr; this.pb = pb; }
    public int getPaddingLeft() { return pl; }
    public int getPaddingTop() { return pt; }
    public int getPaddingRight() { return pr; }
    public int getPaddingBottom() { return pb; }
    public void setMinimumHeight(int h) { minHeight = h; }
    public int getMinimumHeight() { return minHeight; }
    public void setVisibility(int v) { visibility = v; }
    public int getVisibility() { return visibility; }
    public boolean getGlobalVisibleRect(android.graphics.Rect rect) {
        rect.left=l; rect.top=t; rect.right=r; rect.bottom=b;
        return visibility==VISIBLE && !rect.isEmpty();
    }
    public void setTag(Object t) { tag = t; }
    public Object getTag() { return tag; }
    public View findViewWithTag(Object queryTag) { return java.util.Objects.equals(tag, queryTag) ? this : null; }
    public void setBackground(Drawable d) { bg = d; }
    public void draw(android.graphics.Canvas canvas) {}
    public Drawable getBackground() { return bg; }
    public void setOutlineProvider(ViewOutlineProvider p) { outlineProvider = p; }
    public ViewOutlineProvider getOutlineProvider() { return outlineProvider; }
    public void setClipToOutline(boolean c) { clipToOutline = c; }
    public boolean getClipToOutline() { return clipToOutline; }
    public void setClickable(boolean c) { clickable = c; }
    public boolean isClickable() { return clickable; }
    public boolean isAttachedToWindow() { return attachedToWindow; }
    public void setVerticalScrollBarEnabled(boolean enabled) { verticalScrollBarEnabled = enabled; }
    public boolean isVerticalScrollBarEnabled() { return verticalScrollBarEnabled; }
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l) { layoutListeners.add(l); }
    public void removeOnLayoutChangeListener(OnLayoutChangeListener l) { layoutListeners.remove(l); }
}''',
"android/view/ViewGroup.java": r'''package android.view;
import android.content.Context;
import java.util.*;
public class ViewGroup extends View implements ViewParent {
    public interface OnHierarchyChangeListener {
        void onChildViewAdded(View parent, View child);
        void onChildViewRemoved(View parent, View child);
    }
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
        public int width, height;
        public LayoutParams(int w, int h) { width = w; height = h; }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin,rightMargin,topMargin,bottomMargin;
        private int start=Integer.MIN_VALUE,end=Integer.MIN_VALUE;
        public MarginLayoutParams(int w,int h){super(w,h);}
        public boolean isMarginRelative(){return start!=Integer.MIN_VALUE||end!=Integer.MIN_VALUE;}
        public int getMarginStart(){return start==Integer.MIN_VALUE?leftMargin:start;}
        public int getMarginEnd(){return end==Integer.MIN_VALUE?rightMargin:end;}
        public void setMarginStart(int value){start=value;}public void setMarginEnd(int value){end=value;}
    }
    private final List<View> children = new ArrayList<>();
    private boolean clipToPadding = true;
    private OnHierarchyChangeListener hierarchyListener;
    public ViewGroup(Context c) { super(c); }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int i) { return children.get(i); }
    @Override public View findViewWithTag(Object queryTag) {
        if (java.util.Objects.equals(getTag(), queryTag)) return this;
        for (int i = 0; i < children.size(); i++) {
            View match = children.get(i).findViewWithTag(queryTag);
            if (match != null) return match;
        }
        return null;
    }
    public void addView(View v) {
        v.parent = this;
        children.add(v);
        if (hierarchyListener != null) hierarchyListener.onChildViewAdded(this, v);
    }
    public void removeView(View v) {
        if (children.remove(v)) {
            v.parent = null;
            if (hierarchyListener != null) hierarchyListener.onChildViewRemoved(this, v);
        }
    }
    public void setClipToPadding(boolean v) { clipToPadding = v; }
    public boolean getClipToPadding() { return clipToPadding; }
    public void setOnHierarchyChangeListener(OnHierarchyChangeListener l) { hierarchyListener = l; }
}''',
"android/widget/AbsListView.java": r'''package android.widget;
import android.content.Context;
import android.view.ViewGroup;
public class AbsListView extends ViewGroup {
    public AbsListView(Context c) { super(c); }
}''',
"android/widget/LinearLayout.java": r'''package android.widget;
import android.content.Context;
import android.view.ViewGroup;
public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1;
    private int orientation = HORIZONTAL;
    public LinearLayout(Context c) { super(c); }
    public void setOrientation(int o) { orientation = o; }
    public int getOrientation() { return orientation; }
}''',
"android/widget/ScrollView.java": r'''package android.widget;
public class ScrollView extends android.view.ViewGroup {public ScrollView(android.content.Context c){super(c);}}''',
"androidx/core/widget/NestedScrollView.java": r'''package androidx.core.widget;
public class NestedScrollView extends android.view.ViewGroup {public NestedScrollView(android.content.Context c){super(c);}}''',
"com/tencent/mm/view/recyclerview/WxRecyclerView.java": r'''package com.tencent.mm.view.recyclerview;
import android.content.Context;
import android.view.ViewGroup;
public class WxRecyclerView extends ViewGroup {
    public WxRecyclerView(Context c) { super(c); }
}''',
"androidx/recyclerview/widget/RecyclerView.java": r'''package androidx.recyclerview.widget;
import android.content.Context;
import android.view.ViewGroup;
public class RecyclerView extends ViewGroup {
    public RecyclerView(Context c) { super(c); }
}''',
"com/tencent/mm/ui/widget/pulldown/MMWeUIBounceView.java": r'''package com.tencent.mm.ui.widget.pulldown;
import android.content.Context;
import android.view.ViewGroup;
public class MMWeUIBounceView extends ViewGroup {
    public MMWeUIBounceView(Context c) { super(c); }
}''',
"android/widget/EditText.java": r'''package android.widget;
import android.content.Context;
public class EditText extends TextView {
    public EditText(Context c) { super(c); }
}''',
"android/widget/CompoundButton.java": r'''package android.widget;
import android.content.Context;
public class CompoundButton extends TextView {
    public CompoundButton(Context c) { super(c); }
}''',
"android/widget/ListAdapter.java": r'''package android.widget;
public interface ListAdapter {
    int getCount();
    Object getItem(int position);
    boolean isEnabled(int position);
}''',
"android/widget/ListView.java": r'''package android.widget;
import android.content.Context;
import android.graphics.drawable.Drawable;
public class ListView extends AbsListView {
    private Drawable selector, divider;
    private int dividerHeight;
    private ListAdapter adapter;
    public int firstVisiblePosition;
    public int headers, footers;
    public int getHeaderViewsCount() { return headers; }
    public int getFooterViewsCount() { return footers; }
    public ListView(Context c) { super(c); }
    public void setAdapter(ListAdapter a) { adapter = a; }
    public ListAdapter getAdapter() { return adapter; }
    public int getFirstVisiblePosition() { return firstVisiblePosition; }
    public void setSelector(Drawable d) { selector = d; }
    public Drawable getSelector() { return selector; }
    public void setDivider(Drawable d) { divider = d; }
    public Drawable getDivider() { return divider; }
    public void setDividerHeight(int h) { dividerHeight = h; }
    public int getDividerHeight() { return dividerHeight; }
}''',
"android/widget/TextView.java": r'''package android.widget;
import android.content.Context;
import android.view.View;
public class TextView extends View {
    private CharSequence text = "";
    public TextView(Context c) { super(c); }
    public void setText(CharSequence t) { text = t; }
    public CharSequence getText() { return text; }
}''',
"android/widget/ImageView.java": r'''package android.widget;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
public class ImageView extends View {
    private Drawable drawable;
    public ImageView(Context c) { super(c); }
    public void setImageDrawable(Drawable d) { drawable = d; }
    public Drawable getDrawable() { return drawable; }
}''',
"dev/weliquid/xposed/XC_MethodHook.java": r'''package dev.weliquid.xposed;
import java.lang.reflect.Member;
public class XC_MethodHook {
    public static class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;
        public boolean hasThrowable() { return false; }
    }
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}
    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}
}''',
"dev/weliquid/xposed/XposedBridge.java": r'''package dev.weliquid.xposed;
import java.lang.reflect.*;
public class XposedBridge {
    public static void log(String s) {}
    public static final java.util.Map<String,XC_MethodHook> hooks=new java.util.HashMap<>();
    public static void hookAllMethods(Class<?> cls, String name, XC_MethodHook cb) {hooks.put(cls.getName()+"#"+name,cb);}
    public static void event(Object owner,String name,boolean before)throws Throwable {
        XC_MethodHook cb=hooks.get(owner.getClass().getName()+"#"+name);
        if(cb==null)throw new AssertionError("missing hook "+name);
        XC_MethodHook.MethodHookParam p=new XC_MethodHook.MethodHookParam();p.thisObject=owner;
        if(before)cb.beforeHookedMethod(p);else cb.afterHookedMethod(p);
    }
}''',
"com/tencent/mm/ui/base/preference/MMPreference.java": r'''package com.tencent.mm.ui.base.preference;
public class MMPreference extends android.app.Activity {}''',
"com/tencent/mm/ui/chatting/AppAttachNewDownloadUI.java": "package com.tencent.mm.ui.chatting;public class AppAttachNewDownloadUI extends android.app.Activity {}",
"com/tencent/mm/plugin/subapp/ui/pluginapp/AddMoreFriendsUI.java": r'''package com.tencent.mm.plugin.subapp.ui.pluginapp;
public class AddMoreFriendsUI extends com.tencent.mm.ui.base.preference.MMPreference {}''',
"com/tencent/mm/plugin/subapp/ui/pluginapp/AddFriendSearchPreference.java": r'''package com.tencent.mm.plugin.subapp.ui.pluginapp;
public class AddFriendSearchPreference {}''',
"com/tencent/mm/plugin/subapp/ui/pluginapp/QRCodeFooterPreference.java": r'''package com.tencent.mm.plugin.subapp.ui.pluginapp;
public class QRCodeFooterPreference {}''',
"com/tencent/mm/plugin/setting/ui/setting/SettingsAboutMMHeaderPreference.java": r'''package com.tencent.mm.plugin.setting.ui.setting;
public class SettingsAboutMMHeaderPreference {}''',
"com/tencent/mm/ui/vas/VASCommonFragment.java": r'''package com.tencent.mm.ui.vas;
public class VASCommonFragment {
    public android.app.Activity activity;public android.view.View view;public Class<?> page;
    public android.app.Activity getActivity(){return activity;}public android.view.View getView(){return view;}
    public Arguments getArguments(){return new Arguments(page);}
    public static class Arguments {private final Class<?> page;public Arguments(Class<?> p){page=p;}
        public java.io.Serializable getSerializable(String key){return page;}}
}''',
"dev/weliquid/WexStore.java": r'''package dev.weliquid;
import java.util.*;
public class WexStore {
    public static final WexStore INSTANCE = new WexStore();
    public final Map<String, Boolean> flags = new HashMap<>();
    public boolean getBool(String key, boolean def) { return flags.getOrDefault(key, def); }
    public void putBool(String key, boolean v) { flags.put(key, v); }
}''',
"dev/weliquid/feature/NativeTopBarCards.java": r'''package dev.weliquid.feature;
public final class NativeTopBarCards {
    public static Object owner;public static android.view.View root;
    public static boolean isFilePreview(String n){return n.equals("com.tencent.mm.ui.chatting.AppAttachNewDownloadUI");}
    public static void syncEmbedded(Object o,android.app.Activity a,android.view.View r,String page){
        if(isFilePreview(page) || page.equals("com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI"))syncEmbedded(o,a,r);
    }
    public static void syncEmbedded(Object o,android.app.Activity a,android.view.View r){owner=o;root=r;}
    public static void releaseEmbedded(Object o){if(owner==o){owner=null;root=null;}}
}''',
"dev/weliquid/feature/SettingsTheme.java": r'''package dev.weliquid.feature;
import android.content.Context;
public final class SettingsTheme {
    public static boolean isDark(Context context) {
        return (context.getResources().getConfiguration().uiMode & 0x30) == 0x20;
    }
}''',
"dev/weliquid/feature/NavigationBarFeature.java": r'''package dev.weliquid.feature;
import android.view.View;
public final class NavigationBarFeature {
    public static View mockPager;
    static View pager() { return mockPager; }
}''',
"dev/weliquid/feature/WallpaperGlass.java": """package dev.weliquid.feature;
import android.graphics.*;
import android.view.View;
class SecondaryWallpaper { static void attach(android.app.Activity activity) {} static void attachEmbedded(View view, DiscoverPageCards.PageCard page) {} }
class WallpaperUnderlay { static View find(View v) { return HomeWallpaperFeature.enabled ? v : null; } }
class FeedCards { static void drawWallpaper(Canvas c, View v, View image, boolean toolbar) {} }
class WallpaperGlass extends android.graphics.drawable.Drawable {
    WallpaperGlass(View v, String key, float radius, boolean dark) {}
    static boolean available(View v) { return false; }
    boolean paint(Canvas c, RectF r, Path p) { return false; }
    void release() {}
}""",
"dev/weliquid/feature/HomeWallpaperFeature.java": r'''package dev.weliquid.feature;
public final class HomeWallpaperFeature {
    public static boolean enabled = false;
    static boolean isEnabled() { return enabled; }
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
    with tempfile.TemporaryDirectory(prefix="weliquid-discover-cards-") as temporary:
        base = Path(temporary)
        src, classes = base / "src", base / "classes"
        classes.mkdir(parents=True)
        for name, value in SOURCES.items():
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(value, encoding="utf-8")
        production = [FEATURE / "DiscoverPageCards.java"]
        test_sources = list((ROOT / "scripts/tests/discover-page-cards").rglob("*.java"))
        all_sources = sorted(src.rglob("*.java")) + production + sorted(test_sources)
        run([str(args.jdk / "bin/javac.exe"), "-J-Duser.language=en", "-encoding", "UTF-8", "-d", str(classes), *map(str, all_sources)])
        run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.feature.DiscoverPageCardsChecks"])
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    raise SystemExit(main())
