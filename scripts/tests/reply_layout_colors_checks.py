"""Exercise compiled message alignment and floating reply text colors."""
from notification_template_checks import SOURCES, main

SOURCES.update({
    "android/view/ViewParent.java": "package android.view; public interface ViewParent {}",
    "android/view/ViewTreeObserver.java": """package android.view;
public class ViewTreeObserver {
    public interface OnPreDrawListener { boolean onPreDraw(); }
    public final java.util.List<OnPreDrawListener> listeners = new java.util.ArrayList<>();
    public void addOnPreDrawListener(OnPreDrawListener listener) { listeners.add(listener); }
    public void removeOnPreDrawListener(OnPreDrawListener listener) { listeners.remove(listener); }
    public boolean isAlive() { return true; }
}""",
    "android/view/View.java": """package android.view;
public class View {
    public static final int VISIBLE=0, GONE=8;
    public int left, top, height, visibility, paddingTop, paddingBottom, id;
    public boolean attached=true;
    public ViewGroup parent;
    public final ViewTreeObserver observer = new ViewTreeObserver();
    public final java.util.List<OnAttachStateChangeListener> listeners = new java.util.ArrayList<>();
    public interface OnAttachStateChangeListener { void onViewAttachedToWindow(View view); void onViewDetachedFromWindow(View view); }
    public ViewParent getParent() { return parent; }
    public int getVisibility() { return visibility; }
    public int getHeight() { return height; }
    public int getTop() { return top; }
    public int getPaddingTop() { return paddingTop; }
    public int getPaddingBottom() { return paddingBottom; }
    public boolean isAttachedToWindow() { return attached; }
    public View findViewById(int value) {
        if (id==value) return this;
        if (this instanceof ViewGroup group) for (View child:group.children) {
            View match=child.findViewById(value);
            if (match!=null) return match;
        }
        return null;
    }
    public void getLocationOnScreen(int[] position) {
        getLocationInWindow(position);
        int x=left;
        for (View v=parent; v!=null; v=v.parent) x+=v.left;
        position[0]=x;
    }
    public void offsetTopAndBottom(int delta) { top+=delta; }
    public void getLocationInWindow(int[] position) {
        int y=top;
        for (View v=parent; v!=null; v=v.parent) y+=v.top;
        position[0]=0; position[1]=y;
    }
    public ViewTreeObserver getViewTreeObserver() { return observer; }
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener listener) { listeners.add(listener); }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener listener) { listeners.remove(listener); }
}""",
    "android/view/ViewGroup.java": """package android.view;
public class ViewGroup extends View implements ViewParent {
    public final java.util.List<View> children = new java.util.ArrayList<>();
    public void addView(View view) { children.add(view); view.parent=this; }
    public int getChildCount() { return children.size(); }
    public View getChildAt(int index) { return children.get(index); }
}""",
    "android/content/res/ColorStateList.java": """package android.content.res;
public class ColorStateList {
    public final int color;
    public ColorStateList(int value) { color=value; }
    public static ColorStateList valueOf(int color) { return new ColorStateList(color); }
    public int getDefaultColor() { return color; }
}""",
    "android/widget/TextView.java": """package android.widget;
import android.content.res.ColorStateList;
public class TextView extends android.view.View {
    public int getLineCount() { return 1; }
    public ColorStateList text=ColorStateList.valueOf(0xff121212), hint=ColorStateList.valueOf(0xff777777), link=ColorStateList.valueOf(0xff2222aa);
    public int writes;
    public ColorStateList getTextColors() { return text; }
    public ColorStateList getHintTextColors() { return hint; }
    public ColorStateList getLinkTextColors() { return link; }
    public void setTextColor(ColorStateList value) { text=value; writes++; }
    public void setHintTextColor(ColorStateList value) { hint=value; writes++; }
    public void setLinkTextColor(ColorStateList value) { link=value; writes++; }
}""",
    "dev/weliquid/xposed/NotificationTemplateChecks.java": """package dev.weliquid.xposed;
import android.view.*;
import android.widget.TextView;
import android.content.res.ColorStateList;
import java.lang.reflect.*;

public class NotificationTemplateChecks {
    static int checks;
    static Method align;
    static void check(boolean value,String label) { if(!value)throw new AssertionError(label); checks++; }
    static class Tree {
        final ViewGroup group=new ViewGroup(), content=new ViewGroup(), messages=new ViewGroup();
        final View icon=new View(), sender=new View(), text=new View();
        Tree() {
            group.height=64; icon.height=64; content.height=24; messages.height=24; text.height=24; sender.visibility=View.GONE;
            group.addView(icon); group.addView(content); content.addView(sender); content.addView(messages); messages.addView(text);
        }
        void align()throws Exception { NotificationTemplateChecks.align.invoke(null,group,messages,icon,sender); }
    }
    static void layout()throws Exception {
        Class<?> shade=Class.forName("dev.weliquid.xposed.ShadeGestures");
        align=shade.getDeclaredMethod("alignSingleMessage",ViewGroup.class,ViewGroup.class,View.class,View.class); align.setAccessible(true);
        Tree t=new Tree(); t.align();
        check(t.content.top==20,"single message centered on avatar");
        check(t.messages.top==0 && t.text.top==0,"message stays inside its clipping parent");
        check(t.content.top>=0 && t.content.top+t.content.height<=t.group.height,"content stays inside group");
        t.align(); check(t.content.top==20,"repeated layout has no cumulative shift");
        t.content.top=0; t.messages.addView(new View()); t.align(); check(t.content.top==0,"multiple messages retain native layout");
        t=new Tree(); t.messages.height=80; t.content.height=80; t.align(); check(t.content.top==0,"multiline content retains native layout");
        t=new Tree(); t.sender.visibility=View.VISIBLE; t.align(); check(t.content.top==0,"visible sender retains native layout");
        t=new Tree(); t.icon.visibility=View.GONE; t.align(); check(t.content.top==0,"hidden avatar retains native layout");
        t=new Tree(); t.text.visibility=View.GONE; t.align(); check(t.content.top==0,"hidden message ignored");
        t=new Tree(); t.group.height=40; t.align(); check(t.content.top==16,"clipped row clamps centering within bounds");
        t=new Tree(); t.group.height=20; t.align(); check(t.content.top==0,"insufficient room preserves visible native position");
        t=new Tree(); t.group.paddingTop=4; t.group.paddingBottom=8; t.align(); check(t.content.top==20,"group padding respected");
        t=new Tree(); t.content.children.remove(t.messages); t.messages.parent=null; t.align(); check(t.content.top==0,"foreign container ignored");
        t=new Tree(); t.content.height=t.messages.height=64;
        View old=new View(); old.visibility=View.GONE; t.messages.addView(old);
        t.align(); t.align(); check(t.text.top==20 && t.content.top==0,"first expansion centers visible message inside tall wrappers");
        t=new Tree(); t.content.height=64; t.align(); check(t.messages.top==20 && t.text.top==0,"tall content moves inner container");
        Tree first=new Tree(); first.icon.height=0;
        ReplyTextColors observer=new ReplyTextColors(first.group,()->false);
        observer.align=v->{try { first.align(); } catch(Exception e) {throw new AssertionError(e);} };
        first.icon.height=64; observer.onPreDraw(); check(first.content.top==20,"first draw uses final avatar height");
        first.content.top=0; observer.layoutPending=true; observer.onPreDraw();
        check(first.content.top==20,"reopening recenters after native layout"); observer.stop();
    }
    static void colors() {
        ViewGroup row=new ViewGroup(), nested=new ViewGroup(); TextView title=new TextView(), body=new TextView(), input=new TextView();
        row.addView(title); row.addView(nested); nested.addView(body); nested.addView(input);
        ColorStateList nativeText=body.text, nativeHint=input.hint, nativeLink=body.link;
        boolean[] floating={true}; ReplyTextColors colors=new ReplyTextColors(row,()->floating[0]);
        ReplyTextColors.foreground=0xffffffff; colors.onPreDraw();
        check(title.text.color==0xffffffff && body.text.color==0xffffffff && input.text.color==0xffffffff,"all floating text follows light status bar");
        check(input.hint.color==0xffffffff && body.link.color==0xffffffff,"input hint and links follow status bar");
        int writes=title.writes+body.writes+input.writes; colors.onPreDraw();
        check(writes==title.writes+body.writes+input.writes,"stable tint avoids redundant setter calls");
        ReplyTextColors.foreground=0xff101010; colors.onPreDraw(); check(body.text.color==0xff101010 && input.hint.color==0xff101010,"existing banner follows dark status bar");
        floating[0]=false; colors.onPreDraw(); check(body.text==nativeText && input.hint==nativeHint && body.link==nativeLink,"opening shade restores exact original color states");
        floating[0]=true; colors.onPreDraw(); ColorStateList changed=ColorStateList.valueOf(0xffabcdef); body.text=changed; colors.onPreDraw();
        check(body.text.color==0xff101010,"native rebind is retinted before draw");
        floating[0]=false; colors.onPreDraw(); check(body.text==changed,"restoration preserves latest native rebind");
        floating[0]=true; colors.onPreDraw(); body.text=changed; colors.stop(); check(body.text==changed,"cleanup preserves external color ownership");
        check(row.listeners.isEmpty() && row.observer.listeners.isEmpty(),"cleanup removes listeners");
        colors=new ReplyTextColors(row,()->true); ReplyTextColors.foreground=null; colors.onPreDraw(); check(body.text==changed,"unknown status color leaves native colors");
        ReplyTextColors.foreground=0xffffffff; colors.onPreDraw(); colors.onViewDetachedFromWindow(row); check(body.text==changed && row.listeners.isEmpty(),"detach restores text and releases listener");
        row.attached=false; colors=new ReplyTextColors(row,()->true); check(row.observer.listeners.isEmpty(),"unattached row waits for its window observer");
        row.attached=true; colors.onViewAttachedToWindow(row); check(row.observer.listeners.size()==1,"attach installs exactly one pre-draw listener");
        colors.onViewAttachedToWindow(row); check(row.observer.listeners.size()==1,"repeated attach cannot duplicate observer"); colors.stop();
    }
    public static void main(String[] args)throws Exception {
        layout(); colors(); System.out.println("PASS reply alignment and status-bar text colors ("+checks+" assertions)");
    }
}""",
})

if __name__ == "__main__":
    main()
