"""Exercise the chat avatar hook against a chat recycler with off-screen data and reused rows."""
import argparse
import importlib.util
import runpy
from pathlib import Path
import tempfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("menu_doubles", Path(__file__).with_name("message_menu_card_checks.py"))
menu = importlib.util.module_from_spec(spec)
spec.loader.exec_module(menu)
SOURCES = dict(menu.SOURCES)
SOURCES["dev/weliquid/feature/ChatTailSpacer.java"] = '''package dev.weliquid.feature;
final class ChatTailSpacer {
    static int height, directionReads;
    static int obstruction(android.view.View list) { return height; }
    static boolean reverse(android.view.View list) throws ReflectiveOperationException {
        directionReads++;
        return ((com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView) list).reverse;
    }
}'''
SOURCES["android/graphics/Rect.java"] = SOURCES["android/graphics/Rect.java"].replace(
    "public Rect() {}", """public Rect() {}
    public boolean contains(int x,int y){return x>=left && x<right && y>=top && y<bottom;}""")
SOURCES["dev/weliquid/feature/RecallBadge.java"] = "package dev.weliquid.feature; final class RecallBadge { static boolean enabled; static void clear(android.view.View row) {} static void bind(android.view.View row,String session,long id) {} }"
SOURCES["android/view/ViewTreeObserver.java"] = SOURCES["android/view/ViewTreeObserver.java"].replace(
    "public interface OnPreDrawListener", """public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    private final java.util.List<OnGlobalLayoutListener> globals = new java.util.ArrayList<>();
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener listener) { globals.add(listener); }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener listener) { globals.remove(listener); }
    public void globalLayout() { for (OnGlobalLayoutListener listener : globals) listener.onGlobalLayout(); }
    public interface OnPreDrawListener""")
SOURCES["dev/weliquid/WexStore.java"] = SOURCES["dev/weliquid/WexStore.java"].replace("public class WexStore {", "public class WexStore {public final Map<String,String> strings=new HashMap<>();public String getString(String key,String fallback){return strings.getOrDefault(key,fallback);}public void putString(String key,String value){strings.put(key,value);}")
SOURCES["android/graphics/Outline.java"] = SOURCES["android/graphics/Outline.java"].replace("public class Outline {", """public class Outline {
    public android.graphics.Path path;
    public void setPath(android.graphics.Path p){path=p;}
    public boolean isEmpty(){return empty;}
    public boolean canClip(){return true;}
    public void offset(int x,int y){left+=x;right+=x;top+=y;bottom+=y;}""")
SOURCES["android/graphics/Path.java"] = SOURCES["android/graphics/Path.java"].replace("public class Path {", "public class Path {public float[] radii;public void addRoundRect(RectF r,float[] values,Direction d){radii=values.clone();}")
SOURCES["android/graphics/Canvas.java"] = SOURCES["android/graphics/Canvas.java"].replace("public class Canvas {", "public class Canvas {public int drawnPaths,drawnCircles;public void drawPath(Path path,Paint paint){drawnPaths++;}")
SOURCES["android/graphics/drawable/GradientDrawable.java"] = SOURCES["android/graphics/drawable/GradientDrawable.java"].replace("public class GradientDrawable extends Drawable {", "public class GradientDrawable extends Drawable {public void setCornerRadii(float[] radii){}")
press_spec = importlib.util.spec_from_file_location("press_doubles", Path(__file__).with_name("chat-footer-checks.py"))
press = importlib.util.module_from_spec(press_spec)
press_spec.loader.exec_module(press)
for name in ("android/animation/TimeInterpolator.java", "android/animation/ValueAnimator.java", "android/view/animation/LinearInterpolator.java"):
    SOURCES[name] = press.SOURCES[name]
