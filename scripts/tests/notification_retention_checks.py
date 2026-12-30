"""Exercise the real notification lifecycle hooks with a deterministic clock and host queue."""
from pathlib import Path
import argparse
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
TESTS = ROOT / "scripts/tests"
APP = ROOT / "app/src/main/java/dev/weliquid"

SOURCES = {
    "android.os.SystemClock": "public class SystemClock {public static long now; public static long elapsedRealtime(){return now;}}",
    "android.os.Looper": "public class Looper {public static Looper getMainLooper(){return new Looper();}}",
    "android.os.Handler": """
public class Handler {
    public static final java.util.Map<Runnable,Long> tasks = new java.util.LinkedHashMap<>();
    public static boolean reject;
    public Handler(Looper l) {}
    public boolean postDelayed(Runnable task,long ms) {
        if (reject) return false;
        tasks.put(task, SystemClock.now+ms); return true;
    }
    public void removeCallbacks(Runnable task) {tasks.remove(task);}
    public static void advance(long ms) {
        SystemClock.now += ms;
        for (var e : new java.util.ArrayList<>(tasks.entrySet()))
            if(e.getValue()<=SystemClock.now){tasks.remove(e.getKey());e.getKey().run();}
    }
}""",
    "android.os.PowerManager": "public class PowerManager {public static boolean screen=true; public boolean isInteractive(){return screen;}}",
    "android.app.KeyguardManager": "public class KeyguardManager {public static boolean locked; public boolean isKeyguardLocked(){return locked;}}",
    "android.app.ActivityManager": """
public class ActivityManager {
    public static int importance=400;
    public static class RunningAppProcessInfo {public static final int IMPORTANCE_FOREGROUND=100;public int importance;}
    public static void getMyMemoryState(RunningAppProcessInfo state){state.importance=importance;}
}""",
    "android.app.Notification": """
public class Notification {
    public static final int FLAG_BUBBLE=4096, FLAG_GROUP_SUMMARY=512;
    public int flags;
    public String shortcut, channel="message_channel_new_id";
    public BubbleMetadata metadata;
    public record BubbleMetadata(String getShortcutId) {}
    public String getShortcutId(){return shortcut;}
    public String getChannelId(){return channel;}
    public BubbleMetadata getBubbleMetadata(){return metadata;}
    public final Extras extras=new Extras();
    public static class Extras extends java.util.HashMap<String,String> {
        public void putString(String k,String v){put(k,v);}
        public String getString(String k){return get(k);}
    }
}""",
    "android.service.notification.StatusBarNotification": """
public record StatusBarNotification(int getId, String getTag, android.app.Notification getNotification) {
    public String getPackageName(){return "com.tencent.mm";}
    public boolean isClearable(){return true;}
}""",
    "android.app.NotificationManager": """
import android.service.notification.StatusBarNotification;
public class NotificationManager {
    public final java.util.Map<Integer,Notification> active=new java.util.HashMap<>();
    public int cancels;
    public void cancel(String tag,int id){active.remove(id);cancels++;}
    public StatusBarNotification[] getActiveNotifications(){
        return active.entrySet().stream().map(e->new StatusBarNotification(e.getKey(),null,e.getValue()))
            .toArray(StatusBarNotification[]::new);
    }
}""",
    "android.content.BroadcastReceiver": "public abstract class BroadcastReceiver {public abstract void onReceive(Context c, Intent i);}",
    "android.content.IntentFilter": "public class IntentFilter {public IntentFilter(String a){}}",
    "android.content.SharedPreferences": """
public class SharedPreferences {
    public interface OnSharedPreferenceChangeListener {void onSharedPreferenceChanged(SharedPreferences p,String key);}
    public OnSharedPreferenceChangeListener change;
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener cb){change=cb;}
}""",
    "android.content.Context": """
public class Context {
    public static final int MODE_PRIVATE=0, RECEIVER_NOT_EXPORTED=4;
    public BroadcastReceiver receiver;
    public final SharedPreferences prefs = new SharedPreferences();
    public final android.app.NotificationManager manager = new android.app.NotificationManager();
    public SharedPreferences getSharedPreferences(String name,int mode){return prefs;}
    public Intent registerReceiver(BroadcastReceiver r,IntentFilter f,int flags){receiver=r;return null;}
    public <T>T getSystemService(Class<T> c){
        if(c==android.app.NotificationManager.class)return c.cast(manager);
        if(c==android.app.KeyguardManager.class)return c.cast(new android.app.KeyguardManager());
        return c.cast(new android.os.PowerManager());
    }
}""",
    "pm.g": "public class g {public void d(z2.n1 host,int id){}}",
    "z2.n1": "public class n1 {}",
    "dev.weliquid.xposed.XposedBridge": """
import dev.weliquid.xposed.XC_MethodHook.MethodHookParam;
public class XposedBridge {
    public static class HookToken {}
    public static void unhook(HookToken t){}
    public static void log(String s){}
    public static XC_MethodHook cancel;
    public static XC_MethodHook.Unhook hookMethod(java.lang.reflect.Method m, XC_MethodHook hook){
        if(m.getName().equals("cancel")) cancel=hook;
        return new XC_MethodHook.Unhook(m,hook,new HookToken());
    }
    public static boolean blocked(Object manager, String tag,int id) throws Throwable {
        MethodHookParam p=new MethodHookParam();p.thisObject=manager;p.args=new Object[]{tag,id};
        cancel.beforeHookedMethod(p);return p.returnEarly;
    }
}""",
}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--jdk", required=True, type=Path)
    jdk = parser.parse_args().jdk
    with tempfile.TemporaryDirectory(prefix="weliquid-retention-") as tmp:
        directory = Path(tmp)
        for cls, source in SOURCES.items():
            pkg, name = cls.rsplit(".", 1)
            (directory / (name + ".java")).write_text("package " + pkg + ";\n" + source, encoding="utf-8")
        subprocess.run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", directory,
                        APP / "feature/NotificationRetention.java", APP / "feature/ReplyRoute.java",
                        APP / "xposed/XC_MethodHook.java", TESTS / "NotificationRetentionChecks.java",
                        *sorted((TESTS / "reply-route").rglob("*.java")), *sorted(directory.glob("*.java"))], check=True)
        subprocess.run([jdk / "bin/java.exe", "-cp", directory, "dev.weliquid.feature.NotificationRetentionChecks"], check=True)


if __name__ == "__main__":
    main()
