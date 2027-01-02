"""Check compiled reply history, cancellation handoff and member identity."""
from notification_template_checks import ROOT, SOURCES, main

SOURCES.update({
    "android/widget/RemoteViews.java": """package android.widget;
public class RemoteViews {
    public CharSequence text;
    public RemoteViews() {}
    public RemoteViews(android.app.Notification.MessagingStyle style) {
        if (style.getMessages().size() == 1) text=style.getMessages().get(0).getText();
    }
}""",
    "com/tencent/mm/pointers/PString.java": "package com.tencent.mm.pointers; public class PString { public String value; }",
    "com/tencent/mm/pointers/PInt.java": "package com.tencent.mm.pointers; public class PInt {}",
    "qm/a0.java": """package qm;
import com.tencent.mm.pointers.*;
public class a0 {
    public static String m(String unused,int flag,String room,String message,int type,android.content.Context context,
                           PString body,PString sender,PInt n,boolean a,boolean b,String s,int i,boolean c){return null;}
}""",
    "android/os/Bundle.java": """package android.os;
public class Bundle {
    public final java.util.Map<String,Object> values = new java.util.HashMap<>();
    public boolean containsKey(String key) { return values.containsKey(key); }
    public void remove(String key) { values.remove(key); }
    public String getString(String key) { return (String)values.get(key); }
    public Bundle getBundle(String key) { return (Bundle)values.get(key); }
    public void putAll(Bundle other) { values.putAll(other.values); }
    public void putString(String key,String value) { values.put(key,value); }
    public void putStringArray(String key,String[] value) { values.put(key,value); }
    public void putLongArray(String key,long[] value) { values.put(key,value); }
    public String[] getStringArray(String key) { return (String[])values.get(key); }
    public long[] getLongArray(String key) { return (long[])values.get(key); }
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
    public String getPackageName(){return "com.tencent.mm";}
    public int checkSelfPermission(String key){return 0;}
    public final android.media.AudioManager audio = new android.media.AudioManager();
    public final android.app.NotificationManager manager = new android.app.NotificationManager();
    public <T> T getSystemService(Class<T> type) { return type.cast(type==android.media.AudioManager.class ? audio : manager); }
}""",
    "android/media/AudioManager.java": """package android.media;
public class AudioManager { public int mode; public int getMode() { return mode; } }""",
    "android/content/Intent.java": """package android.content;
public class Intent {
    public final android.os.Bundle extras=new android.os.Bundle();
    public String id,pkg;
    public Intent(String action){}
    public Intent setPackage(String name){pkg=name;return this;}
    public Intent setIdentifier(String token){id=token;return this;}
    public Intent putExtra(String key,String value){extras.putString(key,value);return this;}
}""",
    "android/app/PendingIntent.java": """package android.app;
public class PendingIntent {
    public android.content.Intent intent; public int flags;
    public static PendingIntent getBroadcast(android.content.Context c,int code,android.content.Intent intent,int flags){
        PendingIntent send=new PendingIntent();send.intent=intent;send.flags=flags;return send;
    }
}""",
    "android/app/RemoteInput.java": """package android.app;
public class RemoteInput {
    String key;
    public RemoteInput(String s){key=s;}
    public String getResultKey(){return key;}
    public static class Builder {
        String key;
        public Builder(String s){key=s;}
        public Builder setLabel(CharSequence s){return this;}
        public RemoteInput build(){return new RemoteInput(key);}
    }
}""",
    "dev/weliquid/feature/HostDatabaseBridge.java": """package dev.weliquid.feature;
public class HostDatabaseBridge {
    public static boolean currentCapture(){return true;}
    public static long captureVersion(){return 8L;}
}""",
    "dev/weliquid/feature/SelfProfile.java": """package dev.weliquid.feature;
public class SelfProfile {
    public static String account="one";
    public static String accountFromPreferences(){return account;}
}""",
    "android/graphics/Bitmap.java": """package android.graphics;
public class Bitmap {
    public enum Config { ARGB_8888 }
    public boolean recycled;
    public boolean isRecycled(){return recycled;}
    public int getWidth(){return 96;}
    public int getHeight(){return 96;}
    public static Bitmap createScaledBitmap(Bitmap input,int width,int height,boolean filter){return input;}
    public Bitmap copy(Config config,boolean mutable){return new Bitmap();}
}""",
    "android/graphics/drawable/Icon.java": """package android.graphics.drawable;
public class Icon {
    public android.graphics.Bitmap bitmap;
    public static Icon createWithBitmap(android.graphics.Bitmap value){Icon i=new Icon(); i.bitmap=value; return i;}
    public static final int TYPE_RESOURCE=2;
    public int type=1;
    public int getType(){return type;}
    public static Icon createWithResource(android.content.Context c,int resource){return new Icon();}
}""",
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
    public android.widget.RemoteViews contentView,bigContentView,headsUpContentView;
    public MessagingStyle style;
    public boolean silent;
    public Action[] actions;
    public static class Action {
        public PendingIntent send;public RemoteInput[] inputs;public boolean locked;
        public RemoteInput[] getRemoteInputs(){return inputs;}
        public static class Builder {
            Action a=new Action();
            public Builder(android.graphics.drawable.Icon icon,CharSequence title,PendingIntent send){a.send=send;}
            public Builder setSemanticAction(int value){return this;}
            public Builder setAuthenticationRequired(boolean value){a.locked=value;return this;}
            public Builder setAllowGeneratedReplies(boolean value){return this;}
            public Builder addRemoteInput(RemoteInput input){a.inputs=new RemoteInput[]{input};return this;}
            public Action build(){return a;}
        }
    }
    public android.graphics.drawable.Icon icon;
    public android.graphics.drawable.Icon getLargeIcon() { return icon; }
    public Notification clone() {
        try { Notification n=(Notification)super.clone(); n.extras=new Bundle(); n.extras.values.putAll(extras.values); return n; }
        catch(CloneNotSupportedException error) { throw new AssertionError(error); }
    }
    public static class Builder {
        final Notification n;
        public Builder(Notification value) { n=value; }
        public static Builder recoverBuilder(android.content.Context c,Notification value) { return new Builder(value); }
        public Builder setStyle(Style value) { n.style=(MessagingStyle)value; return this; }
        public android.widget.RemoteViews createContentView() { return new android.widget.RemoteViews(n.style); }
        public android.widget.RemoteViews createHeadsUpContentView() { return new android.widget.RemoteViews(n.style); }
        public Style getStyle(){return n.style;}
        public Builder setContentTitle(CharSequence title){n.extras.values.put(EXTRA_TITLE,title);return this;}
        public Builder setLargeIcon(android.graphics.drawable.Icon value){n.icon=value;return this;}
        public Builder setOnlyAlertOnce(boolean value){n.silent=value;return this;}
        public Builder setActions(Action... actions){n.actions=actions;return this;}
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
        Person user;
        CharSequence title;
        public MessagingStyle(Person user) { this.user=user; }
        public Person getUser() { return user; }
        public CharSequence getConversationTitle() { return title; }
        boolean group;
        public MessagingStyle setGroupConversation(boolean value) { group=value;return this; }
        public boolean isGroupConversation(){return group;}
        public java.util.List<Message> getHistoricMessages(){return java.util.Collections.emptyList();}
        public MessagingStyle setConversationTitle(CharSequence value) { title=value; return this; }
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
    public Notification posted;
    public void notify(String tag,int id,Notification item){posted=item;}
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
    public static class AvatarReader {
        static android.graphics.Bitmap image;
        static String lastMember;
        static int fallbackReads;
        public AvatarReader(Context context) {}
        public android.graphics.Bitmap read(Context context,String member,String suffix){lastMember=member; return image;}
        public static android.graphics.Bitmap fallback(String member){fallbackReads++; return new android.graphics.Bitmap();}
    }
    static void avatarReader() throws Exception {
        reset();
        set("avatar",AvatarReader.class.getMethod("read",Context.class,String.class,String.class));
        set("contactAvatar",AvatarReader.class.getMethod("fallback",String.class));
        Method lookup=type.getDeclaredMethod("memberIcon",String.class,String.class);
        lookup.setAccessible(true);
        AvatarReader.image=new android.graphics.Bitmap();
        var icon=(android.graphics.drawable.Icon)lookup.invoke(instance,"one","wxid_a");
        check("wxid_a".equals(AvatarReader.lastMember) && AvatarReader.fallbackReads==0,"notification reader first by member ID");
        AvatarReader.image.recycled=true;
        check(!icon.bitmap.recycled && lookup.invoke(instance,"one","wxid_a")==icon,"cache survives host eviction");
        check(lookup.invoke(instance,"one","wxid_b")!=null && AvatarReader.fallbackReads==1,"invalid bitmap falls back to contact reader");
        check(lookup.invoke(instance,"another","wxid_a")==null,"foreign account cannot reuse old avatar");
    }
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
    static void groupPreviews() throws Throwable {
        reset(); set("enabled",true);
        set("host",NotificationTemplateChecks.class.getClassLoader());
        XposedBridge.hooks.clear();
        var capture=type.getDeclaredMethod("captureGroupPreview");
        capture.setAccessible(true);capture.invoke(instance);
        var hook=XposedBridge.hooks.values().iterator().next();
        var source=Class.forName(type.getName()+"$Incoming").getDeclaredConstructor(String.class,String.class);
        source.setAccessible(true);
        ThreadLocal<Object> incoming=new ThreadLocal<>();set("incoming",incoming);
        var actual=new android.graphics.drawable.Icon();
        var cache=new LinkedHashMap<String,android.graphics.drawable.Icon>();
        cache.put("wxid_a",actual);set("icons",cache);set("avatarAccount","one");
        String room="1@chatroom",mask="成员甲[表情]",real="成员甲"+new String(Character.toChars(0x1f431));
        var id=new com.tencent.mm.pointers.PString();
        id.value="wxid_a";
        var p=new XC_MethodHook.MethodHookParam();
        p.args=new Object[]{null,0,room,"",47,context,null,id};
        p.setResult(real+": [图片]");
        incoming.set(source.newInstance(room,null));
        hook.afterHookedMethod(p);
        var first=groupMessage(null,mask,"[图片]",100);
        incoming.remove();
        var sender=first.style.getMessages().get(0).getSenderPerson();
        check("wxid_a".equals(sender.getKey()) && real.contentEquals(sender.getName()),"resolved group identity and Unicode name before host substitution");
        groupMessage("wxid_a",mask,"测试消息",101);
        groupMessage(null,mask,"[动画表情]",102);
        groupMessage("wxid_b","乙","second",103);
        var rows=groupMessage("wxid_c","丙","third",104).style.getMessages();
        check(rows.size()==5,"preserve image, text and sticker followed by two other senders");
        for(int i=0;i<3;i++){
            var s=rows.get(i).getSenderPerson();
            check(real.contentEquals(s.getName()) && "wxid_a".equals(s.getKey()) && s.getIcon()==actual,
                    "one visual group and original avatar across media "+i);
        }
        check("wxid_b".equals(rows.get(3).getSenderPerson().getKey()) && "wxid_c".equals(rows.get(4).getSenderPerson().getKey()),"following members distinct");
        check("[动画表情]".contentEquals(rows.get(2).getText()),"only the nickname is restored");
        var collision=groupMessage("wxid_d",real,"other member",105).style.getMessages();
        check(collision.get(2).getSenderPerson().getKey()==null,"later duplicate name revokes provisional association");
        check(collision.get(5).getSenderPerson().getIcon()==null,"same display does not steal icon");
        reset();
        groupMessage("wxid_a","同名","one",200);
        groupMessage("wxid_b","同名","two",201);
        check(groupMessage(null,"同名","[表情]",202).style.getMessages().get(2).getSenderPerson().getKey()==null,
                "ambiguous nickname never attributed");
        reset();
        groupMessage("wxid_a","A","one",300);
        check(groupMessage(null,"A","text",301).style.getMessages().get(1).getSenderPerson().getKey()==null,"unknown text not attributed");
        groupMessage("wxid_a","A","one",302);
        check(groupMessage(null,"A","[动画表情]",90303).style.getMessages().get(3).getSenderPerson().getKey()==null,"stale media not attributed");
        reset();
        groupMessage("wxid_a","A","[动画表情]",400);
        var folded=groupMessage("wxid_a","A","[动画表情] 开心",401);
        check(count(folded)==1 && "2 个表情 · 开心".contentEquals(folded.style.getMessages().get(0).getText()),"fold adjacent same member stickers");
        var again=groupMessage("wxid_a","A","[动画表情] 开心",401);
        check(count(again)==1 && again.style.getMessages().get(0).getText().toString().startsWith("2 个"),"group repost is idempotent");
        check(count(groupMessage("wxid_b","A","[动画表情]",402))==2,"never fold different user IDs");
        reset();set("incoming",incoming);
        incoming.set(source.newInstance(room,"wxid_other"));hook.afterHookedMethod(p);
        var other=groupMessage(null,mask,"demo",500).style.getMessages().get(0).getSenderPerson();
        check("wxid_other".equals(other.getKey()) && mask.contentEquals(other.getName()),"a conflicting native preview does not replace verified metadata");
        p.args[2]="2@chatroom";incoming.set(source.newInstance(room,null));hook.afterHookedMethod(p);
        check(groupMessage(null,mask,"demo",501).style.getMessages().get(1).getSenderPerson().getKey()==null,"different room ignored");
    }
    static void failedReply()throws Exception {
        reset();set("enabled",true);
        var routeClass=Class.forName("dev.weliquid.feature.ReplyRoute");
        var ctor=routeClass.getDeclaredConstructor(String.class,String.class,long.class);ctor.setAccessible(true);
        var route=ctor.newInstance("one","1@chatroom",8L);
        var retry=type.getDeclaredMethod("resetFailedReply",String.class,routeClass);retry.setAccessible(true);
        var original=groupMessage("wxid_a","Alice","text",100);
        var other=new Notification.Action();var consumed=new Notification.Action();
        consumed.inputs=new RemoteInput[]{new RemoteInput("dev.weliquid.REPLY.text")};
        original.actions=new Notification.Action[]{other,consumed};
        retry.invoke(null,"token",route);
        var posted=context.manager.posted;
        check(posted!=null && posted.silent && posted.actions[0]==other,"failed reply silently restores only module action");
        var action=posted.actions[1];
        check(action!=consumed && action.locked && original.actions[1]==consumed,"fresh action remains authenticated, original untouched");
        check("1@chatroom".equals(action.send.intent.extras.getString("dev.weliquid.REPLY.talker"))
                && "one".equals(action.send.intent.extras.getString("dev.weliquid.REPLY.account"))
                && "token".equals(action.send.intent.id) && "com.tencent.mm".equals(action.send.intent.pkg),
                "retry stays bound to group, not the visual member");
        context.manager.posted=null;
        retry.invoke(null,"old",route);
        check(context.manager.posted==null,"replaced post untouched");
        retry.invoke(null,"token",ctor.newInstance("one","different",8L));
        check(context.manager.posted==null,"unrelated recipient untouched");
        retry.invoke(null,"token",ctor.newInstance("one","1@chatroom",7L));
        check(context.manager.posted==null,"changed session untouched");
        context.manager.active=new StatusBarNotification[0];retry.invoke(null,"token",route);
        check(context.manager.posted==null,"no resurrection after dismissal");
    }
    static void privateAvatarAndStickers() throws Throwable {
        reset();
        set("enabled",true);
        var cache=new LinkedHashMap<String,android.graphics.drawable.Icon>();
        set("icons",cache); set("avatarAccount","one");
        android.os.Handler.scheduled=0;
        String[] bodies={"[动画表情]","[动画表情] 冲呀","[动画表情] 快乐","[动画表情]"};
        Notification latest=null;
        for(int i=0;i<bodies.length;i++){
            Notification n=original(bodies[i],100+i);
            n.extras.putString(Notification.EXTRA_TITLE,"联系人甲[表情]");
            latest=convert(n,"alice");
            active(latest,1);
        }
        check(android.os.Handler.scheduled>0,"cold private avatar schedules a lookup");
        check("联系人甲".contentEquals(latest.extras.getCharSequence(Notification.EXTRA_TITLE)),"separate sticker tag from contact");
        check(count(latest)==1 && "4 个表情 · 冲呀、快乐".contentEquals(latest.style.getMessages().get(0).getText()),
              "private sticker burst is concise and retains captions");
        var duplicate=original(bodies[3],103);
        duplicate.extras.putString(Notification.EXTRA_TITLE,"联系人甲[表情]");
        check(convert(duplicate,"alice").style.getMessages().get(0).getText().toString().startsWith("4 个"),"no double count on repost");
        var photo=new android.graphics.drawable.Icon();cache.put("alice",photo);
        Method refresh=type.getDeclaredMethod("refreshMemberIcons",String.class,String.class,String.class,int.class);
        refresh.setAccessible(true);
        refresh.invoke(instance,"one","alice","bob",0);
        check(context.manager.posted==null,"wrong contact cannot refresh");
        dev.weliquid.feature.SelfProfile.account="two";
        refresh.invoke(instance,"one","alice","alice",0);
        check(context.manager.posted==null,"account switch discards late result");
        dev.weliquid.feature.SelfProfile.account="one";
        refresh.invoke(instance,"one","alice","alice",0);
        var posted=context.manager.posted;
        check(posted!=null && posted.silent && posted.getLargeIcon()==photo,"private avatar silently refreshes collapsed view");
        var sender=posted.style.getMessages().get(0).getSenderPerson();
        check(sender.getIcon()==photo && sender.getName().toString().equals("联系人甲"),"expanded row receives same avatar and clean name");
        check("alice".equals(posted.style.getMessages().get(0).getExtras().getString("dev.weliquid.REPLY.member")),
              "private sender participates in SystemUI recycled-row updates");
        active(posted,1);
        var text=convert(original("hello",104),"alice");
        check(count(text)==2 && text.getLargeIcon()==photo && text.style.getMessages().get(1).getSenderPerson().getIcon()==photo,
              "warm contact icon and ordinary message after sticker summary");
        active(text,1);
        check(count(convert(original("[动画表情]",105),"alice"))==3,"ordinary text separates bursts");
        check(convert(original("same nickname",106),"bob").getLargeIcon()==null,"contact isolation");
        context.manager.posted=null;
        context.manager.active=new StatusBarNotification[0];
        refresh.invoke(instance,"one","alice","alice",0);
        check(context.manager.posted==null,"dismissal does not recreate notification");
        reset();
        var nativePhoto=original("hello",110);
        nativePhoto.icon=photo;
        check(convert(nativePhoto,"alice").getLargeIcon()==photo,"preserve original contact bitmap");
        var plain=original("ordinary text",111);
        plain.extras.putString(Notification.EXTRA_TITLE,"联系人甲[表情]");
        check("联系人甲[表情]".contentEquals(convert(plain,"alice").extras.getCharSequence(Notification.EXTRA_TITLE)),
              "literal nickname preserved for plain messages");
        groupMessage("wxid_a","Alice",bodies[0],201);
        check(count(groupMessage("wxid_b","Bob",bodies[1],202))==2,"group members are not folded together");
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
            var during=convert(original("during call",101),"alice");
            check(count(during)==2,"private history during call "+mode);
            check("during call".contentEquals(during.contentView.text) && "during call".contentEquals(during.headsUpContentView.text),"latest private banner "+mode);
            active(convert(original("Alice: one",102),"1@chatroom"),1);
            var groupCall=convert(original("Bob: two",103),"1@chatroom");
            check(count(groupCall)==2 && "two".contentEquals(groupCall.headsUpContentView.text),"group history during call "+mode);
            context.audio.mode=0;
            var present=instance.getClass().getDeclaredMethod("present",Notification.Builder.class);
            present.setAccessible(true);
            var normal=(Notification)present.invoke(null,new Notification.Builder(during.clone()));
            check(normal.contentView==null && normal.headsUpContentView==null && count(normal)==2,"call template released "+mode);
            Notification prepared=prepared("alice"), custom=original("custom",104);
            custom.bigContentView=new android.widget.RemoteViews();
            check(convert.invoke(instance,prepared,custom,"one","alice","tag",1)==prepared,"native custom view preserved "+mode);
        }
        avatarBurst();
        privateAvatarAndStickers();
        groupPreviews();
        avatarReader();
        failedReply();
        System.out.println("PASS notification history and member handoff ("+checks+" assertions)");
    }
}""",
})

if __name__ == "__main__":
    main()