SOURCES["android/R.java"] = '''package android;public class R {public static class attr {public static final int state_pressed=16842919;}}'''
SOURCES["android/view/MotionEvent.java"] = '''package android.view;public class MotionEvent {}'''
SOURCES["android/graphics/Color.java"] = SOURCES["android/graphics/Color.java"].replace("public class Color {", "public class Color {public static int alpha(int color){return color>>>24;}")
SOURCES["android/graphics/RectF.java"] = SOURCES["android/graphics/RectF.java"].replace("public float height()", "public float width(){return right-left;}public float centerX(){return (left+right)/2;}public float centerY(){return (top+bottom)/2;}public boolean isEmpty(){return right<=left||bottom<=top;}public float height()")
SOURCES["android/graphics/Canvas.java"] = SOURCES["android/graphics/Canvas.java"].replace("public int save()", "public void drawCircle(float x,float y,float radius,Paint paint){drawnCircles++;}public int save()")
SOURCES["android/graphics/drawable/Drawable.java"] = SOURCES["android/graphics/drawable/Drawable.java"].replace("public class Drawable {", "public class Drawable {public boolean isStateful(){return false;}public boolean setState(int[] state){return onStateChange(state);}protected boolean onStateChange(int[] state){return false;}public void setHotspot(float x,float y){}")
SOURCES["android/view/View.java"] = SOURCES["android/view/View.java"].replace("public float getAlpha()", "public float getPivotX(){return pivotX;}public float getPivotY(){return pivotY;}public float getAlpha()")
SOURCES["android/view/View.java"] = SOURCES["android/view/View.java"].replace("public void setLayoutParams(ViewGroup.LayoutParams p) { params = p; }", "public int layoutWrites;public void setLayoutParams(ViewGroup.LayoutParams p) { params = p;layoutWrites++; }")
SOURCES["android/graphics/drawable/RippleDrawable.java"] = SOURCES["android/graphics/drawable/RippleDrawable.java"].replace("public final Drawable mask;", "public final Drawable mask,content;").replace("this.color = c;", "this.content=content;this.color = c;")
SOURCES["dev/weliquid/feature/GlassMaterialSettings.java"] = SOURCES["dev/weliquid/feature/GlassMaterialSettings.java"].replace("static LiquidGlassSettings value", "static long revision(){return 0;}static LiquidGlassSettings value")
SOURCES["dev/weliquid/feature/LiquidGlassLayer.java"] = SOURCES["dev/weliquid/feature/LiquidGlassLayer.java"].replace("static final int", "static int tintAlpha(int opacity,boolean liquid,float blur){return 102;}static final int")
SOURCES["dev/weliquid/feature/BubbleSettings.java"] = '''package dev.weliquid.feature;class BubbleSettings {static int readInt(String key,int def,int min,int max){try{return Math.max(min,Math.min(max,Integer.parseInt(dev.weliquid.WexStore.INSTANCE.getString(key,String.valueOf(def)))));}catch(Exception e){return def;}}}'''
SOURCES["dev/weliquid/feature/BubbleLiveGlass.java"] = '''package dev.weliquid.feature;
class BubbleLiveGlass extends android.graphics.drawable.Drawable {
    boolean disposed;final boolean outgoing;String component;
    BubbleLiveGlass(android.view.View view,boolean liquid,float corner,float blur,int tint,boolean dark,float density,boolean outgoing){this.outgoing=outgoing;}
    BubbleLiveGlass material(String component){this.component=component;return this;}
    void update(){}void dispose(){disposed=true;}
}'''
SOURCES["android/view/View.java"] = SOURCES["android/view/View.java"].replace(
    "    public int getWidth()", """    private float translationY;
    private android.view.animation.Animation animation;
    public boolean isLayoutRequested(){return false;}
    public boolean canScrollVertically(int direction){return false;}
    public void scrollBy(int x,int y){}
    public android.view.animation.Animation getAnimation(){return animation;}
    public void startAnimation(android.view.animation.Animation a){animation=a;}
    public void clearAnimation(){animation=null;}
    public float getTranslationY() { return translationY; }
    public void setTranslationY(float value) { translationY=value; }
    public int getTop() { return t; }
    public int getBottom() { return b; }
    public int getScrollY() { return 0; }
    public void postInvalidateOnAnimation() { invalidate(); }
    public void invalidateOutline() {}
    public boolean isShown() { return getVisibility()==VISIBLE; }
    public boolean getGlobalVisibleRect(android.graphics.Rect out) {
        out.left=l;out.top=t;out.right=r;out.bottom=b;return isShown()&&!out.isEmpty();
    }
    public int getWidth()""")
SOURCES["dev/weliquid/xposed/XposedBridge.java"] = SOURCES["dev/weliquid/xposed/XposedBridge.java"].replace(
    "    public static void hookAllMethods", "    public static void hookMethod(Member method, XC_MethodHook callback) {\n"
    "        hooks.computeIfAbsent(method, key -> new ArrayList<>()).add(callback);\n"
    "    }\n    public static void hookAllMethods")
