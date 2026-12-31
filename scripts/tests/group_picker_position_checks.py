"""Exercise the compiled group-picker pre-draw gate and first-show setup."""
from reply_layout_colors_checks import SOURCES
from notification_template_checks import ROOT, main as runtime_checks

SOURCES.update({
    "android/content/Context.java": "package android.content; public class Context {}",
    "android/content/res/Resources.java": """package android.content.res;
public class Resources { public int getIdentifier(String name,String type,String owner) { return 1; } }
""",
    "android/app/Activity.java": """package android.app;
public class Activity extends android.content.Context {
    public android.content.res.Resources getResources() { return new android.content.res.Resources(); }
}""",
    "android/app/AlertDialog.java": """package android.app;
public class AlertDialog { public boolean dismissed; public void dismiss() { dismissed=true; } }
""",
    "android/view/WindowManager.java": """package android.view;
public interface WindowManager {
    class LayoutParams { public int x,y; public float alpha; }
}""",
    "android/view/Window.java": """package android.view;
public class Window {
    public final ViewGroup decor=new ViewGroup();
    public final WindowManager.LayoutParams attributes=new WindowManager.LayoutParams();
    public boolean clamp;
    public View getDecorView() { return decor; }
    public WindowManager.LayoutParams getAttributes() { return attributes; }
    public void setAttributes(WindowManager.LayoutParams value) {
        decor.left=value.x;
        decor.top=clamp?Math.min(200,value.y):value.y;
    }
}""",
    "dev/weliquid/feature/ConversationGroupEditor$1.java": """package dev.weliquid.feature;
class ConversationGroupEditor$1 { public android.app.Activity val$activity=new android.app.Activity(); }
""",
    "dev/weliquid/xposed/NotificationTemplateChecks.java": """package dev.weliquid.xposed;
import android.view.*;
import android.app.*;
import java.lang.reflect.*;

public class NotificationTemplateChecks {
    static sun.misc.Unsafe unsafe;
    static int checks;
    static void check(boolean value,String label) { if(!value)throw new AssertionError(label); checks++; }
    static void set(Object target,String name,Object value)throws Exception {
        Field field=target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target,value);
    }
    static class Picker {
        final View anchor=new View(), panel=new View();
        final Window window=new Window();
        final AlertDialog dialog=new AlertDialog();
        final ViewTreeObserver.OnPreDrawListener gate;
        Picker()throws Exception {
            anchor.left=40; anchor.top=300; anchor.height=48;
            panel.id=1; panel.left=8; panel.top=12; window.decor.addView(panel);
            Class<?> outer=Class.forName("dev.weliquid.feature.ConversationGroupEditor$1");
            Constructor<?> constructor=outer.getDeclaredConstructor(); constructor.setAccessible(true); Object spinner=constructor.newInstance();
            Object listener=unsafe.allocateInstance(Class.forName("dev.weliquid.feature.ConversationGroupEditor$1$2"));
            set(listener,"this$0",spinner); set(listener,"val$anchor",anchor); set(listener,"val$picker",dialog); set(listener,"val$window",window);
            gate=(ViewTreeObserver.OnPreDrawListener)listener; window.decor.observer.addOnPreDrawListener(gate);
        }
    }
    public static void main(String[] args)throws Exception {
        Field field=sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true); unsafe=(sun.misc.Unsafe)field.get(null);
        Picker p=new Picker(); check(!p.gate.onPreDraw(),"unpositioned first frame blocked");
        check(p.window.attributes.alpha==0f,"window stays invisible during movement");
        int[] position=new int[2]; p.panel.getLocationOnScreen(position);
        check(position[0]==40 && position[1]==348,"panel aligns below spinner title");
        check(p.gate.onPreDraw() && p.window.attributes.alpha==1f,"only positioned frame is revealed");
        check(p.window.decor.observer.listeners.isEmpty(),"one-shot positioning listener removed");
        p=new Picker(); p.anchor.attached=false; check(!p.gate.onPreDraw() && p.dialog.dismissed,"detached editor closes hidden picker");
        p=new Picker(); p.window.clamp=true;
        check(!p.gate.onPreDraw() && !p.gate.onPreDraw(),"clamped window keeps both corrections hidden");
        check(p.gate.onPreDraw() && p.window.attributes.alpha==1f,"system-constrained menu remains usable");
        p=new Picker(); p.panel.id=0; check(p.gate.onPreDraw() && p.window.attributes.alpha==1f,"missing panel cannot leave invisible modal window");
        System.out.println("PASS group picker first-frame positioning ("+checks+" assertions)");
    }
}""",
})


if __name__ == "__main__":
    source = (ROOT / "app/src/main/java/dev/weliquid/feature/ConversationGroupEditor.java").read_text(encoding="utf-8")
    dropdown = source[source.index("@Override public boolean performClick()"):source.index("type.setAdapter(")]
    assert dropdown.index("params.alpha = 0f") < dropdown.index("SettingsTheme.showDialog(picker)")
    assert dropdown.index("glassDialog(activity") < dropdown.index("addOnPreDrawListener(")
    assert ".post(" not in dropdown
    assert 'setTitle("分组类型")' in dropdown and 'setNegativeButton("取消"' in dropdown
    runtime_checks()
