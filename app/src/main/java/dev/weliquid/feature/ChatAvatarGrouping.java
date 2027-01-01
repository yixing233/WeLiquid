package dev.weliquid.feature;

import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/** Groups repeated avatars and aligns the remaining avatars to their message bubbles. */
final class ChatAvatarGrouping {
    static final String KEY_GROUPING = "chat_avatar_grouping_enabled";
    static final String KEY_SEND_MOTION = "chat_send_motion";
    static final String KEY_RECALL_MOTION = "chat_recall_motion";
    static final String KEY_BOTTOM_ALIGN = "chat_avatar_bottom_align_enabled";
    // WeChat 8.0.76 chat row: bk1 is the sender avatar, br1 is the time label.
    private static final int AVATAR = 0x7f090f40;
    private static final int TIME_LABEL = 0x7f091092;
    private static final int AVATAR_SLOT = 0x7f090f43; // bk4, includes avatar touch and overlay views
    private static final int[] BUBBLE_IDS = {0x7f090f5b, 0x7f090f51, 0x7f090f5c}; // bkl, bkg, bkm
    private static final WeakHashMap<View, Boolean> HIDDEN = new WeakHashMap<>();
    private static final WeakHashMap<View, VerticalOffset> OFFSETS = new WeakHashMap<>();
    private static final WeakHashMap<ViewGroup, WeakReference<Watch>> WATCHED = new WeakHashMap<>();
    private static boolean grouping = true;
    private static boolean sendMotion = true;
    private static volatile boolean recallMotion = true;
    private static final WeakHashMap<View, BoundBubble> BOUND = new WeakHashMap<>();
    private static boolean bottomAlign = true;
    private static long bindingRevision;

    private ChatAvatarGrouping() { }

    // Only a registered, visible chat list can own a swipe. Overlapping lists during a
    // conversation transition are ambiguous, so let the host handle that gesture.
    static ViewGroup listAt(View root, int x, int y, android.graphics.Rect bounds) {
        ViewGroup hit = null;
        for (ViewGroup list : WATCHED.keySet()) {
            if (list == null || !list.isShown() || list.getAlpha() == 0 || list.getRootView() != root
                    || !list.getGlobalVisibleRect(bounds) || !bounds.contains(x, y)) continue;
            if (hit != null) return null;
            hit = list;
        }
        return hit;
    }

    /**
     * The normal message holder uses bk1, while a few group/media holders in 8.0.76
     * inflate the same avatar into a different generated id. Prefer the stable id and
     * then resolve the avatar from its touch slot so those members are included too.
     */
    private static View findAvatar(View row) {
        if (row == null) return null;
        View fixed = row.findViewById(AVATAR);
        if (fixed instanceof ImageView && (fixed.isShown() || HIDDEN.containsKey(fixed))) return fixed;
        // Body thumbnails can match the avatar dimensions too.
        return avatarIn(row.findViewById(AVATAR_SLOT), 0, row.getResources().getDisplayMetrics().density);
    }