SOURCES["dev/weliquid/xposed/XC_MethodHook.java"] = SOURCES["dev/weliquid/xposed/XC_MethodHook.java"].replace("public static class MethodHookParam {", "public static class MethodHookParam {private Object result;public Object getResult(){return result;}public void setResult(Object value){result=value;}")
SOURCES.update({
    "android/view/animation/Animation.java": """package android.view.animation;
public class Animation {
    public void setDuration(long ms) {}
    public void setInterpolator(LinearInterpolator curve) {}
    protected void applyTransformation(float t,Transformation transform) {}
}""",
    "android/view/animation/Transformation.java": """package android.view.animation;
public class Transformation {
    public float alpha,scale,y;
    public Transformation getMatrix(){return this;}
    public void setScale(float x,float y,float px,float py){scale=x;}
    public void postTranslate(float dx,float dy){y=dy;}
    public void setAlpha(float value){alpha=value;}
}""",
    "com/tencent/mm/ui/base/AnimImageView.java": '''package com.tencent.mm.ui.base;
public class AnimImageView extends android.widget.TextView {public Object waveform=new Object();public boolean playing;public AnimImageView(android.content.Context context){super(context);}}''',
    "com/tencent/mm/ui/chatting/n5.java": '''package com.tencent.mm.ui.chatting;
public class n5 {
 public int tints;
 public boolean onTouch(android.view.View view,android.view.MotionEvent event) throws Throwable {
  java.lang.reflect.Method method=getClass().getDeclaredMethod("onTouch",android.view.View.class,android.view.MotionEvent.class);
  dev.weliquid.xposed.XC_MethodHook.MethodHookParam p=new dev.weliquid.xposed.XC_MethodHook.MethodHookParam();p.thisObject=this;p.args=new Object[]{view,event};p.method=method;
  java.util.List<dev.weliquid.xposed.XC_MethodHook> hooks=dev.weliquid.xposed.XposedBridge.hooks.get(method);
  if(hooks!=null)for(dev.weliquid.xposed.XC_MethodHook hook:hooks){java.lang.reflect.Method before=hook.getClass().getDeclaredMethod("beforeHookedMethod",p.getClass());before.setAccessible(true);before.invoke(hook,p);}
  if(p.getResult()==null)tints++;
  return false;
 }
}''',
    "android/util/SparseArray.java": """package android.util;
public class SparseArray<T> {
    private final java.util.TreeMap<Integer,T> entries=new java.util.TreeMap<>();
    public int size(){return entries.size();}
    public T get(int index){return entries.get(index);}
    public void put(int index,T value){entries.put(index,value);}
    public void clear(){entries.clear();}
    public int indexOfKey(int key){return new java.util.ArrayList<>(entries.keySet()).indexOf(key);}
    public int keyAt(int index){return new java.util.ArrayList<>(entries.keySet()).get(index);}
    public T valueAt(int index){return get(keyAt(index));}
}""",
    "androidx/recyclerview/widget/f2.java": """package androidx.recyclerview.widget;
public class f2 {}""",
    "androidx/recyclerview/widget/k3.java": """package androidx.recyclerview.widget;
public class k3 {
    public static int positionReads;
    public final android.view.View itemView;
    public int position;
    public k3(android.view.View view,int position){itemView=view;this.position=position;}
    public int getAdapterPosition(){positionReads++;return position;}
}""",
    "androidx/recyclerview/widget/RecyclerView.java": """package androidx.recyclerview.widget;
public class RecyclerView extends android.view.ViewGroup {
    protected f2 adapter;
    public RecyclerView(android.content.Context context){super(context);}
    public static k3 x0(android.view.View row){return (k3) row.getTag();}
    public f2 getAdapter(){return adapter;}
    public void onMeasure(int width,int height) throws Throwable {
        dev.weliquid.xposed.XposedBridge.dispatchBefore(RecyclerView.class.getDeclaredMethod("onMeasure",int.class,int.class),this,new Object[]{width,height});
    }
}""",
    "com/tencent/mm/pluginsdk/ui/tools/ChattingRecyclerView.java": """package com.tencent.mm.pluginsdk.ui.tools;
import androidx.recyclerview.widget.*;
import dev.weliquid.xposed.XposedBridge;
public class ChattingRecyclerView extends RecyclerView {
    public boolean reverse;
    public int scrolled;
    public boolean canScrollVertically(int direction){return direction==1;}
    public void scrollBy(int x,int y){scrolled+=y;}
    public ChattingRecyclerView(android.content.Context context){super(context);}
    public void setAdapter(f2 next) throws Throwable {
        adapter=next;
        XposedBridge.dispatchAfter(getClass().getMethod("setAdapter",f2.class),this,new Object[]{next});
    }
}""",
    "com/tencent/mm/pluginsdk/ui/tools/r3.java": """package com.tencent.mm.pluginsdk.ui.tools;
import androidx.recyclerview.widget.*;
import dev.weliquid.xposed.XposedBridge;
public class r3 extends f2 {
    public void y(k3 holder,int position,java.util.List<?> payload) throws Throwable {
        XposedBridge.dispatchBefore(r3.class.getMethod("y",k3.class,int.class,java.util.List.class),
                this,new Object[]{holder,position,payload});
        holder.position=position;
        XposedBridge.dispatchAfter(r3.class.getMethod("y",k3.class,int.class,java.util.List.class),
                this,new Object[]{holder,position,payload});
    }
    public void onViewDetachedFromWindow(k3 holder) throws Throwable {
        XposedBridge.dispatchBefore(r3.class.getMethod("onViewDetachedFromWindow",k3.class),this,new Object[]{holder});
    }
    public void onViewRecycled(k3 holder) throws Throwable {
        XposedBridge.dispatchBefore(r3.class.getMethod("onViewRecycled",k3.class),this,new Object[]{holder});
    }
}""",
    "com/tencent/mm/pluginsdk/ui/tools/r0.java": """package com.tencent.mm.pluginsdk.ui.tools;
public class r0 extends r3 {
    public final java.util.List<Object> items=new java.util.ArrayList<>();
    public int itemReads;
    public Object getItem(int index){itemReads++;return items.get(index);}
    public int getItemCount(){return items.size();}
}""",
    "com/tencent/mm/storage/e9.java": """package com.tencent.mm.storage;
class MessageFields {
    private final String field_talker,field_fromUsername,field_content;
    private final int field_isSend,field_type;
    private final long field_msgId,field_createTime;
    MessageFields(String room,int sent,int type,long time,String from,String text){
        field_talker=room;field_fromUsername=from;field_content=text;field_isSend=sent;
        field_type=type;field_msgId=time;field_createTime=time;
    }
}
public class e9 extends MessageFields {
    public e9(String room,int sent,int type,long time,String from,String text){super(room,sent,type,time,from,text);}
}""",
})

