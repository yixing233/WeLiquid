"""Real Moments, native, and home top bar card features against isolated host doubles; no GPU/device claim."""
import argparse
from pathlib import Path
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    args = parser.parse_args()
    sources = dict(runpy.run_path(str(ROOT / "scripts/tests/chat-header-toolbar-checks.py"))["SOURCES"])

    def replace(path, old, new):
        assert old in sources[path], (path, old)
        sources[path] = sources[path].replace(old, new)

    sources["dev/weliquid/feature/SecondaryWallpaper.java"] = """package dev.weliquid.feature;
class SecondaryWallpaper { static boolean isChatHistory(String page) { return false; } }"""
    replace("dev/weliquid/feature/SystemBarsCoordinator.java", "public static int forcedTop;",
            "public static int forcedTop; static Boolean foreground; static Boolean chatForeground(android.app.Activity a){return foreground;}")
    sources["com/tencent/mm/ui/SingleChatInfoUI.java"] = "package com.tencent.mm.ui; public class SingleChatInfoUI extends android.app.Activity {}"
    sources["com/tencent/mm/chatroom/ui/ChatroomInfoUI.java"] = "package com.tencent.mm.chatroom.ui; public class ChatroomInfoUI extends android.app.Activity {}"
    sources["dev/weliquid/feature/GlassAction.java"] = """package dev.weliquid.feature;
class GlassAction {
    static android.view.View lastShown;
    static GlassAction sync(GlassAction old, android.view.View view, boolean dark) {
        if (view != null && view.isShown()) lastShown = view;
        return view == null ? null : new GlassAction();
    }
    void restore() {}
}"""
    replace("android/R.java", "content=16908290", "text1=16908308,content=16908290")
    replace("dev/weliquid/WexStore.java", "public class WexStore {", "public class WexStore {public void invalidateCache(){}")
    sources["dev/weliquid/feature/GlassMaterialSettings.java"] = "package dev.weliquid.feature; class GlassMaterialSettings {static void refresh(){}static long revision(){return 0;}}"
    sources["dev/weliquid/feature/LiquidGlassSettings.java"] = "package dev.weliquid.feature; class LiquidGlassSettings {static void refresh(){}}"
    replace("android/content/res/Resources.java", "public class Resources {", 'public class Resources {public int getIdentifier(String n,String t,String p){return n.equals("actionbar_up_indicator")?700:0;}')
    replace("android/view/View.java", "public void setClickable(boolean v){}", "public void setClickable(boolean v){clickable=v;}")
    replace("android/view/View.java", "public void setOnClickListener(OnClickListener c){}public void setOnLongClickListener(OnLongClickListener c){}", "public OnClickListener click;public OnLongClickListener longClick;public void setOnClickListener(OnClickListener c){click=c;setClickable(true);}public void setOnLongClickListener(OnLongClickListener c){longClick=c;}public boolean isLongClickable(){return longClick!=null;}public boolean performClick(){if(click!=null)click.onClick(this);return click!=null;}public boolean performLongClick(){return longClick!=null&&longClick.onLongClick(this);}")
    replace("android/view/View.java", "public float getTranslationY(){return translationY;} public void setTranslationY(float value){translationY=value;}", "public float getTranslationY(){return translationY;} public void setTranslationY(float value){translationY=value;}public float transitionAlpha=1f;public float getTransitionAlpha(){return transitionAlpha;}public void setTransitionAlpha(float v){transitionAlpha=v;}")
    replace("android/view/View.java", "float x=l+translationX,y=t+translationY;for(View v=parent instanceof View?(View)parent:null;v!=null;v=v.parent instanceof View?(View)v.parent:null){x+=v.l+v.translationX;y+=v.t+v.translationY;}", "float x=l+translationX,y=t+translationY;for(View v=parent instanceof View?(View)parent:null;v!=null;v=v.parent instanceof View?(View)v.parent:null){x=x*v.scaleX+v.l+v.translationX-v.getScrollX();y=y*v.scaleY+v.t+v.translationY;}")
    replace("android/app/Activity.java", "protected void onResume()", "public String getPackageName(){return \"com.tencent.mm\";}protected void onPostResume(){}protected void onStop(){}protected void onResume()")
    replace("android/widget/ImageView.java", "private android.graphics.drawable.Drawable drawable;", "private android.graphics.ColorFilter filter;public android.graphics.ColorFilter getColorFilter(){return filter;}public void setColorFilter(android.graphics.ColorFilter f){filter=f;}private android.graphics.drawable.Drawable drawable;")
    replace("android/widget/TextView.java", "public void setTextColor(int color){textColor=color;}", "private android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(0);public android.content.res.ColorStateList getTextColors(){return colors;}public void setTextColor(int c){setTextColor(android.content.res.ColorStateList.valueOf(c));}public void setTextColor(android.content.res.ColorStateList c){colors=c;}public android.text.Layout getLayout(){return null;}public int getTotalPaddingLeft(){return getPaddingLeft();}public int getScrollX(){return 0;}")
    replace("android/graphics/Rect.java", "public void set(Rect other)", "public void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;}public void set(Rect other)")
    replace("android/graphics/Canvas.java", "public class Canvas {", "public class Canvas {public boolean isHardwareAccelerated(){return true;}")
    replace("android/graphics/Paint.java", "public void setStrokeWidth(float value){strokeWidth=value;}", "public void setStrokeWidth(float value){strokeWidth=value;}public float getStrokeWidth(){return strokeWidth;}")
    replace("android/graphics/PixelFormat.java", "TRANSLUCENT=-3,OPAQUE=-1", "TRANSPARENT=-2,TRANSLUCENT=-3,OPAQUE=-1")
    replace("android/graphics/drawable/Drawable.java", "public void invalidateSelf(){}", "public interface Callback {void invalidateDrawable(Drawable who);void scheduleDrawable(Drawable who,Runnable what,long when);void unscheduleDrawable(Drawable who,Runnable what);}private Callback cb;public void setCallback(Callback c){cb=c;}public void invalidateSelf(){if(cb!=null)cb.invalidateDrawable(this);}public void scheduleSelf(Runnable what,long when){if(cb!=null)cb.scheduleDrawable(this,what,when);}public void unscheduleSelf(Runnable what){if(cb!=null)cb.unscheduleDrawable(this,what);}public int[] getState(){return new int[0];}public boolean getPadding(android.graphics.Rect p){p.set(0,0,0,0);return false;}protected void onBoundsChange(android.graphics.Rect bounds){}public android.graphics.Rect getDirtyBounds(){return bounds;}public void getOutline(android.graphics.Outline o){}")
    replace("android/content/Context.java", "public android.content.res.Resources getResources(){return resources;}", "public android.content.res.Resources getResources(){return resources;}public String getPackageName(){return \"com.tencent.mm\";}")
    replace("android/view/View.java", "public int getTop(){return t;}", "public static final int SYSTEM_UI_FLAG_LAYOUT_STABLE=256,SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN=1024;private int sysUiVis;public int getSystemUiVisibility(){return sysUiVis;}public void setSystemUiVisibility(int v){sysUiVis=v;}public int getTop(){return t;}public void setPaddingRelative(int s,int top,int e,int bot){setPadding(s,top,e,bot);}")
    replace("android/graphics/RectF.java", "public RectF(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}", "public RectF(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}public RectF(RectF r){this(r.left,r.top,r.right,r.bottom);}@Override public boolean equals(Object o){if(!(o instanceof RectF))return false;RectF r=(RectF)o;return left==r.left&&top==r.top&&right==r.right&&bottom==r.bottom;}")
    replace("dev/weliquid/feature/FloatingHeaderStyle.java", "public static class WindowHeaderState {}", "public static class WindowHeaderState {public final java.lang.ref.WeakReference<View> overlay,body;public final Boolean overlayMode;public final int bodyTop;public WindowHeaderState(View o,Boolean m,View b){overlay=new java.lang.ref.WeakReference<>(o);body=new java.lang.ref.WeakReference<>(b);overlayMode=m;bodyTop=b==null?0:b.getPaddingTop();}}")
    replace("dev/weliquid/feature/FloatingHeaderStyle.java", "public static WindowHeaderState applyWindowHeader(View l,View h,android.app.Activity a,WindowHeaderState s){return s==null?new WindowHeaderState():s;}", """public static Boolean isOverlayMode(View o){if(o==null)return null;try{Object v=o.getClass().getMethod("isInOverlayMode").invoke(o);return v instanceof Boolean?(Boolean)v:null;}catch(Throwable ignored){return null;}}
 public static WindowHeaderState applyWindowHeader(View l,View h,android.app.Activity a,WindowHeaderState s){if(h==null||h.getParent()==l)return s;View o=null;for(View c=h;c!=null;c=c.getParent() instanceof View?(View)c.getParent():null){if("androidx.appcompat.widget.ActionBarOverlayLayout".equals(c.getClass().getName())){o=c;break;}}View b=a.findViewById(android.R.id.content);if(s==null||s.overlay.get()!=o||s.body.get()!=b){restoreWindowHeader(s);s=new WindowHeaderState(o,isOverlayMode(o),b);}if(o!=null){try{o.getClass().getMethod("setOverlayMode",boolean.class).invoke(o,true);}catch(Throwable ignored){}}if(b!=null&&b.getPaddingTop()!=0)b.setPadding(b.getPaddingLeft(),0,b.getPaddingRight(),b.getPaddingBottom());return s;}""")
    replace("dev/weliquid/feature/FloatingHeaderStyle.java", "public static void restoreWindowHeader(WindowHeaderState s){}", """public static void restoreWindowHeader(WindowHeaderState s){if(s==null)return;View o=s.overlay.get(),b=s.body.get();if(o!=null&&s.overlayMode!=null){try{o.getClass().getMethod("setOverlayMode",boolean.class).invoke(o,s.overlayMode);}catch(Throwable ignored){}}if(b!=null&&b.getPaddingTop()==0)b.setPadding(b.getPaddingLeft(),s.bodyTop,b.getPaddingRight(),b.getPaddingBottom());}""")
    replace("android/graphics/drawable/Drawable.java", "public void setBounds(android.graphics.Rect b){bounds=b;}", "public void setBounds(android.graphics.Rect b){bounds=b;onBoundsChange(bounds);}")
    replace("android/graphics/drawable/Drawable.java", "public void setBounds(int l,int t,int r,int b){bounds=new android.graphics.Rect();bounds.left=l;bounds.top=t;bounds.right=r;bounds.bottom=b;}", "public void setBounds(int l,int t,int r,int b){bounds=new android.graphics.Rect();bounds.left=l;bounds.top=t;bounds.right=r;bounds.bottom=b;onBoundsChange(bounds);}")
    replace("dev/weliquid/xposed/XposedHelpers.java", "public class XposedHelpers {", "public class XposedHelpers {public static Object callMethod(Object target,String name,Object... args){try{Class<?>[] types=new Class<?>[args.length];for(int i=0;i<args.length;i++)types[i]=args[i] instanceof Boolean?boolean.class:args[i] instanceof Integer?int.class:args[i].getClass();return XposedBridge.invoke(target,name,types,args);}catch(Throwable e){throw new RuntimeException(e);}}")
    replace("dev/weliquid/feature/HostTargetResolver.java", "public static int calls;", "public static ClassLoader hostClassLoader(){return HostTargetResolver.class.getClassLoader();}public static int calls;")
    replace("dev/weliquid/feature/ChatGlassSurface.java", "public int color,mode,glassBlur;", "public boolean running;public android.view.View source;public int color,mode,glassBlur;")
    replace("dev/weliquid/feature/ChatGlassSurface.java", "public ViewBackdropSampler sharedSampler(){return new ViewBackdropSampler();}", "public ViewBackdropSampler sharedSampler(){running=true;return new ViewBackdropSampler();}")
    replace("dev/weliquid/feature/ChatGlassSurface.java", "public void stop(){stops++;}public void backdrop(android.view.View source,android.view.View content){}", "public void stop(){stops++;running=false;source=null;}public void backdrop(android.view.View source,android.view.View content){this.source=source;}")
    replace("dev/weliquid/feature/ChatWindowInsetsCoordinator.java", "public static boolean isBottomOwned(android.view.Window w){return owned;}", "public static boolean topOwned;public static boolean isTopOwned(android.view.Window w){return topOwned;}public static boolean isBottomOwned(android.view.Window w){return owned;}")
    replace("android/content/Intent.java", "private String action;", """private String action;
        private final java.util.Map<String,String> extras=new java.util.HashMap<>();
        public Intent putExtra(String k,String v){extras.put(k,v);return this;}
        public String getStringExtra(String k){return extras.get(k);}""")
    replace("android/app/Activity.java", "public boolean finishing,destroyed;", """public boolean finishing,destroyed;
        private final android.content.Intent intent=new android.content.Intent();
        public android.content.Intent getIntent(){return intent;}""")
    replace("android/view/View.java", "public int getTop(){return t;}", """public int getTop(){return t;}
        private boolean enabled=true; public boolean isEnabled(){return enabled;}
        public void setEnabled(boolean e){enabled=e;} public boolean hasOnClickListeners(){return click!=null;}
        private final ViewOverlay overlay=new ViewOverlay(); public ViewOverlay getOverlay(){return overlay;}""")
    replace("android/graphics/Paint.java", "public int color;", "public int color;public int getColor(){return color;}")
    sources.update({
        "android/graphics/drawable/StateListDrawable.java": """package android.graphics.drawable;
        public class StateListDrawable extends Drawable {
            private final java.util.Map<Integer,Drawable> items=new java.util.HashMap<>();
            public void addState(int[] states,Drawable d){items.put(states.length==0?0:states[0],d);}
            public Drawable forState(int state){return items.get(state);}
        }""",
        "android/widget/Button.java": "package android.widget;public class Button extends TextView {public Button(android.content.Context c){super(c);}}",
        "android/view/ViewOverlay.java": """package android.view;import android.graphics.drawable.Drawable;
        public class ViewOverlay {
            public final java.util.List<Drawable> items=new java.util.ArrayList<>();
            public void add(Drawable d){items.add(d);}
            public void remove(Drawable d){items.remove(d);}
        }""",
        "com/tencent/mm/ui/chatting/AppAttachNewDownloadUI.java": "package com.tencent.mm.ui.chatting;public class AppAttachNewDownloadUI extends android.app.Activity {}",
        "com/tencent/mm/plugin/mall/ui/MallIndexUIv2.java": "package com.tencent.mm.plugin.mall.ui;public class MallIndexUIv2 extends android.app.Activity {}",
        "com/tencent/mm/plugin/sns/ui/SnsUserUI.java": "package com.tencent.mm.plugin.sns.ui;public class SnsUserUI extends android.app.Activity {}",
        "com/tencent/mm/ui/chatting/gallery/ImageGalleryUI.java": "package com.tencent.mm.ui.chatting.gallery; public class ImageGalleryUI extends android.app.Activity {}",
        "com/tencent/mm/pluginsdk/ui/tools/MiniQBReaderUI.java": "package com.tencent.mm.pluginsdk.ui.tools; public class MiniQBReaderUI extends android.app.Activity {}",
        "com/tencent/mm/plugin/lite/ui/WxaLiteAppLiteUI.java": "package com.tencent.mm.plugin.lite.ui;public class WxaLiteAppLiteUI extends android.app.Activity {}",
        "dev/weliquid/feature/HomeActionPreview.java": """package dev.weliquid.feature;
            class HomeActionPreview {
                boolean visible, hasLeft, captured, active;
                void clear(){ visible = captured = active = false; }
                void remember(android.app.Activity a, android.view.View v, android.view.View p,
                              android.graphics.RectF r, java.util.List<android.graphics.RectF> b) {
                    if (!active && b.size() == 2) { captured = true; hasLeft = !r.isEmpty(); }
                }
                void extend(){ active = true; }
                boolean active(){ return active; }
                boolean fits(android.view.View v){ return captured; }
                void draw(android.graphics.Canvas c){}
            }""",

        "com/tencent/mm/plugin/forcenotify/ui/ForceNotifyAcceptUI.java": '''package com.tencent.mm.plugin.forcenotify.ui;
public class ForceNotifyAcceptUI extends android.app.Activity {}''',
        "com/tencent/mm/framework/app/UIPageFragmentActivity.java": '''package com.tencent.mm.framework.app;
public class UIPageFragmentActivity extends android.app.Activity {}''',
        "com/tencent/mm/plugin/offline/ui/WalletOfflineCoinPurseUI.java": '''package com.tencent.mm.plugin.offline.ui;
public class WalletOfflineCoinPurseUI extends android.app.Activity {}''',
        "com/tencent/mm/plugin/collect/ui/CollectMainUI.java": '''package com.tencent.mm.plugin.collect.ui;
public class CollectMainUI extends android.app.Activity {}''',
        "com/tencent/kinda/framework/app/KindaPlatformLayout.java": '''package com.tencent.kinda.framework.app;
public class KindaPlatformLayout extends android.widget.LinearLayout {
    public KindaPlatformLayout(android.content.Context c){super(c);}
}''',
        "android/os/SystemClock.java": "package android.os;public class SystemClock {public static long uptime=1000L;public static long uptimeMillis(){return uptime;}}",
        "androidx/appcompat/widget/ActionBarOverlayLayout.java": "package androidx.appcompat.widget;public class ActionBarOverlayLayout extends android.view.ViewGroup {private boolean overlayMode;public ActionBarOverlayLayout(android.content.Context c){super(c);}public boolean isInOverlayMode(){return overlayMode;}public void setOverlayMode(boolean enabled){overlayMode=enabled;}}",
        "com/tencent/mm/ui/base/CustomViewPager.java": "package com.tencent.mm.ui.base;public class CustomViewPager extends android.view.ViewGroup {private int current;public int offset;public CustomViewPager(android.content.Context c){super(c);}public int getCurrentItem(){return current;}public void setCurrentItem(int item){current=item;}@Override public int getScrollX(){return current*getWidth()+offset;}}",
        "com/tencent/mm/ui/FrostedContentView.java": "package com.tencent.mm.ui;public class FrostedContentView extends android.view.ViewGroup {public FrostedContentView(android.content.Context c){super(c);}}",
        "com/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout.java": """package com.tencent.mm.ui.widget;
public class EdgeToEdgeWrapperLayout extends android.widget.FrameLayout {
    public enum StatusBarStrategy { ALWAYS_SHOW, ALWAYS_HIDE }
    private StatusBarStrategy strategy = StatusBarStrategy.ALWAYS_SHOW;
    private int statusColor;
    public EdgeToEdgeWrapperLayout(android.content.Context c){super(c);}
    public StatusBarStrategy getStatusBarStrategy(){return strategy;}
    public void setStatusBarStrategy(StatusBarStrategy s){strategy=s;}
    public int getStatusBarBackgroundColor(){return statusColor;}
    public void setStatusBarBackgroundColor(int c){statusColor=c;}
}""",
        "com/tencent/mm/ui/conversation/ConversationListView.java": "package com.tencent.mm.ui.conversation;public class ConversationListView extends android.widget.ListView {public ConversationListView(android.content.Context c){super(c);}}",
        "android/text/Layout.java": "package android.text;public abstract class Layout {public abstract int getLineCount();public abstract float getLineLeft(int line);public abstract float getLineRight(int line);}",
        "android/widget/ScrollView.java": "package android.widget;public class ScrollView extends android.view.ViewGroup {public ScrollView(android.content.Context c){super(c);}}",
        "dev/weliquid/feature/NavigationBarFeature.java": "package dev.weliquid.feature;public class NavigationBarFeature {public static android.view.View pager(){return null;}}",
        "dev/weliquid/feature/LucideIcons.java": "package dev.weliquid.feature;public class LucideIcons {public static android.graphics.Bitmap bitmap(String name,int size,int color,float padding){return new android.graphics.Bitmap();}}",
        "android/graphics/drawable/BitmapDrawable.java": "package android.graphics.drawable;public class BitmapDrawable extends Drawable {public BitmapDrawable(android.content.res.Resources resources,android.graphics.Bitmap bitmap){}}",
        "com/tencent/mm/ui/widget/imageview/WeImageView.java": "package com.tencent.mm.ui.widget.imageview;public class WeImageView extends android.widget.ImageView {private int iconColor=-1;public int colorWrites;public boolean p=true,o;public void setEnableColorFilter(boolean value){p=value;}public void setClearColorFilter(boolean value){o=value;}public WeImageView(android.content.Context c){super(c);}public int getIconColor(){return iconColor;}public void setIconColor(int c){iconColor=c;colorWrites++;}}",
        "android/content/res/ColorStateList.java": "package android.content.res;public class ColorStateList {private int c;public static ColorStateList valueOf(int c){ColorStateList s=new ColorStateList();s.c=c;return s;}public int getDefaultColor(){return c;}}",
        "android/graphics/PorterDuff.java": "package android.graphics;public class PorterDuff {public enum Mode {SRC_IN}}",
        "android/graphics/PorterDuffColorFilter.java": "package android.graphics;public class PorterDuffColorFilter extends ColorFilter {public final int color;public PorterDuffColorFilter(int c,PorterDuff.Mode m){color=c;}}",
        "android/widget/AbsListView.java": """package android.widget;
public class AbsListView extends android.view.ViewGroup {
    public int firstVisiblePosition, selectionCalls, lastSelectedPosition = -1;
    public AbsListView(android.content.Context c){super(c);}
    public int getFirstVisiblePosition(){return firstVisiblePosition;}
    public void setSelection(int position){selectionCalls++;lastSelectedPosition=position;firstVisiblePosition=position;}
}""",
        "android/widget/ListView.java": """package android.widget;
public class ListView extends AbsListView {
    public int listPaddingTop, selectionFromTopCalls, lastSelectionFromTopY = Integer.MIN_VALUE;
    public ListView(android.content.Context c){super(c);}
    @Override public void layout(int l, int t, int r, int b){
        super.layout(l, t, r, b);
        listPaddingTop = getPaddingTop();
    }
    public void setSelectionFromTop(int position, int y){
        selectionFromTopCalls++;
        lastSelectionFromTopY = y;
        firstVisiblePosition = position;
        int dy = (listPaddingTop + y) - (getChildCount() > 0 ? getChildAt(0).getTop() : 0);
        for (int i = 0; i < getChildCount(); i++) {
            android.view.View c = getChildAt(i);
            c.layout(c.getLeft(), c.getTop() + dy, c.getLeft() + c.getWidth(), c.getTop() + dy + c.getHeight());
        }
    }
}""",
        "androidx/recyclerview/widget/RecyclerView.java": """package androidx.recyclerview.widget;
public class RecyclerView extends android.view.ViewGroup {
    public boolean canScrollUp, blockScrollBy;
    public int firstAdapterPosition, scrollByCalls, scrollByY, scrollToPositionCalls;
    public RecyclerView(android.content.Context c){super(c);}
    public int getChildAdapterPosition(android.view.View child){
        return getChildCount() > 0 && child == getChildAt(0) ? firstAdapterPosition : 1;
    }
    @Override public boolean canScrollVertically(int direction){
        if (direction < 0) return canScrollUp || (getChildCount() > 0 && getChildAt(0).getTop() < getPaddingTop());
        return false;
    }
    @Override public void scrollBy(int x, int y){
        scrollByCalls++;
        if (blockScrollBy) return;
        scrollByY += y;
        for (int i = 0; i < getChildCount(); i++) {
            android.view.View c = getChildAt(i);
            c.layout(c.getLeft(), c.getTop() - y, c.getLeft() + c.getWidth(), c.getTop() - y + c.getHeight());
        }
    }
    public void scrollToPosition(int pos){
        scrollToPositionCalls++;
        if (pos == 0 && getChildCount() > 0) {
            int dy = getPaddingTop() - getChildAt(0).getTop();
            for (int i = 0; i < getChildCount(); i++) {
                android.view.View c = getChildAt(i);
                c.layout(c.getLeft(), c.getTop() + dy, c.getLeft() + c.getWidth(), c.getTop() + dy + c.getHeight());
            }
        }
    }
}""",
        "com/tencent/mm/ui/base/MMPullDownView.java": "package com.tencent.mm.ui.base;public class MMPullDownView extends android.view.ViewGroup {public int scrollY;public MMPullDownView(android.content.Context c){super(c);}@Override public int getScrollY(){return scrollY;}}",
        "androidx/core/widget/NestedScrollView.java": "package androidx.core.widget;public class NestedScrollView extends android.view.ViewGroup {public NestedScrollView(android.content.Context c){super(c);}}",
        "com/tencent/mm/ui/widget/pulldown/MMWeUIBounceView.java": "package com.tencent.mm.ui.widget.pulldown;public class MMWeUIBounceView extends android.widget.FrameLayout {public MMWeUIBounceView(android.content.Context c){super(c);}}",
        "android/webkit/WebView.java": "package android.webkit;public class WebView extends android.view.ViewGroup {public WebView(android.content.Context c){super(c);}}",
        "dev/weliquid/feature/ViewBackdropSampler.java": "package dev.weliquid.feature;public class ViewBackdropSampler {}",
        "dev/weliquid/feature/SidePanelComposeBridge.java": 'package dev.weliquid.feature;public class SidePanelComposeBridge {static final String TAG="mdl_isolated_side_panel";}',
        "dev/weliquid/feature/ProgressiveTopBlur.java": "package dev.weliquid.feature;public class ProgressiveTopBlur {public static final float HEIGHT_FACTOR=1.18f;public int draws,top,bottom,releases;public boolean dark;public void draw(android.graphics.Canvas c,ViewBackdropSampler s,int w,int t,int b,float d,boolean dark,float a){draws++;top=t;bottom=b;this.dark=dark;}public void release(){releases++;}}",
        "com/tencent/mm/plugin/gallery/ui/AlbumPreviewUI.java": "package com.tencent.mm.plugin.gallery.ui;public class AlbumPreviewUI extends android.app.Activity {}",
        "com/tencent/mm/plugin/subapp/ui/gallery/GestureGalleryUI.java": "package com.tencent.mm.plugin.subapp.ui.gallery;public class GestureGalleryUI extends android.app.Activity {}",
        "dev/weliquid/feature/LiquidGlassDecoration.java": "package dev.weliquid.feature;public class LiquidGlassDecoration {public void dropShadow(android.graphics.Canvas c,android.graphics.RectF r,float radius,float density,boolean dark){}public void release(){}}",
        "com/tencent/mm/plugin/sns/ui/improve/ImproveSnsTimelineUI.java": """package com.tencent.mm.plugin.sns.ui.improve;
public class ImproveSnsTimelineUI extends android.app.Activity {
 public boolean frosted;public int frostAlpha;public void setActionbarFrosted(boolean value){frosted=value;}
 public void setActionbarFrosted(boolean value,int a,int b,int alpha){frosted=value;frostAlpha=alpha;}
}
""",
    })
    sources["dev/weliquid/feature/HomeWallpaperFeature.java"] = """package dev.weliquid.feature;
final class HomeWallpaperFeature {
    static boolean isFolded(android.app.Activity activity) {
        return activity.getClass().getName().equals("com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI");
    }
}"""
    sources["dev/weliquid/feature/FeedCards.java"] = """package dev.weliquid.feature;
final class FeedCards {
    static android.view.View image;
    static android.view.View wallpaper(android.view.View host) { return image; }
    static void drawWallpaper(android.graphics.Canvas canvas, android.view.View host, android.view.View image, boolean bar) {}
}"""
    runpy.run_path(str(Path(__file__).with_name("file_icon_doubles.py")))["add_file_icons"](sources)
    replace("android/widget/ImageView.java", "private android.graphics.drawable.Drawable drawable;",
            "public int source=1;public int getSourceResId(){return source;}private android.graphics.drawable.Drawable drawable;")
    with tempfile.TemporaryDirectory(prefix="weliquid-moments-") as temp:
        temp = Path(temp)
        files = []
        for name, content in sources.items():
            file = temp / "src" / name
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(content, encoding="utf-8")
            files.append(file)
        files += [ROOT / "app/src/main/java/dev/weliquid/feature/HomeTopBarCards.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/ConversationDividerGuard.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/MomentsTopBarCards.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/NativeTopBarCards.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/AttachmentPageStyle.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/MediaPreviewStyle.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/FileIcon.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/FileIconData.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/NavigationBottomSpace.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/HeaderButtonRipple.java",
                  ROOT / "app/src/main/java/dev/weliquid/feature/FloatingButtonPress.java",
                  ROOT / "scripts/tests/moments-topbar/dev/weliquid/feature/MomentsTopBarChecks.java"]
        classes = temp / "classes"
        classes.mkdir()
        suffix = ".exe" if (args.jdk / "bin/javac.exe").exists() else ""
        result = subprocess.run([str(args.jdk / f"bin/javac{suffix}"), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], cwd=ROOT)
        if result.returncode:
            return result.returncode
        command = [str(args.jdk / f"bin/java{suffix}"), "-ea", "-cp", str(classes), "dev.weliquid.feature.MomentsTopBarChecks"]
        subprocess.run([*command, "reader"], cwd=ROOT, check=True)
        return subprocess.run(command, cwd=ROOT).returncode


if __name__ == "__main__":
    raise SystemExit(main())