    private static View avatarIn(View view, int depth, float density) {
        if (view == null || depth > 5) return null;
        // Grouping can collapse the slot to zero height after hiding its avatar.
        if (view.getVisibility() == View.INVISIBLE && HIDDEN.containsKey(view)) return view;
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ImageView && view.getWidth() > 0 && view.getHeight() > 0) {
            int min = Math.round(20f * density), max = Math.round(96f * density);
            if (view.getWidth() >= min && view.getHeight() >= min
                    && view.getWidth() <= max && view.getHeight() <= max
                    && Math.abs(view.getWidth() - view.getHeight()) <= Math.round(12f * density)) {
                return view;
            }
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = avatarIn(group.getChildAt(i), depth + 1, density);
                if (found != null) return found;
            }
        }
        return null;
    }

    static void init(ClassLoader loader) throws ReflectiveOperationException {
        refresh();
        ChatMessageCards.init(loader);
        Class<?> recycler = Class.forName("com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView", false, loader);
        Class<?> wrapper = Class.forName("com.tencent.mm.pluginsdk.ui.tools.r0", false, loader);
        Class<?> rows = wrapper.getSuperclass();
        Class<?> holder = Class.forName("androidx.recyclerview.widget.k3", false, loader);
        Class<?> adapter = Class.forName("androidx.recyclerview.widget.f2", false, loader);
        Class<?> message = Class.forName("com.tencent.mm.storage.e9", false, loader);
        Access access = new Access(recycler, wrapper, holder, message);
        hookRecallNotice(loader, access);
        XC_MethodHook restoreRow = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                if (wrapper.isInstance(param.thisObject)) {
                    bindingRevision++;
                    View row = (View) access.itemView.get(param.args[0]);
                    access.checkRecall(param.thisObject, row);
                    ChatSendMotion.clearIfReused(row, 0);
                    restoreAvatar(row);
                }
            }
        };
        XposedBridge.hookMethod(rows.getDeclaredMethod("y", holder, int.class, java.util.List.class), new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                if (!wrapper.isInstance(param.thisObject)) return;
                View row = (View) access.itemView.get(param.args[0]);
                access.checkRecall(param.thisObject, row);
                BOUND.remove(row);
                RecallBadge.clear(row);
                ChatMessageDirection.clear(row);
                bindingRevision++;
                restoreAvatar(row);
            }

            @Override protected void afterHookedMethod(MethodHookParam param) throws ReflectiveOperationException {
                if (param.hasThrowable() || !wrapper.isInstance(param.thisObject)) return;
                View row = (View) access.itemView.get(param.args[0]);
                int position = (Integer) param.args[1];
                ChatMessageDirection.bind(row, access.outgoing(param.thisObject, position, row));
                // The host must measure the final grouped geometry, including a new zero-size holder.
                int size=(Integer)access.count.invoke(param.thisObject);
                Message current=access.at(param.thisObject,position,size);
                if (recallMotion && current != null) BOUND.put(row, new BoundBubble(param.thisObject, position, current));
                ChatSendMotion.clearIfReused(row, current == null ? 0 : current.id);
                Message previous=access.at(param.thisObject,position-1,size);
                Message next=access.at(param.thisObject,position+1,size);
                View avatar=findAvatar(row);
                boolean hasAvatar=avatar instanceof ImageView&&avatar.getVisibility()==View.VISIBLE;
                boolean joinsPrevious=hasAvatar&&previous!=null&&previous.continuesWith(current)&&!hasTimeLabel(row);
                boolean joinsNext=hasAvatar&&current!=null&&current.continuesWith(next);
                if(hasAvatar)setHidden(avatar,grouping&&joinsNext);
                ChatMessageGrouping.apply(row,joinsPrevious,joinsNext,hasAvatar&&HIDDEN.containsKey(avatar));
            }
        });
        XposedBridge.hookMethod(rows.getDeclaredMethod("onViewDetachedFromWindow", holder), restoreRow);
        XposedBridge.hookMethod(rows.getDeclaredMethod("onViewRecycled", holder), new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                if (!wrapper.isInstance(param.thisObject)) return;
                View row = (View) access.itemView.get(param.args[0]);
                BOUND.remove(row);
                ChatSendMotion.clearIfReused(row, 0);
                RecallBadge.clear(row);
                ChatMessageDirection.clear(row);
                bindingRevision++;
                restoreAvatar(row);
            }
        });
        XposedBridge.hookMethod(recycler.getDeclaredMethod("setAdapter", adapter), new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable()) return;
                ViewGroup list = (ViewGroup) param.thisObject;
                ChatRecallParticles.cancelFor(list);
                bindingRevision++;
                WeakReference<Watch> saved=WATCHED.get(list);
                if(saved==null||saved.get()==null){
                    Watch watch=new Watch(list,access);WATCHED.put(list,new WeakReference<>(watch));watch.start();
                }
            }
        });
        XposedBridge.hookMethod(recycler.getSuperclass().getDeclaredMethod("onMeasure",int.class,int.class),new XC_MethodHook(){
            @Override protected void beforeHookedMethod(MethodHookParam param){
                if(!(param.thisObject instanceof ViewGroup))return;
                WeakReference<Watch> saved=WATCHED.get((ViewGroup)param.thisObject);
                Watch watch=saved==null?null:saved.get();
                if(watch!=null){
                    watch.layoutDirty = true;
                    if (needsRowLayout()) watch.scan(false, true);
                }
            }
        });
    }

    // 8.0.76 builds the outgoing recall notice here, after the server response and
    // before notifying storage. The recycler can discard the old holder before measure.
    private static void hookRecallNotice(ClassLoader loader, Access access) {
        try {
            Method write = Class.forName("com.tencent.mm.modelsimple.d1", false, loader)
                    .getDeclaredMethod("J", String.class, String.class, access.message, String.class);
            if (!java.lang.reflect.Modifier.isStatic(write.getModifiers()) || write.getReturnType() != void.class) return;
            Handler main = new Handler(Looper.getMainLooper());
            XposedBridge.hookMethod(write, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    if (!recallMotion || param.hasThrowable()) return;
                    Object message = param.args[2];
                    if (!access.message.isInstance(message)) return;
                    int kind = access.type.getInt(message) & 0xffff;
                    if (kind != 10000 && kind != 10002) return;
                    long id = access.msgId.getLong(message);
                    String room = (String) access.talker.get(message);
                    if (id <= 0 || room == null || room.isEmpty()) return;
                    // Never retain the message, its original text, or the host's XML.
                    if (Looper.myLooper() == Looper.getMainLooper()) recallVisible(room, id, false);
                    else main.post(() -> recallVisible(room, id, false));
                }
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // Other versions still have the row replacement path.
            return;
        }
        // Record the visible message before the host clears the image drawable or
        // replaces the holder. Only a matching recall confirmation can play it.
        try {
            Method request = Class.forName("com.tencent.mm.ui.chatting.component.dk", false, loader)
                    .getDeclaredMethod("l0", access.message, String.class, boolean.class, boolean.class);
            if (request.getReturnType() != void.class) return;
            XposedBridge.hookMethod(request, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    if (!recallMotion || Looper.myLooper() != Looper.getMainLooper()) return;
                    Object message = param.args[0];
                    if (!access.message.isInstance(message) || access.isSend.getInt(message) != 1) return;
                    int kind = access.type.getInt(message) & 0xffff;
                    if (kind != 1 && !recallMedia(kind)) return;
                    long id = access.msgId.getLong(message);
                    String room = (String) access.talker.get(message);
                    if (id > 0 && room != null && !room.isEmpty()) recallVisible(room, id, true);
                }
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // Capture on confirmation if this host lacks the early action.
        }
    }

    private static void recallVisible(String room, long id, boolean prepare) {
        if (!recallMotion) return;
        boolean played = !prepare && ChatRecallParticles.playPrepared(room, id);
        for (var reference : WATCHED.values()) {
            Watch watch = reference.get();
            if (watch == null || !watch.list.isAttachedToWindow() || !watch.list.isShown()) continue;
            try {
                Access access = watch.access;
                Object adapter = access.adapter.invoke(watch.list);
                if (!access.wrapper.isInstance(adapter)) continue;
                int size = (Integer) access.count.invoke(adapter);
                for (int i = 0; i < watch.list.getChildCount(); i++) {
                    View row = watch.list.getChildAt(i);
                    BoundBubble bound = BOUND.get(row);
                    int kind;
                    if (bound != null) {
                        if (!bound.matches(adapter, id, room)) continue;
                        kind = bound.kind;
                    } else {
                        // The setting can become active after an existing row was bound.
                        int position = access.position(row);
                        if (position < 0 || position >= size) continue;
                        Object value = access.item.invoke(adapter, position);
                        if (!access.message.isInstance(value) || access.msgId.getLong(value) != id
                                || !room.equals(access.talker.get(value))) continue;
                        kind = access.type.getInt(value) & 0xffff;
                        if (!hasSenderAvatar(kind)) continue;
                    }
                    if (prepare) {
                        View bubble = recallMedia(kind) ? ChatMessageCards.recallPixels(row, kind) : sendBubble(row, kind);
                        if (bubble != null) ChatRecallParticles.prepare(watch.list, bubble, room, id);
                    } else {
                        BOUND.remove(row);
                        if (!played) disintegrate(row, id, kind);
                    }
                    break;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
    }

    private static boolean needsRowLayout() {
        return grouping || bottomAlign || ChatMessageCards.enabled() || ChatMessageGrouping.enabled();
    }

    static void refresh() {
        bindingRevision++;
        ChatMessageGrouping.refresh();
        sendMotion = WexStore.INSTANCE.getBool(KEY_SEND_MOTION, true);
        recallMotion = WexStore.INSTANCE.getBool(KEY_RECALL_MOTION, true);
        if (!recallMotion) {
            BOUND.clear();
            ChatRecallParticles.cancelAll();
        }
        grouping = WexStore.INSTANCE.getBool(KEY_GROUPING, true);
        bottomAlign = WexStore.INSTANCE.getBool(KEY_BOTTOM_ALIGN, true);
        for (ViewGroup list : WATCHED.keySet()) {
            if (!sendMotion) {
                WeakReference<Watch> reference = WATCHED.get(list);
                Watch watch = reference == null ? null : reference.get();
                if (watch != null) {
                    watch.observedAdapter = null;
                    watch.pendingSend = null;
                }
                for (int i = 0; i < list.getChildCount(); i++) ChatSendMotion.clearIfReused(list.getChildAt(i), 0);
            }
            if (!needsRowLayout()) restoreRows(list);
            else if (list.isAttachedToWindow()) list.postInvalidateOnAnimation();
        }
    }

    // Retain identity only. A recycled row must never supply pixels for a different message.
    private static final class BoundBubble {
        final WeakReference<Object> adapter;
        final int position, kind;
        final long id;
        final String conversation;

        BoundBubble(Object adapter, int position, Message message) {
            this.adapter = new WeakReference<>(adapter);
            this.position = position;
            kind = message.kind;
            id = message.id;
            conversation = message.conversation;
        }

        boolean matches(Object owner, long messageId, String room) {
            return adapter.get() == owner && id == messageId && conversation.equals(room);
        }
    }

    private static final class Access {
        final Method adapter, item, count, holderFor, position;
        final Field itemView, talker, isSend, type, msgId, time, from, content;
        final Class<?> wrapper, message;

        Access(Class<?> recycler, Class<?> wrapper, Class<?> holder, Class<?> message) throws ReflectiveOperationException {
            this.wrapper = wrapper;
            this.message = message;
            adapter = recycler.getMethod("getAdapter");
            item = wrapper.getMethod("getItem", int.class);
            count = wrapper.getMethod("getItemCount");
            holderFor = recycler.getSuperclass().getMethod("x0", View.class);
            position = holder.getMethod("getAdapterPosition");
            itemView = holder.getField("itemView");
            talker = messageField(message, "field_talker");
            isSend = messageField(message, "field_isSend");
            type = messageField(message, "field_type");
            msgId = messageField(message, "field_msgId");
            time = messageField(message, "field_createTime");
            from = messageField(message, "field_fromUsername");
            content = messageField(message, "field_content");
        }

        int position(View row) throws ReflectiveOperationException {
            Object holder = holderFor.invoke(null, row);
            return holder == null ? -1 : (Integer) position.invoke(holder);
        }

        boolean outgoing(Object adapter, int index, View row) throws ReflectiveOperationException {
            if (index < 0 || index >= (Integer) count.invoke(adapter)) return false;
            Object value = item.invoke(adapter, index);
            if (!message.isInstance(value)) return false;
            if (isSend.getInt(value) == 1) return true;
            if (RecallBadge.enabled) RecallBadge.bind(row, (String) talker.get(value), msgId.getLong(value));
            return false;
        }

        // A type change can replace the entire holder. Inspect the old slot before the
        // host resets the view, including full refreshes with NO_POSITION holders.
        void checkRecall(Object adapter, View row) {
            if (!recallMotion) return;
            BoundBubble old = BOUND.get(row);
            if (old == null || old.adapter.get() != adapter || !row.isShown() || !row.isAttachedToWindow()) return;
            try {
                if (old.position >= (Integer) count.invoke(adapter)) return;
                Object value = item.invoke(adapter, old.position);
                if (message.isInstance(value) && isRecall(value, type.getInt(value))
                        && old.matches(adapter, msgId.getLong(value), (String) talker.get(value))) {
                    BOUND.remove(row);
                    if (!ChatRecallParticles.playPrepared(old.conversation, old.id)) disintegrate(row, old.id, old.kind);
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }

        boolean isRecall(Object value, int rawType) throws IllegalAccessException {
            int kind = rawType & 0xffff;
            if (kind != 10000 && kind != 10002) return false;
            // These are the structured/folded recall replacements written by d1.J and e01.u.
            // Only a matching, previously bound ordinary message can trigger the effect.
            if (rawType == 0x11002712 || rawType == 0x10002712) return true;
            String notice = (String) content.get(value);
            return notice != null && (notice.contains("撤回了") || notice.contains("收回了")
                    || notice.contains("<invokeMessage>") || notice.contains("type=\"invokeMessage\"")
                    || notice.contains("revokemsg") || notice.contains("recalled a message")
                    || notice.contains("recalled the message"));
        }

        Message at(Object adapter, int index, int size) throws ReflectiveOperationException {
            if (index < 0 || index >= size) return null;
            Object value = item.invoke(adapter, index);
            if (!message.isInstance(value)) return null;
            long id = msgId.getLong(value);
            if (id <= 0) return null;
            int direction = isSend.getInt(value);
            String conversation = (String) talker.get(value);
            int rawType = type.getInt(value);
            int kind = rawType & 0xffff;
            // Measurement can see the replacement before RecyclerView detaches the old row.
            if (recallMotion && !BOUND.isEmpty() && isRecall(value, rawType)) {
                View old = null;
                for (var entry : BOUND.entrySet()) {
                    if (entry.getValue().matches(adapter, id, conversation)) {
                        old = entry.getKey();
                        break;
                    }
                }
                if (old != null) {
                    BoundBubble before = BOUND.remove(old);
                    if (!ChatRecallParticles.playPrepared(conversation, id)) disintegrate(old, id, before.kind);
                }
            }
            if (conversation == null || conversation.isEmpty() || (direction != 0 && direction != 1)
                    || !hasSenderAvatar(kind)) return null;
            String sender = direction == 1 ? "" : conversation;
            if (direction == 0 && conversation.endsWith("chatroom")) {
                sender = groupSender(conversation, (String) from.get(value), (String) content.get(value));
                // A media row can lack a group sender prefix. Its room and local ID
                // still identify the recall, but never join it to a neighbouring sender.
                if (sender == null && !recallMedia(kind)) return null;
            }
            return new Message(conversation, sender, id, time.getLong(value), kind);
        }
    }

    private static Field messageField(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }

    static String groupSender(String room, String from, String content) {
        if (from != null && !from.isEmpty() && !room.equals(from)) return from;
        int end = content == null ? -1 : content.indexOf(":\n");
        if (end <= 0 || end > 128) return null;
        String sender = content.substring(0, end);
        for (int i = 0; i < sender.length(); i++) {
            char c = sender.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-' && c != '@' && c != '.') return null;
        }
        return room.equals(sender) ? null : sender;
    }

    private static boolean hasSenderAvatar(int type) {
        switch (type & 0xffff) {
            case 1: case 3: case 34: case 42: case 43: case 47: case 48: case 49:
            case 62: case 66:
                return true;
            default:
                return false;
        }
    }

    static final class Message {
        final String conversation, sender;
        final long id, time;
        final boolean media;
        final int kind;

        Message(String conversation, String sender, long id, long time, int kind) {
            this.conversation = conversation;
            this.sender = sender;
            this.id = id;
            this.time = time;
            this.kind = kind;
            media = kind == 3 || kind == 43 || kind == 47 || kind == 62;
        }

        boolean continuesWith(Message next) {
            return next != null && time > 0 && next.time >= time && next.time - time < 5 * 60_000L
                    && conversation.equals(next.conversation) && sender != null && sender.equals(next.sender);
        }
    }

    private static boolean recallMedia(int kind) { return kind == 3 || kind == 47; }

    private static void disintegrate(View row, long id, int kind) {
        try {
            View bubble;
            if (recallMedia(kind)) {
                bubble = ChatMessageCards.recallPixels(row, kind);
            } else {
                bubble = ChatMessageCards.bubbleFor(row);
                if (bubble == null) bubble = ChatMessageCards.nativeSurface(row);
                if (bubble == null) bubble = sendBubble(row, 1);
            }
            if (bubble != null && row.getParent() instanceof View list) {
                ChatSendMotion.clearIfReused(row, 0);
                ChatRecallParticles.play(list, bubble, id);
            }
        } catch (RuntimeException ignored) { }
    }

    private static View sendBubble(View row, int kind) {
        if (kind != 1 && kind != 49) return null;
        View text = findTextBubble(row, 0);
        if (text != null || kind != 1) return text;
        for (int id : BUBBLE_IDS) {
            View bubble = row.findViewById(id);
            if (bubble != null && bubble.isShown() && bubble.getWidth() > 0 && bubble.getHeight() > 0) return bubble;
        }
        return null;
    }

    private static View findTextBubble(View view, int depth) {
        if (depth > 10 || view.getId() == AVATAR_SLOT || view.getId() == AVATAR || view.getId() == TIME_LABEL
                || view.getVisibility() != View.VISIBLE) return null;
        if (view.getClass().getName().equals("com.tencent.mm.ui.widget.MMNeat7extView")
                && view.getWidth() > 0 && view.getHeight() > 0) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = findTextBubble(group.getChildAt(i), depth + 1);
                if (child != null) return child;
            }
        }
        return null;
    }

    private static void setHidden(View avatar, boolean hide) {
        if (hide) {
            if (avatar.getVisibility() == View.VISIBLE) {
                HIDDEN.put(avatar, true);
                avatar.setVisibility(View.INVISIBLE);
            }
        } else if (HIDDEN.remove(avatar) != null && avatar.getVisibility() == View.INVISIBLE) {
            avatar.setVisibility(View.VISIBLE);
        }
    }

    private static boolean hasTimeLabel(View row){
        View label=row.findViewById(TIME_LABEL);
        return label instanceof TextView&&label.getVisibility()==View.VISIBLE&&((TextView)label).getText().length()>0;
    }

    private static void restoreAvatar(View row) {
        ChatMessageGrouping.restore(row);
        ChatMessageCards.restore(row);
        View avatar = findAvatar(row);
        if (avatar instanceof ImageView) {
            setHidden(avatar, false);
            restoreAlignment(row);
        }
    }

    private static void restoreAlignment(View row) {
        View body = ChatMessageGrouping.body(row);
        if (body instanceof ViewGroup) clearOtherOffsets((ViewGroup) body, null, null);
    }

    private static void restoreRows(ViewGroup list) {
        for (int i = 0; i < list.getChildCount(); i++) restoreAvatar(list.getChildAt(i));
    }

    private static void alignAvatar(View row, View avatar, boolean media) {
        View body = ChatMessageGrouping.body(row);
        if (!(body instanceof ViewGroup)) return;
        ViewGroup message = (ViewGroup) body;
        View slot = message.findViewById(AVATAR_SLOT);
        if (avatar.getVisibility() != View.VISIBLE || slot == null || avatar.getParent() != slot
                || slot.getParent() != message || slot.getHeight() <= 0) {
            clearOtherOffsets(message, null, null);
            return;
        }

        View content = ChatMessageCards.nativeColumn(row,message);
        boolean nativeColumn = content != null;
        for (int i = 0; !nativeColumn && i < message.getChildCount(); i++) {
            View child = message.getChildAt(i);
            if (child == slot || child.getVisibility() != View.VISIBLE || child.getHeight() <= 0) continue;
            // Unrecognized layouts can have multiple independent content columns.
            if (content != null) { clearOtherOffsets(message, null, null); return; }
            content = child;
        }
        if (content == null) { clearOtherOffsets(message, null, null); return; }

        View bubble = ChatMessageCards.bubbleFor(row);
        if(bubble==null&&nativeColumn)bubble=ChatMessageCards.nativeSurface(row);
        boolean styled = bubble != null;
        if (!styled) bubble = content;
        for (int id : BUBBLE_IDS) {
            if (styled) break;
            View candidate = content.findViewById(id);
            if (candidate != null && candidate.isShown() && candidate.getHeight() > 0) {
                bubble = candidate;
                break;
            }
        }
        clearOtherOffsets(message, slot, content);
        float slotTop = slot.getTop() + baseTranslation(slot);
        // The host's 52dp touch slot contains a 40dp avatar with 6dp padding.
        // Align the visible image, retaining the full touch/overlay slot.
        float avatarBottom = slotTop + avatar.getBottom() - avatar.getPaddingBottom()
                + avatar.getTranslationY() - slot.getScrollY();
        float bubbleBottom = bottomIn(bubble, message);
        float difference = bubbleBottom - avatarBottom;
        float slotMin = -slotTop;
        float slotMax = message.getHeight() - slotTop - slot.getHeight();
        if (slotMin > slotMax) { clearOtherOffsets(message, null, null); return; }

        // For a very short bubble the avatar already fills the body height. Use the bubble's
        // existing bottom gap to meet it without shifting the avatar into the timestamp.
        float contentBottom = Math.max(bubbleBottom, content.getBottom() + baseTranslation(content));
        // Media placeholders can grow after decoding. Move only their avatar.
        float contentShift = media ? 0f : Math.min(Math.max(0f, slotMin - difference),
                Math.max(0f, message.getHeight() - contentBottom));
        offset(content, contentShift);
        offset(slot, Math.max(slotMin, Math.min(slotMax, difference + contentShift)));
    }

    private static float bottomIn(View child, ViewGroup ancestor) {
        float bottom = child.getHeight();
        for (View view = child; view != ancestor; view = (View) view.getParent()) {
            bottom += view.getTop() + baseTranslation(view);
            if (view.getParent() != ancestor) bottom -= ((View) view.getParent()).getScrollY();
        }
        return bottom;
    }

    private static void clearOtherOffsets(ViewGroup body, View slot, View content) {
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            if (child != slot && child != content) offset(child, 0f);
        }
    }

    private static float baseTranslation(View view) {
        float current = view.getTranslationY();
        VerticalOffset saved = OFFSETS.get(view);
        return saved != null && current == saved.written ? saved.original : current;
    }

    private static void offset(View view, float delta) {
        float base = baseTranslation(view);
        float target = base + delta;
        if (delta == 0f) OFFSETS.remove(view);
        else if (view.getTranslationY() != target) OFFSETS.put(view, new VerticalOffset(base, target));
        if (view.getTranslationY() != target) view.setTranslationY(target);
    }

    private static final class VerticalOffset {
        final float original, written;

        VerticalOffset(float original, float written) { this.original = original; this.written = written; }
    }

    private static final class Watch implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        final ViewGroup list;
        final Access access;
        final android.util.SparseArray<View> visibleRows = new android.util.SparseArray<>();
        final android.util.SparseArray<Message> messages = new android.util.SparseArray<>();
        ViewTreeObserver observer;
        boolean warned;
        boolean layoutDirty = true;
        long lastBindingRevision;
        Object observedAdapter;
        ChatSendMotion pendingSend;
        long newestId;
        String conversation;
        long openedAt;
        final ArrayList<View> drawnRows = new ArrayList<>();

        Watch(ViewGroup list, Access access) { this.list = list; this.access = access; }

        void start() {
            list.addOnAttachStateChangeListener(this);
            if (list.isAttachedToWindow()) onViewAttachedToWindow(list);
        }

        @Override public void onViewAttachedToWindow(View view) {
            openedAt = System.currentTimeMillis();
            observer = view.getViewTreeObserver();
            layoutDirty = true;
            observer.addOnGlobalLayoutListener(this);
            observer.addOnPreDrawListener(this);
        }

        @Override public void onViewDetachedFromWindow(View view) {
            if (observer != null && observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(this);
                observer.removeOnPreDrawListener(this);
            }
            drawnRows.clear();
            observedAdapter = null;
            pendingSend = null;
            for (int i = 0; i < list.getChildCount(); i++) ChatSendMotion.clearIfReused(list.getChildAt(i), 0);
            observer = null;
            restoreRows(list);
        }

        @Override public void onGlobalLayout() { layoutDirty = true; }

        private boolean sameRows() {
            if (drawnRows.size() != list.getChildCount()) return false;
            for (int i = 0; i < drawnRows.size(); i++) {
                if (drawnRows.get(i) != list.getChildAt(i)) return false;
            }
            return true;
        }

        @Override public boolean onPreDraw() {
            if (SwipeQuote.suppressMessageLayout()) return true;
            boolean layout = needsRowLayout();
            if (!layout && !sendMotion) return true;
            if (!layoutDirty && lastBindingRevision == bindingRevision && (!layout || sameRows())) {
                checkSentRow();
                for (int i = 0; i < drawnRows.size(); i++) ChatMessageCards.updateBackdrop(drawnRows.get(i));
                return true;
            }
            layoutDirty = false;
            lastBindingRevision = bindingRevision;
            drawnRows.clear();
            if (layout) {
                for (int i = 0; i < list.getChildCount(); i++) drawnRows.add(list.getChildAt(i));
            }
            // A late host payload may require layout again. Do not show the intermediate geometry.
            boolean changed = scan(true, layout);
            if (changed) layoutDirty = true;
            else checkSentRow();
            return !changed;
        }

        private void checkSentRow() {
            if (pendingSend != null && !pendingSend.checkTail(list)) pendingSend = null;
        }

        boolean scan(boolean draw, boolean layout) {
            try {
                Object adapter = access.adapter.invoke(list);
                if (!access.wrapper.isInstance(adapter)) {
                    if (layout) restoreRows(list);
                    return false;
                }
                int size = (Integer) access.count.invoke(adapter);
                boolean changed = layout && update(adapter, size, draw);
                if (draw && !changed && sendMotion) animateAppends(adapter, size, layout);
                return changed;
            } catch (ReflectiveOperationException | RuntimeException error) {
                if (layout) restoreRows(list);
                if (!warned) XposedBridge.log("WEX: 连续消息头像读取失败 " + error.getClass().getSimpleName());
                warned = true;
            } finally {
                visibleRows.clear();
                messages.clear();
            }
            return false;
        }

        private boolean update(Object adapter, int size, boolean draw) throws ReflectiveOperationException {
            boolean layoutChanged=false;
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                int position = access.position(row);
                if (position < 0 || position >= size) {
                    // A full adapter refresh invalidates positions before the old rows are scrapped.
                    access.checkRecall(adapter, row);
                    restoreAvatar(row);
                }
                else visibleRows.put(position, row);
            }
            int lastPosition = -2;
            boolean lastNext = false;
            for (int i = 0; i < visibleRows.size(); i++) {
                int position = visibleRows.keyAt(i);
                View row = visibleRows.valueAt(i);
                View avatar = findAvatar(row);
                boolean hasAvatar=avatar instanceof ImageView && (avatar.getVisibility()==View.VISIBLE || HIDDEN.containsKey(avatar));
                boolean next=hasAvatar && continuesWithNext(adapter,position,size);
                // Adjacent visible rows share the same time-label and sender boundary.
                boolean previous = hasAvatar && (position == lastPosition + 1
                        ? lastNext : continuesWithNext(adapter, position - 1, size));
                lastPosition = hasAvatar ? position : -2;
                lastNext = next;
                if(hasAvatar)setHidden(avatar,grouping && next);
                boolean rowChanged=ChatMessageGrouping.apply(row,previous,next,hasAvatar && HIDDEN.containsKey(avatar));
                layoutChanged|=rowChanged;
                if(!draw||rowChanged)continue;
                layoutChanged |= ChatMessageCards.apply(row);
                if (!hasAvatar) continue;
                if (bottomAlign) {
                    Message current = messageAt(adapter, position, size);
                    alignAvatar(row, avatar, current != null && current.media);
                }
                else restoreAlignment(row);
            }
            return layoutChanged;
        }

        // Observe the adapter tail only after the host has settled its row geometry.
        // A status rebind or a page of older history must never replay a send.
        private void animateAppends(Object adapter, int size, boolean rowsIndexed) throws ReflectiveOperationException {
            // During history scrolling neither end can contain a send candidate.
            if (rowsIndexed && adapter == observedAdapter && (visibleRows.size() == 0 ||
                    (visibleRows.keyAt(0) >= ChatSendMotion.TAIL_WINDOW &&
                     visibleRows.keyAt(visibleRows.size() - 1) < size - ChatSendMotion.TAIL_WINDOW))) {
                pendingSend = null;
                return;
            }
            boolean reverse;
            try {
                reverse = ChatTailSpacer.reverse(list);
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                // Keep forward sends working on hosts without the known layout-manager field.
                reverse = false;
            }
            int tail = reverse ? 0 : size - 1;
            int step = reverse ? -1 : 1;
            if (!rowsIndexed) {
                // LinearLayoutManager keeps attached children in adapter order even in reverse.
                int count = list.getChildCount();
                for (int i = 0; i < Math.min(count, ChatSendMotion.TAIL_WINDOW); i++) {
                    View row = list.getChildAt(reverse ? i : count - 1 - i);
                    int position = access.position(row);
                    if (position >= 0 && position < size) visibleRows.put(position, row);
                }
            }
            if (pendingSend != null && !pendingSend.targets(visibleRows.get(tail))) pendingSend = null;
            boolean initial = observedAdapter != adapter;
            if (initial) {
                observedAdapter = adapter;
                newestId = 0;
                conversation = null;
            }
            long now = System.currentTimeMillis();
            // Visit older candidates first so newestId does not suppress a batch of reverse sends.
            for (int offset = Math.min(size, ChatSendMotion.TAIL_WINDOW) - 1; offset >= 0; offset--) {
                int position = tail - step * offset;
                View row = visibleRows.get(position);
                if (row == null) continue;
                Message message = messageAt(adapter, position, size);
                if (message == null) continue;
                if (!message.conversation.equals(conversation)) {
                    if (conversation != null) initial = true;
                    conversation = message.conversation;
                    newestId = 0;
                }
                if (message.id <= newestId) continue;
                newestId = message.id;
                if (initial || !"".equals(message.sender) || message.time < openedAt || Math.abs(now - message.time) > 3500) continue;
                if (row.isShown()) {
                    ChatSendMotion motion = ChatSendMotion.play(row, message.id, sendBubble(row, message.kind));
                    if (position == tail) pendingSend = motion;
                }
            }
        }

        private boolean continuesWithNext(Object adapter, int position, int size) throws ReflectiveOperationException {
            Message current = messageAt(adapter, position, size);
            if (current == null) return false;
            View nextRow = visibleRows.get(position + 1);
            if (nextRow != null) {
                View nextAvatar = findAvatar(nextRow);
                if (hasTimeLabel(nextRow)) return false;
                if (!(nextAvatar instanceof ImageView)
                        || (nextAvatar.getVisibility() != View.VISIBLE && !HIDDEN.containsKey(nextAvatar))) return false;
            }
            return current.continuesWith(messageAt(adapter, position + 1, size));
        }

        private Message messageAt(Object adapter, int index, int size) throws ReflectiveOperationException {
            int cached = messages.indexOfKey(index);
            if (cached >= 0) return messages.valueAt(cached);
            Message message = access.at(adapter, index, size);
            messages.put(index, message);
            return message;
        }

    }
}