runpy.run_path(str(Path(__file__).with_name("file_icon_doubles.py")))["add_file_icons"](SOURCES)
SOURCES["android/widget/ImageView.java"] = SOURCES["android/widget/ImageView.java"].rstrip()[:-1] + """
    private android.graphics.drawable.Drawable drawable;
    public void setImageDrawable(android.graphics.drawable.Drawable value){drawable=value;}
    public android.graphics.drawable.Drawable getDrawable(){return drawable;}
}"""
SOURCES["com/tencent/mm/ui/chatting/viewitems/mvvmview/FileCard.java"] = """package com.tencent.mm.ui.chatting.viewitems.mvvmview;
public class FileCard extends android.view.ViewGroup {
    public String i;
    public Object o;
    public int q, reads;
    public final android.widget.ImageView icon;
    public FileCard(android.content.Context c){super(c);icon=new android.widget.ImageView(c);}
    public FileCard getViewModel(){reads++;return this;}
    public FileCard getHolder(){return this;}
    public android.widget.ImageView g(){return icon;}
}"""
for name in ("ChattingUrlMvvmView", "ChattingNewFileMvvmView", "ChattingFileMvvmView", "ChattingImgMvvmView", "ChattingEmojiMvvmView"):
    parent = "FileCard" if name.endswith("FileMvvmView") else "android.view.ViewGroup"
    SOURCES[f"com/tencent/mm/ui/chatting/viewitems/mvvmview/{name}.java"] = f'''package com.tencent.mm.ui.chatting.viewitems.mvvmview;
public class {name} extends {parent} {{public {name}(android.content.Context context){{super(context);}}}}'''

