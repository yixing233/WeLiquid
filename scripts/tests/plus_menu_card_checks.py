"""Isolated PlusMenuCard styling, PixelCopy GPU blur, shadow margin, pre-show sizing, and detection checks."""
import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
FEATURE = ROOT / "app/src/main/java/dev/weliquid/feature"

SOURCES = {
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
    public Activity() {
        super(new Context());
        View decor = new View(this);
        decor.layout(0, 0, 1080, 2400);
        this.window = new Window(decor);
    }
    public Window getWindow() { return window; }
    public boolean isFinishing() { return false; }
    public boolean isDestroyed() { return false; }
}''',
"android/text/TextUtils.java": r'''package android.text;
public class TextUtils {
    public enum TruncateAt { START, MIDDLE, END, MARQUEE }
}''',
"android/text/TextPaint.java": r'''package android.text;
public class TextPaint {
    public float charWidthPx = 28f;
    public float measureText(String text) { return text == null ? 0f : text.length() * charWidthPx; }
}''',
"android/content/res/ColorStateList.java": r'''package android.content.res;
public class ColorStateList {
    public final int color;
    public ColorStateList(int color) { this.color = color; }
    public static ColorStateList valueOf(int color) { return new ColorStateList(color); }
    public int getDefaultColor() { return color; }
}''',
"android/graphics/Color.java": r'''package android.graphics;
public class Color {
    public static final int TRANSPARENT = 0, WHITE = 0xFFFFFFFF;
}''',
"android/graphics/PixelFormat.java": r'''package android.graphics;
public class PixelFormat { public static final int TRANSLUCENT = -3; }''',
"android/graphics/ColorFilter.java": r'''package android.graphics;
public class ColorFilter {}''',
"android/graphics/PorterDuff.java": r'''package android.graphics;
public class PorterDuff {
    public enum Mode { SRC_IN }
}''',
"android/graphics/Bitmap.java": r'''package android.graphics;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public final int width, height;
    private boolean recycled;
    public Bitmap(int w, int h) { width = w; height = h; }
    public static Bitmap createBitmap(int w, int h, Config cfg) { return new Bitmap(w, h); }
    public boolean isRecycled() { return recycled; }
    public void recycle() { recycled = true; }
}''',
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
    public float height() { return bottom - top; }
}''',
"android/graphics/Path.java": r'''package android.graphics;
public class Path {
    public enum Direction { CW }
    public void reset() {}
    public void addRoundRect(RectF r, float rx, float ry, Direction d) {}
}''',
"android/graphics/Shader.java": r'''package android.graphics;
public class Shader { public enum TileMode { CLAMP } }''',
"android/graphics/LinearGradient.java": r'''package android.graphics;
public class LinearGradient extends Shader {
    public final int color0, color1;
    public LinearGradient(float x0, float y0, float x1, float y1, int c0, int c1, TileMode mode) {
        this.color0 = c0; this.color1 = c1;
    }
}''',
"android/graphics/RuntimeShader.java": r'''package android.graphics;
import java.util.*;
public class RuntimeShader {
    public final String src;
    public final Map<String, float[]> floats = new HashMap<>();
    public RuntimeShader(String s) { src = s; }
    public void setFloatUniform(String k, float a) { floats.put(k, new float[]{a}); }
    public void setFloatUniform(String k, float a, float b) { floats.put(k, new float[]{a, b}); }
    public void setFloatUniform(String k, float a, float b, float c, float d) { floats.put(k, new float[]{a, b, c, d}); }
}''',
"android/graphics/RenderEffect.java": r'''package android.graphics;
public class RenderEffect {
    public final String kind;
    public final float radiusX, radiusY;
    public RenderEffect(String kind, float rx, float ry) { this.kind = kind; this.radiusX = rx; this.radiusY = ry; }
    public static RenderEffect createBlurEffect(float rx, float ry, Shader.TileMode mode) {
        return new RenderEffect("BLUR", rx, ry);
    }
    public static RenderEffect createBlurEffect(float rx, float ry, RenderEffect input, Shader.TileMode mode) {
        return new RenderEffect("CHAIN_BLUR", rx, ry);
    }
    public static RenderEffect createRuntimeShaderEffect(RuntimeShader shader, String uniformName) {
        return new RenderEffect("SHADER", 0f, 0f);
    }
    public static RenderEffect createChainEffect(RenderEffect outer, RenderEffect inner) {
        float rx = Math.max(outer.radiusX, inner.radiusX);
        float ry = Math.max(outer.radiusY, inner.radiusY);
        return new RenderEffect("CHAIN", rx, ry);
    }
}''',
"android/graphics/Paint.java": r'''package android.graphics;
public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;
    public enum Style { FILL, STROKE }
    public int color, alpha = 255;
    public float strokeWidth;
    public Style style = Style.FILL;
    public Shader shader;
    public Paint() {}
    public Paint(int flags) {}
    public void setColor(int c) { color = c; }
    public int getColor() { return color; }
    public void setAlpha(int a) { alpha = a; }
    public void setStyle(Style s) { style = s; }
    public void setStrokeWidth(float w) { strokeWidth = w; }
    public float getStrokeWidth() { return strokeWidth; }
    public void setShader(Shader s) { shader = s; }
    public Shader getShader() { return shader; }
    public void setColorFilter(ColorFilter f) {}
}''',
"android/graphics/Typeface.java": r'''package android.graphics;
public class Typeface {
    public static final int NORMAL = 0;
    public final String family;
    public Typeface(String f) { family = f; }
    public static Typeface create(String family, int style) { return new Typeface(family); }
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
    public final List<RenderNode> drawnNodes = new ArrayList<>();
    public boolean hardwareAccelerated = true;
    private int depth = 0;
    public boolean isHardwareAccelerated() { return hardwareAccelerated; }
    public int save() { return ++depth; }
    public void restoreToCount(int count) { depth = Math.max(0, count - 1); }
    public void clipPath(Path p) {}
    public void clipRect(float l, float t, float r, float b) {}
    public void drawColor(int color) {}
    public void translate(float dx, float dy) {}
    public void drawRenderNode(RenderNode node) { drawnNodes.add(node); }
    public void drawBitmap(Bitmap b, Rect src, RectF dst, Paint p) {}
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) {
        RectF copy = new RectF();
        copy.set(r.left, r.top, r.right, r.bottom);
        drawnRects.add(copy);
        if (p.style == Paint.Style.STROKE) drawnStrokes.add(p); else drawnFills.add(p);
    }
    public void drawRect(float l, float t, float r, float b, Paint p) {
        RectF copy = new RectF();
        copy.set(l, t, r, b);
        drawnRects.add(copy);
        drawnFills.add(p);
    }
}''',
"android/graphics/RecordingCanvas.java": r'''package android.graphics;
public class RecordingCanvas extends Canvas {}''',
"android/graphics/RenderNode.java": r'''package android.graphics;
public class RenderNode {
    public final String name;
    private boolean hasDisplayList;
    public RenderEffect renderEffect;
    public int l, t, r, b;
    public RenderNode(String name) { this.name = name; }
    public boolean hasDisplayList() { return hasDisplayList; }
    public void discardDisplayList() { hasDisplayList = false; }
    public void setPosition(int l, int t, int r, int b) { this.l = l; this.t = t; this.r = r; this.b = b; }
    public RecordingCanvas beginRecording(int w, int h) { return new RecordingCanvas(); }
    public void endRecording() { hasDisplayList = true; }
    public void setRenderEffect(RenderEffect e) { renderEffect = e; }
}''',
"android/view/PixelCopy.java": r'''package android.view;
import android.graphics.*;
import android.os.Handler;
public class PixelCopy {
    public static final int SUCCESS = 0;
    public static final int ERROR_SOURCE_INVALID = 5;
    public interface OnPixelCopyFinishedListener { void onPixelCopyFinished(int copyResult); }
    public static boolean mockSuccess = true;
    public static int requestCount = 0;
    public static Rect lastSrcRect;
    public static Bitmap lastDestBitmap;
    public static void request(Window source, Rect srcRect, Bitmap dest,
                               OnPixelCopyFinishedListener listener, Handler listenerThread) {
        requestCount++;
        lastSrcRect = srcRect;
        lastDestBitmap = dest;
        int res = mockSuccess ? SUCCESS : ERROR_SOURCE_INVALID;
        listenerThread.post(() -> listener.onPixelCopyFinished(res));
    }
}''',
"android/graphics/drawable/Drawable.java": r'''package android.graphics.drawable;
import android.graphics.*;
public class Drawable {
    private Rect bounds = new Rect();
    public int invalidations;
    public void setBounds(int l, int t, int r, int b) { bounds = new Rect(l, t, r, b); }
    public Rect getBounds() { return bounds; }
    public void draw(Canvas canvas) {}
    public int getIntrinsicHeight() { return -1; }
    public void setAlpha(int alpha) {}
    public void setColorFilter(ColorFilter filter) {}
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    public void getOutline(Outline outline) {}
    public void invalidateSelf() { invalidations++; }
}''',
"android/graphics/drawable/ColorDrawable.java": r'''package android.graphics.drawable;
public class ColorDrawable extends Drawable {
    private final int color;
    public ColorDrawable(int color) { this.color = color; }
    public int getColor() { return color; }
}''',
"android/graphics/drawable/GradientDrawable.java": r'''package android.graphics.drawable;
public class GradientDrawable extends Drawable {
    public int color;
    public float radius;
    public void setColor(int c) { color = c; }
    public void setCornerRadius(float r) { radius = r; }
}''',
"android/graphics/drawable/RippleDrawable.java": r'''package android.graphics.drawable;
import android.content.res.ColorStateList;
public class RippleDrawable extends Drawable {
    public final ColorStateList color;
    public final Drawable mask;
    public RippleDrawable(ColorStateList c, Drawable content, Drawable mask) {
        this.color = c; this.mask = mask;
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
    public final List<OnPreDrawListener> listeners = new ArrayList<>();
    public boolean alive = true;
    public boolean lastPreDrawResult = true;
    public boolean isAlive() { return alive; }
    public void addOnPreDrawListener(OnPreDrawListener l) { listeners.add(l); }
    public void removeOnPreDrawListener(OnPreDrawListener l) { listeners.remove(l); }
    public void dispatchPreDraw() {
        boolean allTrue = true;
        for (OnPreDrawListener l : new ArrayList<>(listeners)) {
            if (!l.onPreDraw()) allTrue = false;
        }
        lastPreDrawResult = allTrue;
    }
}''',
"android/view/MenuItem.java": r'''package android.view;
public interface MenuItem {
    CharSequence getTitle();
}''',
"android/view/View.java": r'''package android.view;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8, OVER_SCROLL_NEVER = 2;
    public interface OnAttachStateChangeListener {
        void onViewAttachedToWindow(View v);
        void onViewDetachedFromWindow(View v);
    }
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob);
    }
    private static final Handler VIEW_HANDLER = new Handler(Looper.getMainLooper());
    private final Context context;
    public ViewParent parent;
    private ViewGroup.LayoutParams params;
    private int l, t, r, b, pl, pt, pr, pb, minHeight, visibility = VISIBLE;
    private Object tag;
    private Drawable bg, fg;
    private ViewOutlineProvider outlineProvider;
    private boolean clipToOutline;
    public boolean attachedToWindow = true;
    public int screenX = 0, screenY = 0;
    public boolean verticalScrollBarEnabled = true;
    public int overScrollMode = 0;
    private float elevation, scaleX = 1f, scaleY = 1f, alpha = 1f, pivotX, pivotY;
    public int spotShadowColor, ambientShadowColor, invalidations, drawCount;
    public boolean throwOnDraw;
    private final ViewTreeObserver observer = new ViewTreeObserver();
    private final List<OnAttachStateChangeListener> attachListeners = new ArrayList<>();
    private final List<OnLayoutChangeListener> layoutListeners = new ArrayList<>();
    public View(Context c) { context = c; }
    public Context getContext() { return context; }
    public android.content.res.Resources getResources() { return context.getResources(); }
    public ViewParent getParent() { return parent; }
    public View getRootView() {
        View cur = this;
        while (cur.parent instanceof View) {
            cur = (View) cur.parent;
        }
        return cur;
    }
    public void draw(android.graphics.Canvas canvas) {
        if (throwOnDraw) {
            throw new RuntimeException("mock draw fail");
        }
        drawCount++;
    }
    public ViewGroup.LayoutParams getLayoutParams() { return params; }
    public void setLayoutParams(ViewGroup.LayoutParams p) { params = p; }
    public void layout(int l, int t, int r, int b) {
        int ol = this.l, ot = this.t, or = this.r, ob = this.b;
        this.l = l; this.t = t; this.r = r; this.b = b;
        for (OnLayoutChangeListener list : new ArrayList<>(layoutListeners)) {
            list.onLayoutChange(this, l, t, r, b, ol, ot, or, ob);
        }
    }
    public View findViewWithTag(Object queryTag) {
        return Objects.equals(tag, queryTag) ? this : null;
    }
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
    public void setTag(Object t) { tag = t; }
    public Object getTag() { return tag; }
    public void setBackground(Drawable d) { bg = d; }
    public Drawable getBackground() { return bg; }
    public void setForeground(Drawable d) { fg = d; }
    public Drawable getForeground() { return fg; }
    public void setOutlineProvider(ViewOutlineProvider p) { outlineProvider = p; }
    public ViewOutlineProvider getOutlineProvider() { return outlineProvider; }
    public void setClipToOutline(boolean c) { clipToOutline = c; }
    public boolean getClipToOutline() { return clipToOutline; }
    public void setElevation(float e) { elevation = e; }
    public float getElevation() { return elevation; }
    public void setOutlineSpotShadowColor(int c) { spotShadowColor = c; }
    public void setOutlineAmbientShadowColor(int c) { ambientShadowColor = c; }
    public void setVerticalScrollBarEnabled(boolean enabled) { verticalScrollBarEnabled = enabled; }
    public void setOverScrollMode(int mode) { overScrollMode = mode; }
    public void setScaleX(float v) { scaleX = v; }
    public float getScaleX() { return scaleX; }
    public void setScaleY(float v) { scaleY = v; }
    public float getScaleY() { return scaleY; }
    public void setAlpha(float v) { alpha = v; }
    public float getAlpha() { return alpha; }
    public void setPivotX(float v) { pivotX = v; }
    public void setPivotY(float v) { pivotY = v; }
    public void invalidate() { invalidations++; }
    public boolean isAttachedToWindow() { return attachedToWindow; }
    public void getLocationOnScreen(int[] loc) { loc[0] = screenX; loc[1] = screenY; }
    public boolean post(Runnable r) { return VIEW_HANDLER.post(r); }
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener l) { attachListeners.add(l); }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener l) { attachListeners.remove(l); }
    public void dispatchAttach() {
        attachedToWindow = true;
        for (OnAttachStateChangeListener l : new ArrayList<>(attachListeners)) l.onViewAttachedToWindow(this);
    }
    public void dispatchDetach() {
        attachedToWindow = false;
        for (OnAttachStateChangeListener l : new ArrayList<>(attachListeners)) l.onViewDetachedFromWindow(this);
    }
    public void addOnLayoutChangeListener(OnLayoutChangeListener l) { layoutListeners.add(l); }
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
        public int leftMargin, topMargin, rightMargin, bottomMargin;
        private int startMargin, endMargin;
        private boolean marginRelative;
        public MarginLayoutParams(int w, int h) { super(w, h); }
        public void setMargins(int l, int t, int r, int b) {
            leftMargin = l; topMargin = t; rightMargin = r; bottomMargin = b;
        }
        public boolean isMarginRelative() { return marginRelative; }
        public void setMarginStart(int s) { startMargin = s; marginRelative = true; }
        public int getMarginStart() { return startMargin; }
        public void setMarginEnd(int e) { endMargin = e; marginRelative = true; }
        public int getMarginEnd() { return endMargin; }
    }
    private final List<View> children = new ArrayList<>();
    private boolean clipChildren = true, clipToPadding = true;
    private OnHierarchyChangeListener hierarchyListener;
    public ViewGroup(Context c) { super(c); }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int i) { return children.get(i); }
    @Override public View findViewWithTag(Object queryTag) {
        if (Objects.equals(getTag(), queryTag)) return this;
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
    public void setClipChildren(boolean v) { clipChildren = v; }
    public boolean getClipChildren() { return clipChildren; }
    public void setClipToPadding(boolean v) { clipToPadding = v; }
    public boolean getClipToPadding() { return clipToPadding; }
    public void setOnHierarchyChangeListener(OnHierarchyChangeListener l) { hierarchyListener = l; }
}''',
"android/widget/LinearLayout.java": r'''package android.widget;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.ViewGroup;
public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1, SHOW_DIVIDER_BEGINNING = 1, SHOW_DIVIDER_MIDDLE = 2;
    private int orientation, showDividers, dividerPadding;
    private Drawable divider;
    public LinearLayout(Context c) { super(c); }
    public void setOrientation(int o) { orientation = o; }
    public int getOrientation() { return orientation; }
    public void setDividerDrawable(Drawable d) { divider = d; }
    public Drawable getDividerDrawable() { return divider; }
    public void setShowDividers(int s) { showDividers = s; }
    public int getShowDividers() { return showDividers; }
    public void setDividerPadding(int p) { dividerPadding = p; }
    public int getDividerPadding() { return dividerPadding; }
}''',
"android/widget/ListAdapter.java": r'''package android.widget;
public interface ListAdapter {
    int getCount();
    Object getItem(int position);
}''',
"android/widget/WrapperListAdapter.java": r'''package android.widget;
public interface WrapperListAdapter extends ListAdapter {
    ListAdapter getWrappedAdapter();
}''',
"android/widget/ListView.java": r'''package android.widget;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.ViewGroup;
public class ListView extends ViewGroup {
    private Drawable selector, divider;
    private int dividerHeight;
    private ListAdapter adapter;
    private int footerViewsCount;
    public boolean headerDividers = true, footerDividers = false;
    public ListView(Context c) { super(c); }
    public void setAdapter(ListAdapter a) { adapter = a; }
    public ListAdapter getAdapter() { return adapter; }
    public void setFooterViewsCount(int count) { footerViewsCount = count; }
    public int getFooterViewsCount() { return footerViewsCount; }
    public void setSelector(Drawable d) { selector = d; }
    public Drawable getSelector() { return selector; }
    public void setDivider(Drawable d) { divider = d; }
    public Drawable getDivider() { return divider; }
    public void setDividerHeight(int h) { dividerHeight = h; }
    public int getDividerHeight() { return dividerHeight; }
    public void setHeaderDividersEnabled(boolean e) { headerDividers = e; }
    public void setFooterDividersEnabled(boolean e) { footerDividers = e; }
}''',
"android/widget/TextView.java": r'''package android.widget;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
public class TextView extends View {
    private CharSequence text = "";
    private ColorStateList colors;
    private Typeface typeface;
    private final TextPaint paint = new TextPaint();
    public boolean singleLine;
    public int maxLines = Integer.MAX_VALUE;
    public TextUtils.TruncateAt ellipsize;
    public TextView(Context c) { super(c); }
    public void setText(CharSequence t) { text = t; }
    public CharSequence getText() { return text; }
    public void setTextColor(ColorStateList c) { colors = c; }
    public ColorStateList getTextColors() { return colors; }
    public void setTypeface(Typeface tf) { typeface = tf; }
    public Typeface getTypeface() { return typeface; }
    public TextPaint getPaint() { return paint; }
    public void setSingleLine(boolean s) { singleLine = s; }
    public void setMaxLines(int m) { maxLines = m; }
    public void setEllipsize(TextUtils.TruncateAt where) { ellipsize = where; }
}''',
"android/widget/ImageView.java": r'''package android.widget;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.view.View;
public class ImageView extends View {
    private ColorStateList tint;
    public int filterColor;
    public ImageView(Context c) { super(c); }
    public void setImageTintList(ColorStateList t) { tint = t; }
    public ColorStateList getImageTintList() { return tint; }
    public void setColorFilter(int color, PorterDuff.Mode mode) { filterColor = color; }
}''',
"android/widget/PopupWindow.java": r'''package android.widget;
import android.graphics.drawable.Drawable;
import android.view.View;
import dev.weliquid.xposed.XposedBridge;
public class PopupWindow {
    private View contentView;
    private Drawable background;
    private float elevation;
    private boolean showing;
    private int width, height;
    public int updateCalls;
    public void setContentView(View v) { contentView = v; }
    public View getContentView() { return contentView; }
    public void setBackgroundDrawable(Drawable d) { background = d; }
    public Drawable getBackground() { return background; }
    public void setElevation(float e) { elevation = e; }
    public float getElevation() { return elevation; }
    public void setWidth(int w) { width = w; }
    public int getWidth() { return width; }
    public void setHeight(int h) { height = h; }
    public int getHeight() { return height; }
    public boolean isShowing() { return showing; }
    public void update(int w, int h) {
        width = w;
        height = h;
        updateCalls++;
    }
    public void showAsDropDown(View anchor) {
        try {
            var m = PopupWindow.class.getDeclaredMethod("showAsDropDown", View.class);
            XposedBridge.dispatchBefore(m, this, new Object[]{anchor});
            if (contentView != null && contentView.parent == null && background != null) {
                android.view.ViewGroup bgWrapper = new android.view.ViewGroup(contentView.getContext());
                bgWrapper.addView(contentView);
            }
            showing = true;
            XposedBridge.dispatchAfter(m, this, new Object[]{anchor});
        } catch (Throwable e) { throw new RuntimeException(e); }
    }
    public void showAtLocation(View parent, int gravity, int x, int y) {
        try {
            var m = PopupWindow.class.getDeclaredMethod("showAtLocation", View.class, int.class, int.class, int.class);
            XposedBridge.dispatchBefore(m, this, new Object[]{parent, gravity, x, y});
            if (contentView != null && contentView.parent == null && background != null) {
                android.view.ViewGroup bgWrapper = new android.view.ViewGroup(contentView.getContext());
                bgWrapper.addView(contentView);
            }
            showing = true;
            XposedBridge.dispatchAfter(m, this, new Object[]{parent, gravity, x, y});
        } catch (Throwable e) { throw new RuntimeException(e); }
    }
    public void dismiss() {
        showing = false;
        try {
            XposedBridge.dispatchAfter(PopupWindow.class.getDeclaredMethod("dismiss"),
                    this, new Object[0]);
        } catch (Throwable e) { throw new RuntimeException(e); }
    }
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
import java.util.*;
public class XposedBridge {
    public static final Map<Member, List<XC_MethodHook>> hooks = new HashMap<>();
    public static final List<String> logs = new ArrayList<>();
    public static void log(String s) { logs.add(s); }
    public static void hookAllMethods(Class<?> cls, String name, XC_MethodHook cb) {
        for (Method m : cls.getDeclaredMethods()) {
            if (name.equals(m.getName())) hooks.computeIfAbsent(m, k -> new ArrayList<>()).add(cb);
        }
    }
    public static void dispatchBefore(Member m, Object receiver, Object[] args) throws Throwable {
        List<XC_MethodHook> list = hooks.get(m);
        if (list == null) return;
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.method = m; p.thisObject = receiver; p.args = args;
        for (XC_MethodHook cb : list) cb.beforeHookedMethod(p);
    }
    public static void dispatchAfter(Member m, Object receiver, Object[] args) throws Throwable {
        List<XC_MethodHook> list = hooks.get(m);
        if (list == null) return;
        XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
        p.method = m; p.thisObject = receiver; p.args = args;
        for (XC_MethodHook cb : list) cb.afterHookedMethod(p);
    }
}''',
"dev/weliquid/WexStore.java": r'''package dev.weliquid;
import java.util.*;
public class WexStore {
    public static final WexStore INSTANCE = new WexStore();
    public final Map<String, Boolean> flags = new HashMap<>();
    public boolean getBool(String key, boolean def) { return flags.getOrDefault(key, def); }
    public void putBool(String key, boolean v) { flags.put(key, v); }
}''',
"dev/weliquid/feature/HomeTopBarCards.java": r'''package dev.weliquid.feature;
public final class HomeTopBarCards {
    static final String KEY_ENABLED = "top_floating_cards";
    public static android.view.View mockRootView;
    static android.view.View activeRootView() { return mockRootView; }
}''',
"dev/weliquid/feature/SettingsTheme.java": r'''package dev.weliquid.feature;
import android.content.Context;
public final class SettingsTheme {
    public static boolean isDark(Context context) {
        return (context.getResources().getConfiguration().uiMode & 0x30) == 0x20;
    }
}''',
"dev/weliquid/feature/LiquidGlassLayer.java": r'''package dev.weliquid.feature;
public final class LiquidGlassLayer {
    static final int AUTO_OPACITY = -1;
}''',
"dev/weliquid/feature/ChatGlassSurface.java": r'''package dev.weliquid.feature;
public final class ChatGlassSurface {
    static final int PLAIN = 0, FROSTED = 1, LIQUID = 2;
    public static int mode = LIQUID, blurDp = 8, opacity = LiquidGlassLayer.AUTO_OPACITY;
    static int mode() { return mode; }
    static int blurRadiusDp(int m) { return blurDp; }
    static int opacity() { return opacity; }
    static int mode(String component) { return mode(); }
    static int blurRadiusDp(String component,int m) { return blurRadiusDp(m); }
    static int opacity(String component) { return opacity(); }
}''',
"dev/weliquid/feature/LiquidGlassSettings.java": '''package dev.weliquid.feature;class LiquidGlassSettings {float refraction=1,edgeWidth=24,dispersion=0,highlight=1,saturation=1.5f;}''',
"dev/weliquid/feature/GlassMaterialSettings.java": '''package dev.weliquid.feature;class GlassMaterialSettings {static LiquidGlassSettings value=new LiquidGlassSettings();static LiquidGlassSettings optics(String component){return value;}}''',
"dev/weliquid/feature/LiquidGlassShaders.java": r'''package dev.weliquid.feature;
final class LiquidGlassShaders {
    static final String COLOR_CONTROLS = "color";
    static final String UNPREMULTIPLY = "unpremultiply";
    static final String LENS = "lens";
    static final String LENS_DISPERSION = "dispersion";
}''',
"dev/weliquid/feature/PlusMenuExtra.java": r'''package dev.weliquid.feature;
import android.view.ViewGroup;
import java.util.*;
public final class PlusMenuExtra {
    interface SyncListener {
        void onSynced(ViewGroup host);
    }
    static volatile SyncListener syncListener;
    public static final Map<ViewGroup, ViewGroup> mockGroups = new WeakHashMap<>();
    public static int mockExpectedExtraRows = 0;
    static ViewGroup extraGroupFor(ViewGroup host) { return mockGroups.get(host); }
    static int expectedExtraRowCount() { return mockExpectedExtraRows; }
    public static void notifySynced(ViewGroup host) {
        SyncListener listener = syncListener;
        if (listener != null) listener.onSynced(host);
    }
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
    with tempfile.TemporaryDirectory(prefix="weliquid-plus-menu-card-") as temporary:
        base = Path(temporary)
        src, classes = base / "src", base / "classes"
        classes.mkdir(parents=True)
        for name, value in SOURCES.items():
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(value, encoding="utf-8")
        production = [FEATURE / "PlusMenuCard.java"]
        test_sources = list((ROOT / "scripts/tests/plus-menu-card").rglob("*.java"))
        all_sources = sorted(src.rglob("*.java")) + production + sorted(test_sources)
        run([str(args.jdk / "bin/javac.exe"), "-J-Duser.language=en", "-encoding", "UTF-8", "-d", str(classes), *map(str, all_sources)])
        run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.feature.PlusMenuCardChecks"])
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    raise SystemExit(main())
