"""Exercise compiled one-line and compact reply hooks with Android doubles."""
import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SOURCES = {
    "android/graphics/Rect.java": """package android.graphics;
public class Rect {
    public int left, top, right, bottom;
    public Rect(int l,int t,int r,int b) { left=l; top=t; right=r; bottom=b; }
    public int width() { return right-left; }
    public int height() { return bottom-top; }
    public void setEmpty() { left=top=right=bottom=0; }
}""",
    "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
import android.graphics.Rect;
public class Drawable {
    public Rect bounds;
    public Rect getBounds() { return bounds; }
    protected void invalidateSelf() {}
    public void setBounds(int l,int t,int r,int b) { bounds=new Rect(l,t,r,b); onBoundsChange(bounds); }
    protected void onBoundsChange(Rect bounds) {}
}""",
    "android/graphics/Paint.java": """package android.graphics;
public class Paint {
    public int color;
    public Paint(int flags) {}
    public void setColor(int value) { color = value; }
    public int getAlpha() { return color >>> 24; }
}""",
    "android/graphics/Outline.java": """package android.graphics;
public class Outline {
    public Rect bounds;
    public float corner;
    public void setRoundRect(int l,int t,int r,int b,float radius) {
        bounds = new Rect(l,t,r,b);
        corner = radius;
    }
    public void setAlpha(float alpha) {}
}""",
    "android/graphics/Canvas.java": """package android.graphics;
public class Canvas {
    public Rect bounds;
    public float corner;
    public int color;
    public void drawRoundRect(float l,float t,float r,float b,float rx,float ry,Paint paint) {
        if (rx != ry) throw new AssertionError("unequal capsule radii");
        bounds = new Rect((int)l,(int)t,(int)r,(int)b);
        corner = rx;
        color = paint.color;
    }
}""",
    "android/os/Bundle.java": """package android.os;
public class Bundle {
    public String token;
    public String getString(String key) { return token; }
}""",
    "android/app/RemoteInput.java": """package android.app;
public class RemoteInput {
    private final String key;
    public RemoteInput(String value) { key = value; }
    public String getResultKey() { return key; }
}""",
    "android/widget/RemoteViews.java": "package android.widget; public class RemoteViews {}",
    "android/app/Notification.java": """package android.app;
public class Notification {
    public android.os.Bundle extras = new android.os.Bundle();
    public Action[] actions;
    public static class Action {
        final RemoteInput[] inputs;
        public Action(RemoteInput... value) { inputs = value; }
        public RemoteInput[] getRemoteInputs() { return inputs; }
    }
    public static class Builder {
        public final android.widget.RemoteViews full = new android.widget.RemoteViews();
        public static Builder recoverBuilder(android.content.Context context, Notification n) { return new Builder(); }
        public android.widget.RemoteViews createCompactHeadsUpContentView() { return null; }
        public android.widget.RemoteViews createHeadsUpContentView() { return full; }
    }
}""",
    "dev/weliquid/xposed/XposedBridge.java": """package dev.weliquid.xposed;
public class XposedBridge {
    public static final java.util.Map<java.lang.reflect.Member, XC_MethodHook> hooks = new java.util.HashMap<>();
    public static XC_MethodHook.Unhook hookMethod(java.lang.reflect.Member method, XC_MethodHook hook) {
        hooks.put(method, hook);
        return null;
    }
    public static java.util.Set<XC_MethodHook.Unhook> hookAllConstructors(Class<?> type, XC_MethodHook hook) {
        for (var constructor : type.getDeclaredConstructors()) hooks.put(constructor, hook);
        return java.util.Set.of();
    }
}""",
    "com/android/systemui/statusbar/phone/DarkIconDispatcherImpl.java": """package com.android.systemui.statusbar.phone;
public class DarkIconDispatcherImpl {
    public int mIconTint=0xffffffff;
    public String mDumpableName="DarkIconDispatcherImpl";
    public void applyIconTint() { }
}""",
    "com/android/systemui/statusbar/notification/row/NotificationRowContentBinderInjectorImpl.java": """package com.android.systemui.statusbar.notification.row;
public class NotificationRowContentBinderInjectorImpl {
    public boolean useOneLine(android.content.Context a, android.content.Context b, android.app.Notification n) { return true; }
}""",
    "dev/weliquid/xposed/NotificationTemplateChecks.java": """package dev.weliquid.xposed;
import android.app.*;
import java.lang.reflect.*;

public class NotificationTemplateChecks {
    static int checks;
    static void check(boolean result, String label) {
        if (!result) throw new AssertionError(label);
        checks++;
    }
    static Notification notification(String token, String input) {
        Notification n = new Notification();
        n.extras.token = token;
        if (input != null) n.actions = new Notification.Action[]{new Notification.Action(new RemoteInput(input))};
        return n;
    }
    public static void main(String[] args) throws Throwable {
        var fill = new android.graphics.Canvas();
        var pill = ReplyMotion.Capsule.button(2f,0x14000000,56,36);
        pill.setBounds(0,0,144,104);
        check(pill.dx==12 && pill.dy==24,"normal button centers its label");
        pill.draw(fill);
        check(fill.color==0x14000000 && fill.bounds.left==12 && fill.bounds.top==24,"reply draws only its inset surface");
        check(fill.corner == fill.bounds.height()/2f,"reply capsule has semicircular ends");
        pill.setBounds(0,0,116,64);
        pill.draw(fill);
        check(fill.bounds.width()==116 && fill.bounds.height()==56,
                "compact action uses available width at 28 dp height");
        check(pill.dx==0 && pill.dy==4,"animation uses actual compact insets");
        pill.setBounds(0,0,84,48);
        pill.draw(fill);
        check(pill.dx==0 && pill.dy==0,"tiny template uses all available space");
        check(fill.corner == 24f,"short call banner updates radius");
        pill.setBounds(0,0,144,104);
        check(pill.dx==12 && pill.dy==24,"returning from call restores normal geometry");
        pill.setBounds(0,0,560,110);
        pill.draw(fill);
        check(fill.bounds.width()==120,"wide action does not stretch capsule");
        var sample = ReplyMotion.Capsule.button(2f,0x14ffffff,112,36);
        sample.setBounds(3,5,199,94);
        sample.draw(fill);
        var outline = new android.graphics.Outline();
        sample.getOutline(outline);
        check(fill.bounds.width()==168 && fill.bounds.height()==57 && fill.corner==28.5f,
                "four-character simulated reply paints semicircular ends on odd heights");
        check(outline.corner==fill.corner && outline.bounds.left==fill.bounds.left && outline.bounds.top==fill.bounds.top,
                "action outline matches the painted capsule");
        var editor = new ReplyMotion.Capsule(2f,0,7,0x14ffffff);
        editor.setBounds(0,0,560,110);
        editor.draw(fill);
        check(fill.bounds.width()==560 && fill.bounds.height()==82 && fill.corner==41f,"expanded editor preserves vertical insets");
        var large = ReplyMotion.Capsule.button(2f,0,88,54);
        large.setBounds(0,0,560,110);
        large.draw(fill);
        check(fill.bounds.width()==144 && fill.bounds.height()==72,"scaled font fits capsule");
        check(fill.corner==36f,"larger font keeps full rounding");
        check(ReplyMotion.Capsule.radius(170f,61f)==30.5f,"animation preserves half-pixel radii");
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe)field.get(null);
        Class<?> shade = Class.forName("dev.weliquid.xposed.ShadeGestures");
        Object instance = unsafe.allocateInstance(shade);
        Method install = shade.getDeclaredMethod("installFullReplyTemplates", ClassLoader.class);
        install.setAccessible(true);
        install.invoke(instance, NotificationTemplateChecks.class.getClassLoader());
        check(XposedBridge.hooks.size() == 3, "both compact paths and builder recovery hooked");
        var recover = Notification.Builder.class.getDeclaredMethod("recoverBuilder", android.content.Context.class, Notification.class);
        Notification[] inputs = {
            notification("module-token", "dev.weliquid.REPLY.text"),
            notification(null, "dev.weliquid.REPLY.text"),
            notification("module-token", "another.input"),
            notification("module-token", null),
            notification(null, null)
        };
        for (var entry : XposedBridge.hooks.entrySet()) {
            if (entry.getKey().equals(recover)) continue;
            for (int i = 0; i < inputs.length; ++i) {
                XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
                p.method = entry.getKey();
                Notification.Builder builder = Notification.Builder.recoverBuilder(null, inputs[i]);
                var restored = new XC_MethodHook.MethodHookParam();
                restored.args = new Object[]{null,inputs[i]};
                restored.setResult(builder);
                XposedBridge.hooks.get(recover).afterHookedMethod(restored);
                p.thisObject = builder;
                p.args = new Object[]{null, null, inputs[i]};
                entry.getValue().beforeHookedMethod(p);
                if (i > 0) check(p.getResult() == null, "unrelated notification remains native " + i);
                else if (entry.getKey().getName().equals("useOneLine"))
                    check(Boolean.FALSE.equals(p.getResult()), "reply bypasses one-line mode");
                else check(p.getResult() == builder.full, "reply gets complete heads-up template");
            }
        }
        XposedBridge.hooks.clear();
        Field rows=shade.getDeclaredField("replyRows"); rows.setAccessible(true); rows.set(instance,new java.util.HashSet<>());
        install=shade.getDeclaredMethod("installStatusBarColors",ClassLoader.class); install.setAccessible(true);
        install.invoke(instance,NotificationTemplateChecks.class.getClassLoader());
        check(XposedBridge.hooks.size()==2,"dispatcher construction and live tint changes hooked");
        var dispatcher=new com.android.systemui.statusbar.phone.DarkIconDispatcherImpl();
        for (var hook:XposedBridge.hooks.values()) {
            XC_MethodHook.MethodHookParam p=new XC_MethodHook.MethodHookParam(); p.thisObject=dispatcher;
            dispatcher.mIconTint=0xffffffff; hook.afterHookedMethod(p);
            check(ReplyTextColors.foreground==0xffffffff,"light status-bar text captured");
            dispatcher.mIconTint=0xff101010; hook.afterHookedMethod(p);
            check(ReplyTextColors.foreground==0xff101010,"dark status-bar text captured");
            dispatcher.mDumpableName="DarkIconDispatcherImpl1"; dispatcher.mIconTint=0xffabcdef; hook.afterHookedMethod(p);
            check(ReplyTextColors.foreground==0xff101010,"secondary display cannot overwrite phone color");
            dispatcher.mDumpableName="DarkIconDispatcherImpl";
        }
        System.out.println("PASS notification templates and status-bar color hooks (" + checks + " assertions)");
    }
}""",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    parser.add_argument("--sdk", required=True, type=Path)
    args = parser.parse_args()
    production = ROOT / "app/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes"
    android = args.sdk / "platforms/android-37.0/android.jar"
    with tempfile.TemporaryDirectory(prefix="weliquid-reply-template-") as folder:
        base = Path(folder)
        paths = []
        for name, source in SOURCES.items():
            path = base / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
            paths.append(path)
        classes = base / "classes"
        classes.mkdir()
        subprocess.run([str(args.jdk / "bin/javac.exe"), "-encoding", "UTF-8", "-cp", f"{production};{android}", "-d", str(classes), *map(str, paths)], check=True)
        subprocess.run([str(args.jdk / "bin/java.exe"), "-cp", f"{classes};{production};{android}", "dev.weliquid.xposed.NotificationTemplateChecks"], check=True)


if __name__ == "__main__":
    main()