for name in ("RTChattingEmojiView", "RTChattingEmojiViewFrom", "RTChattingEmojiViewTo"):
    SOURCES[f"com/tencent/mm/pluginsdk/ui/emoji/{name}.java"] = f'''package com.tencent.mm.pluginsdk.ui.emoji;
public class {name} extends android.view.ViewGroup {{public {name}(android.content.Context context){{super(context);}}}}'''
SOURCES["com/tencent/mm/pluginsdk/ui/emoji/ChattingEmojiView.java"] = '''package com.tencent.mm.pluginsdk.ui.emoji;
public class ChattingEmojiView extends android.widget.ImageView {public int frames;private android.graphics.drawable.Drawable drawable;public ChattingEmojiView(android.content.Context context){super(context);}public void advance(){frames++;}public void setImageDrawable(android.graphics.drawable.Drawable value){drawable=value;}public android.graphics.drawable.Drawable getDrawable(){return drawable;}}'''


SOURCES["android/view/View.java"] = SOURCES["android/view/View.java"].replace(
    "public class View {", """public class View {
    private float transitionAlpha=1f;
    protected void onDraw(android.graphics.Canvas canvas){}
    private final ViewOverlay overlay=new ViewOverlay();
    public void getLocationInWindow(int[] at){getLocationOnScreen(at);}
    public boolean getLocalVisibleRect(android.graphics.Rect rect){
        rect.left=rect.top=0;rect.right=getWidth();rect.bottom=getHeight();
        return isShown()&&!rect.isEmpty();
    }
    public boolean isHardwareAccelerated(){return true;}
    public ViewOverlay getOverlay(){return overlay;}
    public float getTransitionAlpha(){return transitionAlpha;}
    public void setTransitionAlpha(float a){transitionAlpha=a;}
""")
SOURCES["com/tencent/mm/ui/widget/MMNeat7extView.java"] = """package com.tencent.mm.ui.widget;
public class MMNeat7extView extends android.view.View {
    public MMNeat7extView(android.content.Context context){super(context);}
    @Override protected void onDraw(android.graphics.Canvas canvas){canvas.drawColor(1);}
}
"""
SOURCES["android/os/Handler.java"] = SOURCES["android/os/Handler.java"].replace(
    "public class Handler {", """public class Handler {
    static final java.util.List<Runnable> delayed = new java.util.ArrayList<>();
    public boolean postDelayed(Runnable task,long delay){delayed.add(task);return true;}
    public void removeCallbacks(Runnable task){delayed.remove(task);}
    public static void expire(){for(Runnable task:new java.util.ArrayList<>(delayed))task.run();}
""")
SOURCES["com/tencent/mm/ui/chatting/component/dk.java"] = """package com.tencent.mm.ui.chatting.component;
import com.tencent.mm.storage.e9;
import dev.weliquid.xposed.XposedBridge;
public class dk {
    public void l0(e9 original,String text,boolean a,boolean b) throws Throwable {
        XposedBridge.dispatchBefore(dk.class.getDeclaredMethod("l0",e9.class,String.class,boolean.class,boolean.class),
                this,new Object[]{original,text,a,b});
    }
}
"""
SOURCES["com/tencent/mm/modelsimple/d1.java"] = """package com.tencent.mm.modelsimple;
import com.tencent.mm.storage.e9;
import dev.weliquid.xposed.XposedBridge;
public class d1 {
    public static void J(String wording,String link,e9 replacement,String draft) throws Throwable {
        XposedBridge.dispatchAfter(d1.class.getDeclaredMethod("J",String.class,String.class,e9.class,String.class),
                null,new Object[]{wording,link,replacement,draft});
    }
}
"""
SOURCES["android/view/ViewOverlay.java"] = """package android.view;
import android.graphics.drawable.Drawable;
public class ViewOverlay extends java.util.ArrayList<Drawable> {}
"""
SOURCES["android/animation/Animator.java"] = "package android.animation; public class Animator {}"
SOURCES["android/animation/AnimatorListenerAdapter.java"] = """package android.animation;
public class AnimatorListenerAdapter {public void onAnimationEnd(Animator a){}}
"""
SOURCES["android/animation/ValueAnimator.java"] = SOURCES["android/animation/ValueAnimator.java"].replace(
    "class ValueAnimator {", """class ValueAnimator extends Animator {
    private AnimatorListenerAdapter end;
    public void addListener(AnimatorListenerAdapter l){end=l;}
""").replace("cancel(){running=false;}", "cancel(){if(running && end!=null)end.onAnimationEnd(this);running=false;}").replace(
    "if(value>=1)running=false;", "if(value>=1)cancel();")
