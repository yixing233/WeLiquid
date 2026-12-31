"""Check compiled reply history, cancellation handoff and member identity."""
from notification_template_checks import ROOT, SOURCES, main

SOURCES.update({
    "android/os/Bundle.java": """package android.os;
public class Bundle {
    public final java.util.Map<String,Object> values = new java.util.HashMap<>();
    public boolean containsKey(String key) { return values.containsKey(key); }
    public String getString(String key) { return (String)values.get(key); }
    public Bundle getBundle(String key) { return (Bundle)values.get(key); }
    public void putAll(Bundle other) { values.putAll(other.values); }
    public void putString(String key,String value) { values.put(key,value); }
    public CharSequence getCharSequence(String key) { return (CharSequence)values.get(key); }
    public long getLong(String key) { return (Long)values.getOrDefault(key,0L); }
    public <T> T getParcelable(String key,Class<T> type) { return type.cast(values.get(key)); }
    @SuppressWarnings("unchecked") public <T> T[] getParcelableArray(String key,Class<T> type) { return (T[])values.get(key); }
}""",
    "android/os/SystemClock.java": """package android.os;
public class SystemClock { public static long elapsedRealtime() { return 10000; } }""",
    "android/os/Handler.java": """package android.os;
public class Handler {
    public static int scheduled;
    public boolean postDelayed(Runnable work,long delay) { scheduled++; return true; }
}""",
    "android/content/Context.java": """package android.content;
public class Context {
    public final android.media.AudioManager audio = new android.media.AudioManager();
    public final android.app.NotificationManager manager = new android.app.NotificationManager();
    public <T> T getSystemService(Class<T> type) { return type.cast(type==android.media.AudioManager.class ? audio : manager); }
}""",
    "android/media/AudioManager.java": """package android.media;
public class AudioManager { public int mode; public int getMode() { return mode; } }""",
    "android/graphics/drawable/Icon.java": "package android.graphics.drawable; public class Icon {}",
    "android/net/Uri.java": "package android.net; public class Uri {}",
    "android/app/Person.java": """package android.app;
public class Person {
    String name,key;
    android.graphics.drawable.Icon icon;
    public CharSequence getName() { return name; }
    public String getKey() { return key; }
    public android.graphics.drawable.Icon getIcon() { return icon; }
    public Builder toBuilder() { return new Builder().setName(name).setKey(key).setIcon(icon); }
    public static class Builder {
        final Person p = new Person();
        public Builder setName(CharSequence value) { p.name=value==null?null:value.toString(); return this; }
        public Builder setKey(String value) { p.key=value; return this; }
        public Builder setIcon(android.graphics.drawable.Icon value) { p.icon=value; return this; }
        public Person build() { return p; }
    }
}""",
    "android/app/Notification.java": """package android.app;
import android.os.Bundle;
public class Notification implements Cloneable {
    public static final String EXTRA_MESSAGES="android.messages", EXTRA_TEXT_LINES="android.textLines", EXTRA_TITLE="android.title", EXTRA_TEXT="android.text", EXTRA_BIG_TEXT="android.bigText";
    public Bundle extras=new Bundle();
    public long when=100;
    public android.widget.RemoteViews contentView,bigContentView;
    public MessagingStyle style;
    public android.graphics.drawable.Icon getLargeIcon() { return null; }
    public Notification clone() {
        try { Notification n=(Notification)super.clone(); n.extras=new Bundle(); n.extras.values.putAll(extras.values); return n; }
        catch(CloneNotSupportedException error) { throw new AssertionError(error); }
    }
    public static class Builder {
        final Notification n;
        public Builder(Notification value) { n=value; }
        public static Builder recoverBuilder(android.content.Context c,Notification value) { return new Builder(value); }
        public Builder setStyle(Style value) { n.style=(MessagingStyle)value; return this; }
        public Notification build() {
            Bundle[] rows=new Bundle[n.style.messages.size()];
            for(int i=0;i<rows.length;i++) {
                var m=n.style.messages.get(i); Bundle b=new Bundle();
                b.values.put("text",m.text); b.values.put("time",m.time); b.values.put("sender_person",m.person);
                b.values.put("extras",m.getExtras()); rows[i]=b;
            }
            n.extras.values.put(EXTRA_MESSAGES,rows); return n;
        }
    }
    public static class Style {}
    public static class MessagingStyle extends Style {
        final java.util.List<Message> messages=new java.util.ArrayList<>();
        public MessagingStyle(Person user) {}
        public MessagingStyle setGroupConversation(boolean value) { return this; }
        public MessagingStyle setConversationTitle(CharSequence value) { return this; }
        public MessagingStyle addMessage(Message m) { messages.add(m); return this; }
        public MessagingStyle addMessage(CharSequence t,long time,Person p) { return addMessage(new Message(t,time,p)); }
        public java.util.List<Message> getMessages() { return messages; }
        public static class Message {
            final CharSequence text; final long time; final Person person;
            final Bundle extras = new Bundle();
            public Bundle getExtras() { return extras; }
            public String getDataMimeType() { return null; }
            public android.net.Uri getDataUri() { return null; }
            public Message setData(String type, android.net.Uri uri) { return this; }
            public Message(CharSequence t,long at,Person p) { text=t; time=at; person=p; }
            public CharSequence getText() { return text; }
            public long getTimestamp() { return time; }
            public Person getSenderPerson() { return person; }
        }
    }
}""",
    "android/app/NotificationManager.java": """package android.app;
public class NotificationManager {
    public android.service.notification.StatusBarNotification[] active={};
    public android.service.notification.StatusBarNotification[] getActiveNotifications() { return active; }
}""",
    "android/service/notification/StatusBarNotification.java": """package android.service.notification;
public class StatusBarNotification {
    final android.app.Notification notification; final int id;
    public StatusBarNotification(android.app.Notification n,int value) { notification=n; id=value; }
    public android.app.Notification getNotification() { return notification; }
    public int getId() { return id; }
    public String getTag() { return "tag"; }
    public long getPostTime() { return 200; }
}""",
    "android/text/TextUtils.java": """package android.text;
public class TextUtils {
    public static boolean equals(CharSequence a,CharSequence b) { return java.util.Objects.equals(a==null?null:a.toString(),b==null?null:b.toString()); }
}""",
    "dev/weliquid/xposed/NotificationTemplateChecks.java": """package dev.weliquid.xposed;
import android.app.*;
import android.content.Context;
import android.service.notification.StatusBarNotification;
import java.lang.reflect.*;
import java.util.*;

public class NotificationTemplateChecks {
    static class ReusedRow {
        Notification.MessagingStyle.Message model;
        public ReusedRow getState() { return this; }
        public void setMessage(Notification.MessagingStyle.Message value) { model=value; }
    }
    static class Layout {
        private ReusedRow findAndRemoveMatchingMessage(Notification.MessagingStyle.Message message) { return null; }
    }
    static Class<?> type;
    static Object instance;
    static Context context;
    static Method convert,history;
    static int checks;
    static void check(boolean value,String label) { if(!value)throw new AssertionError(label); checks++; }
    static void set(String name,Object value)throws Exception { Field f=type.getDeclaredField(name); f.setAccessible(true); f.set(instance,value); }
    static String stamp(String account,String room)throws Exception { return (String)history.invoke(null,"token",account,room); }
    static Notification original(String text,long time) {
        Notification n=new Notification(); n.when=time;
        n.extras.values.put(Notification.EXTRA_TITLE,"Alice"); n.extras.values.put(Notification.EXTRA_TEXT,text); return n;
    }
    static Notification prepared(String room)throws Exception {
        Notification n=new Notification(); n.extras.putString("dev.weliquid.REPLY.token","token"); n.extras.putString("dev.weliquid.REPLY.history",stamp("one",room)); return n;
    }
    static Notification convert(Notification n,String room)throws Exception { return (Notification)convert.invoke(instance,prepared(room),n,"one",room,"tag",1); }
    static void active(Notification n,int id) { context.manager.active=new StatusBarNotification[]{new StatusBarNotification(n,id)}; }
    static int count(Notification n) { return n.style.getMessages().size(); }
    static void reset()throws Exception {
        context=new Context(); Field app=type.getDeclaredField("app"); app.setAccessible(true); app.set(null,context);
        set("incoming",new ThreadLocal<>()); set("icons",new LinkedHashMap<>()); set("cancelled",new ArrayDeque<>()); set("avatarHandler",new android.os.Handler());
        set("avatarFetched",new LinkedHashMap<>());
    }
    static void cancelled(Notification n,long time)throws Exception {
        Class<?> entry=Class.forName(type.getName()+"$Cancelled"); Constructor<?> ctor=entry.getDeclaredConstructors()[0]; ctor.setAccessible(true);
        var entries=new ArrayDeque<>(); entries.add(ctor.newInstance(n,time)); set("cancelled",entries);
    }
    static Notification groupMessage(String id,String name,String body,long time)throws Exception {
        Notification n=original(name+": "+body,time);
        n.extras.putString("dev.weliquid.REPLY.account","one");
        n.extras.putString("dev.weliquid.REPLY.room","1@chatroom");
        n.extras.putString("dev.weliquid.REPLY.member",id);
        Notification result=convert(n,"1@chatroom");
        active(result,1);
        return result;
    }
    static void avatarBurst() throws Throwable {
        reset();
        var cache=new LinkedHashMap<String,android.graphics.drawable.Icon>();
        set("icons",cache); set("avatarAccount","one");
        var first=groupMessage("wxid_a","Alice","first",100);
        var reused=new ReusedRow();
        reused.model=first.style.getMessages().get(0);
        check(reused.model.getSenderPerson().getIcon()==null,"cold avatar pending");
        groupMessage("wxid_a","Alice","[sticker]",101);
        groupMessage("wxid_a","Alice","third",102);
        var next=groupMessage("wxid_b","Bob","fourth",103);
        var rows=next.style.getMessages();
        check(rows.size()==4,"separate message bodies preserved");
        var a=new android.graphics.drawable.Icon(); var b=new android.graphics.drawable.Icon();
        cache.put("wxid_b",b); cache.put("wxid_a",a);
        Method sync=type.getDeclaredMethod("syncMemberIcons",String.class,List.class); sync.setAccessible(true);
        check((boolean)sync.invoke(instance,"one",rows),"both completions applied to stale snapshot");
        int groups=0; String last=null;
        for(int i=0;i<rows.size();i++) {
            Person sender=rows.get(i).getSenderPerson();
            if(!sender.getKey().equals(last))groups++;
            last=sender.getKey();
            check(sender.getIcon()==(i==3?b:a),"correct avatar for row "+i);
        }
        check(groups==2,"three consecutive messages share one avatar, then a new sender");
        Method install=ShadeGestures.class.getDeclaredMethod("installMemberAvatars",Class.class);
        install.setAccessible(true); install.invoke(null,Layout.class);
        var hook=XposedBridge.hooks.values().iterator().next();
        var p=new XC_MethodHook.MethodHookParam(); p.setResult(reused); p.args=new Object[]{rows.get(0)};
        hook.afterHookedMethod(p);
        check(reused.model.getSenderPerson().getIcon()==a,"recycled first row picks up late icon");
        p.args[0]=new Notification.MessagingStyle.Message("other",1,null); hook.afterHookedMethod(p);
        check(reused.model==rows.get(0),"other applications ignored");
        var again=groupMessage("wxid_a","Alice","fifth",104);
        check(count(again)==5 && again.style.getMessages().get(4).getSenderPerson().getIcon()==a,"sender returns after Bob");
        var another=groupMessage("wxid_c","Alice","sixth",105);
        check(another.style.getMessages().get(5).getSenderPerson().getIcon()==null,"same nickname distinct member");
    }
    public static void main(String[] args)throws Throwable {
        Field field=sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        type=Class.forName("dev.weliquid.feature.NotificationReply"); instance=((sun.misc.Unsafe)field.get(null)).allocateInstance(type);
        convert=type.getDeclaredMethod("conversationStyle",Notification.class,Notification.class,String.class,String.class,String.class,int.class); convert.setAccessible(true);
        Class<?> route=Class.forName("dev.weliquid.feature.ReplyRoute"); history=route.getDeclaredMethod("history",String.class,String.class,String.class); history.setAccessible(true);
        reset(); Notification first=convert(original("first",100),"alice");
        check(count(first)==1,"one message"); check("alice".equals(first.style.getMessages().get(0).getSenderPerson().getKey()),"stable private sender ID");
        active(first,2); Notification second=convert(original("second",101),"alice"); check(count(second)==2,"history survives native slot change");
        check("first".contentEquals(second.style.getMessages().get(0).getText()),"messages remain separate");
        active(second,1); check(count(convert(original("second",101),"alice"))==2,"same event deduplicated");
        check(count(convert(original("second",102),"alice"))==3,"identical text at different time retained");
        reset(); cancelled(second,9500); check(count(convert(original("third",103),"alice"))==3,"native cancel-repost handoff");
        Field cache=type.getDeclaredField("cancelled"); cache.setAccessible(true); check(((Deque<?>)cache.get(instance)).isEmpty(),"handoff consumed");
        reset(); cancelled(second,8000); check(count(convert(original("third",103),"alice"))==1,"expired history discarded");
        reset(); cancelled(second,9500); check(count(convert(original("new",104),"bob"))==1,"different chat isolated");
        reset(); Notification other=second.clone(); other.extras.putString("dev.weliquid.REPLY.history",stamp("two","alice")); active(other,1);
        check(count(convert(original("new",104),"alice"))==1,"different account isolated");
        reset(); Notification accumulated=first;
        for(int i=0;i<12;i++) { active(accumulated,1); accumulated=convert(original("message"+i,110+i),"alice"); }
        check(count(accumulated)==7,"bounded history");
        reset(); Notification group=original("Alice: hello",100);
        group.extras.putString("dev.weliquid.REPLY.account","one"); group.extras.putString("dev.weliquid.REPLY.room","1@chatroom"); group.extras.putString("dev.weliquid.REPLY.member","wxid_member");
        var icon=new android.graphics.drawable.Icon(); var icons=new LinkedHashMap<String,android.graphics.drawable.Icon>(); icons.put("wxid_member",icon); set("icons",icons); set("avatarAccount","one");
        Person sender=convert(group,"1@chatroom").style.getMessages().get(0).getSenderPerson();
        check("wxid_member".equals(sender.getKey()),"raw member identity survives handoff"); check(sender.getIcon()==icon,"member avatar uses raw ID");
        group.extras.putString("dev.weliquid.REPLY.account","two"); check(convert(group,"1@chatroom").style.getMessages().get(0).getSenderPerson().getKey()==null,"foreign identity ignored");
        for(int mode:new int[]{2,3}) {
            reset(); context.audio.mode=mode;
            active(first,1);
            check(count(convert(original("during call",101),"alice"))==2,"private history during call "+mode);
            active(convert(original("Alice: one",102),"1@chatroom"),1);
            check(count(convert(original("Bob: two",103),"1@chatroom"))==2,"group history during call "+mode);
            Notification prepared=prepared("alice"), custom=original("custom",104);
            custom.bigContentView=new android.widget.RemoteViews();
            check(convert.invoke(instance,prepared,custom,"one","alice","tag",1)==prepared,"native custom view preserved "+mode);
        }
        avatarBurst();
        System.out.println("PASS notification history and member handoff ("+checks+" assertions)");
    }
}""",
})

if __name__ == "__main__":
    main()