SOURCES["android/graphics/RenderNode.java"] = SOURCES["android/graphics/RenderNode.java"].replace(
    "public class RenderNode {", """public class RenderNode {
    public boolean cached;
    public Outline outline;
    public boolean clipped;
    public boolean setOutline(Outline value){outline=value;return true;}
    public boolean setClipToOutline(boolean value){clipped=value;return true;}
    public float alpha=1f;
    public void setUseCompositingLayer(boolean enable,Paint paint){cached=enable;}
    public void setAlpha(float a){alpha=a;}""")
SOURCES["android/graphics/Bitmap.java"] = SOURCES["android/graphics/Bitmap.java"].replace(
    "public class Bitmap {", """public class Bitmap {
    public int[] pixels;
    public static Bitmap createBitmap(int[] pixels,int w,int h,Config config){
        Bitmap map=new Bitmap(w,h);map.pixels=pixels;return map;
    }""")
SOURCES["android/graphics/BitmapShader.java"] = """package android.graphics;
public class BitmapShader extends Shader {
    public static final int FILTER_MODE_NEAREST=1;
    public final Bitmap map;
    public BitmapShader(Bitmap map,TileMode x,TileMode y){this.map=map;}
    public void setFilterMode(int mode){}
}
"""
SOURCES["android/graphics/RuntimeShader.java"] = SOURCES["android/graphics/RuntimeShader.java"].replace(
    "public class RuntimeShader {", """public class RuntimeShader {
    public static RuntimeShader dust;
    public static boolean rejectBuffer;
    public Bitmap timing;
    public void setInputBuffer(String key,BitmapShader lookup){
        if(rejectBuffer)throw new IllegalArgumentException();
        if(key.equals("timing")){timing=lookup.map;dust=this;}
    }""")
SOURCES["android/graphics/RectF.java"] = SOURCES["android/graphics/RectF.java"].replace(
    "public class RectF {", "public class RectF {public void offset(float x,float y){set(left+x,top+y,right+x,bottom+y);}")
SOURCES["dev/weliquid/feature/BubbleSettings.java"] = SOURCES["dev/weliquid/feature/BubbleSettings.java"].replace(
    "class BubbleSettings {", "class BubbleSettings {static int cornerDp(){return 16;}")
SOURCES["dev/weliquid/feature/FloatingChatFooterFeature.java"] = """package dev.weliquid.feature;
class FloatingChatFooterFeature {
    static boolean visible;
    static float sendOrigin(android.view.View root, android.graphics.RectF out,int[] at){
        if(!visible)return -1;
        out.set(70,640,310,688);
        return 24;
    }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, required=True)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="weliquid-chat-avatars-") as directory:
        root = Path(directory)
        for name, content in SOURCES.items():
            path = root / "src" / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        classes = root / "classes"
        classes.mkdir()
        sources = list((root / "src").rglob("*.java"))
        sources += [ROOT / "app/src/main/java/dev/weliquid/feature/ChatAvatarGrouping.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/ChatSendMotion.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/ChatSendMorph.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/ChatRecallParticles.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/ChatMessageGrouping.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/HeaderButtonRipple.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/ChatMessageCards.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/FileIcon.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/FileIconData.java",
                    ROOT / "app/src/main/java/dev/weliquid/feature/ChatMessageDirection.java",
                    ROOT / "scripts/tests/chat-avatar-grouping/ChatAvatarGroupingChecks.java",
                    ROOT / "scripts/tests/chat-avatar-grouping/ChatMessageCardsChecks.java"]
        menu.base.run([str(args.jdk / "bin/javac.exe"), "-J-Duser.language=en", "-encoding", "UTF-8",
                       "-d", str(classes), *map(str, sources)])
        menu.base.run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.feature.ChatAvatarGroupingChecks"])
        menu.base.run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.feature.ChatMessageCardsChecks"])


if __name__ == "__main__":
    main()
