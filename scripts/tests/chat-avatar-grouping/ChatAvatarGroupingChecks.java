package dev.weliquid.feature;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.recyclerview.widget.k3;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.pluginsdk.ui.tools.r0;
import com.tencent.mm.storage.e9;
import dev.weliquid.WexStore;
import java.util.List;

public final class ChatAvatarGroupingChecks {
    private static final String ROOM = "group@chatroom";
    private static int checks;
    private static int avatarReads;

    private static final class Row extends ViewGroup {
        final ImageView avatar;
        final TextView time;
        final k3 holder;
        final ViewGroup body, slot, content;
        final View bubble;

        Row(Context context, int position) {
            super(context);
            avatar = new ImageView(context) {
                @Override public int getVisibility() { avatarReads++; return super.getVisibility(); }
            };
            avatar.setId(0x7f090f40);
            time = new TextView(context);
            time.setId(0x7f091092);
            time.setVisibility(View.GONE);
            addView(time);
            body = new ViewGroup(context);
            body.setId(0x7f090f58);
            addView(body);
            content = new ViewGroup(context);
            slot = new ViewGroup(context);
            slot.setId(0x7f090f43);
            body.addView(content);
            body.addView(slot);
            bubble = new View(context);
            bubble.setId(0x7f090f5b);
            content.addView(bubble);
            slot.addView(avatar);
            holder = new k3(this, position);
            setTag(holder);
        }

        boolean hidden() { return avatar.getVisibility() == View.INVISIBLE; }

        void size(int bubbleHeight, int rowHeight, int bubbleId) {
            body.layout(0, 60, 360, 60 + rowHeight);
            slot.layout(312, 0, 360, 48);
            avatar.layout(0, 0, 48, 48);
            content.layout(80, 5, 312, 5 + bubbleHeight);
            bubble.layout(0, 0, 232, bubbleHeight);
            bubble.setId(bubbleId);
        }

        boolean aligned() {
            return slot.getTranslationY() + avatar.getBottom() - avatar.getPaddingBottom()
                    == content.getTop() + content.getTranslationY() + bubble.getBottom();
        }
    }

    public static void main(String[] args) throws Throwable {
        ChatAvatarGrouping.init(ChatAvatarGroupingChecks.class.getClassLoader());
        sendMotion();
        sendingMeasuresFinalGeometry();
        mediaPlaceholderAlignment();
        nativeVoiceGeometry();
        nativeStickerGeometry();
        groupShapesAndSpacing();
        paddedAvatarAlignment();
        fallbackAvatarVisibility();
        Context context = new Context();
        ChattingRecyclerView list = new ChattingRecyclerView(context);
        r0 adapter = new r0();
        adapter.items.addAll(List.of(new Object(), group(1, 100, "a", ""), group(3, 200, "", "a:\nimage"),
                group(1, 300, "b", ""), group(10000, 350, "b", ""), group(1, 400, "b", "")));
        Row first = new Row(context, 1), second = new Row(context, 2), third = new Row(context, 3);
        first.size(100, 120, 0x7f090f5b);
        second.size(150, 170, 0x7f090f51);
        third.size(39, 49, 0x7f090f5b);
        list.addView(first);
        list.addView(second);
        list.addView(third);
        list.setAdapter(adapter);
        draw(list);
        check(first.hidden() && !second.hidden() && !third.hidden(), "mixed message types group, different members and system rows break groups");
        check(second.aligned() && second.slot.getTranslationY() == 107f && second.avatar.getTranslationY() == 0f,
                "tall media moves the whole avatar slot to the bubble bottom");
        check(third.aligned() && third.slot.getTranslationY() == 0f && third.content.getTranslationY() == 4f,
                "short text aligns within existing space, clear of the timestamp");
        second.time.setText("12:00");
        second.time.setVisibility(View.VISIBLE);
        draw(list);
        check(!first.hidden(), "host time label breaks a visible group");
        check(first.aligned(), "visible long text aligns and repeated layouts do not accumulate offsets");
        second.time.setVisibility(View.GONE);
        third.holder.position = 5;
        adapter.items.add(group(1, 500, "b", ""));
        draw(list);
        check(first.hidden() && third.hidden(), "previous last message updates when a newer message is offscreen");
        check(ChatMessageGrouping.position(third.bubble)==2,"new offscreen message turns the old last into a first edge without relying on attached neighbors");
        check(third.content.getTranslationY() == 0f, "an avatar hidden by grouping does not move its bubble");
        adapter.onViewRecycled(third.holder);
        check(!third.hidden(), "recycling restores avatar before host processes holder");
        adapter.y(first.holder, 5, List.of());
        check(first.hidden(), "rebinding applies the final grouped visibility before measurement");
        first.holder.position = 1;
        second.avatar.setVisibility(View.GONE);
        draw(list);
        check(!first.hidden() && second.avatar.getVisibility() == View.GONE, "host-hidden avatar is not restored or used as group tail");
        second.avatar.setVisibility(View.VISIBLE);

        adapter.items.set(1, new e9("contact", 1, 1, 100, "", ""));
        adapter.items.set(2, new e9("contact", 0, 1, 200, "", ""));
        draw(list);
        check(!first.hidden(), "private chat separates incoming and outgoing");
        adapter.items.set(2, new e9("contact", 1, 1, 300_100, "", ""));
        draw(list);
        check(!first.hidden(), "offscreen data can identify a long time gap");
        adapter.items.set(2, new e9("contact", 1, 1, 200, "", ""));
        draw(list);
        check(first.hidden() && !second.hidden(), "outgoing messages show one final avatar");
        adapter.y(second.holder, 2, List.of());
        check(second.slot.getTranslationY() == 0f, "rebind clears the old bubble's avatar offset");
        second.size(39, 49, 0x7f090f5b);
        draw(list);
        check(second.aligned() && second.content.getTranslationY() == 4f, "recycled long message aligns as short text");
        second.content.setTranslationY(1f);
        list.dispatchDetach();
        check(!first.hidden() && list.getViewTreeObserver().listeners.isEmpty(), "detach restores visibility and removes watcher");
        check(second.content.getTranslationY() == 1f, "detach preserves a newer host translation");

        list.dispatchAttach();
        draw(list);
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_GROUPING, false);
        ChatAvatarGrouping.refresh();
        draw(list);
        check(!first.hidden() && first.aligned() && second.aligned(), "grouping can be disabled while bottom alignment remains enabled");
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_GROUPING, true);
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_BOTTOM_ALIGN, false);
        ChatAvatarGrouping.refresh();
        draw(list);
        check(first.hidden() && second.content.getTranslationY() == 1f,
                "alignment can be disabled while grouping remains enabled");
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_GROUPING, false);
        ChatAvatarGrouping.refresh();
        draw(list);
        check(!first.hidden() && second.slot.getTranslationY() == 0f, "both switches off restore the host rows");
        adapter.y(first.holder, 1, List.of());
        check(ChatMessageDirection.isOutgoing(first.bubble), "binding retains self direction from the native message even with avatar switches off");
        adapter.items.set(2, group(1, 200, "another-member", ""));
        adapter.y(first.holder, 2, List.of());
        check(!ChatMessageDirection.isOutgoing(first.bubble), "the same holder bound to a group member becomes incoming");
        adapter.y(first.holder, 1, List.of());
        adapter.onViewRecycled(first.holder);
        check(!ChatMessageDirection.isOutgoing(first.bubble), "recycling clears the former sender before the holder is used again");
        list.dispatchDetach();
        tailMotion(true, false);
        WexStore.INSTANCE.putBool(ChatMessageGrouping.KEY_ENABLED, false);
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_IMAGES, false);
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_CARDS, false);
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_VOICE, false);
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_STICKERS, false);
        ChatMessageCards.refresh();
        ChatAvatarGrouping.refresh();
        tailMotion(true, true);
        tailMotion(false, true);
        System.out.println("PASS chat avatar grouping (" + checks + " checks)");
    }

    private static e9 group(int type, long time, String from, String text) {
        return new e9(ROOM, 0, type, time, from, text);
    }

    private static void fallbackAvatarVisibility() throws Throwable {
        Context context = new Context();
        ChattingRecyclerView list = new ChattingRecyclerView(context);
        r0 adapter = new r0();
        adapter.items.addAll(List.of(group(3, 100, "a", ""), group(1, 200, "a", "")));
        Row first = new Row(context, 0), second = new Row(context, 1);
        first.avatar.setId(0x7f090faa);
        first.size(100, 120, 0x7f090f51);
        second.size(40, 52, 0x7f090f5b);
        list.layout(0, 60, 360, 600);
        list.addView(first);
        list.addView(second);
        list.setAdapter(adapter);
        android.graphics.Rect bounds = new android.graphics.Rect();
        check(ChatAvatarGrouping.listAt(list, 30, 100, bounds) == list
                        && ChatAvatarGrouping.listAt(list, 30, 20, bounds) == null
                        && ChatAvatarGrouping.listAt(new View(context), 30, 100, bounds) == null,
                "swipe hit testing only visits the visible list in the current window");
        draw(list);
        check(first.hidden(), "a generated avatar ID in the touch slot still groups");
        second.time.setText("12:00");
        second.time.setVisibility(View.VISIBLE);
        draw(list);
        check(first.avatar.getVisibility() == View.VISIBLE && first.aligned(),
                "a time separator restores and aligns the fallback avatar");

        second.time.setVisibility(View.GONE);
        draw(list);
        check(first.hidden(), "removing the separator groups the fallback avatar again");
        first.avatar.layout(0, 0, 0, 0);
        adapter.onViewRecycled(first.holder);
        check(first.avatar.getVisibility() == View.VISIBLE, "recycling restores even a collapsed fallback avatar");

        ImageView thumbnail = new ImageView(context);
        thumbnail.layout(0, 0, 48, 48);
        first.content.addView(thumbnail);
        first.avatar.layout(0, 0, 48, 48);
        first.avatar.setVisibility(View.INVISIBLE);
        draw(list);
        check(thumbnail.getVisibility() == View.VISIBLE && ChatMessageGrouping.position(first.bubble) == 0,
                "a square body thumbnail cannot replace a host-hidden avatar");
        list.dispatchDetach();
        check(first.avatar.getVisibility() == View.INVISIBLE, "detach preserves host-hidden fallback avatars");
    }

    private static void mediaPlaceholderAlignment() throws Throwable {
        for (int type : new int[]{3, 43, 47, 62}) {
            Context context = new Context();
            ChattingRecyclerView list = new ChattingRecyclerView(context);
            r0 adapter = new r0();
            adapter.items.add(new e9("contact", 0, type, 100, "", ""));
            Row row = new Row(context, 0);
            row.size(20, 52, 0x7f090f5c);
            list.addView(row);
            list.setAdapter(adapter);
            draw(list);
            check(row.content.getTranslationY() == 0f, "media placeholder stays at host position for " + type);
            row.size(150, 170, 0x7f090f5c);
            draw(list);
            check(row.content.getTranslationY() == 0f && row.aligned(), "loaded media stays put and avatar aligns");
            list.dispatchDetach();
        }
    }
    private static Row unmeasuredRow(Context context,int position) {
        Row row=new Row(context,position);
        ViewGroup.MarginLayoutParams margin=new ViewGroup.MarginLayoutParams(-2,-2);
        margin.topMargin=margin.bottomMargin=6;
        row.content.setLayoutParams(margin);
        row.slot.setLayoutParams(new ViewGroup.LayoutParams(52,52));
        return row;
    }
    private static void nativeStickerGeometry() throws Throwable {
        for(boolean outgoing:new boolean[]{false,true})for(boolean mvvm:new boolean[]{false,true}){
            Context context=new Context();context.getResources().getDisplayMetrics().density=3f;
            ChattingRecyclerView list=new ChattingRecyclerView(context);r0 adapter=new r0();
            ViewGroup[] slots=new ViewGroup[2],columns=new ViewGroup[2];ImageView[] avatars=new ImageView[2];
            for(int i=0;i<2;i++){
                adapter.items.add(new e9("contact",outgoing?1:0,47,100+i*100,"",""));
                ViewGroup row=new ViewGroup(context),body=new ViewGroup(context),column=new ViewGroup(context);
                row.setTag(new k3(row,i));row.addView(body);body.layout(0,0,1200,500);
                ViewGroup slot=new ViewGroup(context);slot.setId(0x7f090f43);body.addView(slot);slots[i]=slot;
                slot.layout(0,0,156,156);slot.setLayoutParams(new ViewGroup.LayoutParams(156,156));
                ImageView avatar=new ImageView(context);avatar.setId(0x7f090f40);slot.addView(avatar);avatars[i]=avatar;
                avatar.layout(0,0,156,156);avatar.setPadding(18,18,18,18);
                columns[i]=column;column.setId(0x7f0910a4);body.addView(column);column.layout(174,18,774,470);
                ViewGroup.MarginLayoutParams gap=new ViewGroup.MarginLayoutParams(-2,-2);gap.topMargin=gap.bottomMargin=18;column.setLayoutParams(gap);
                ViewGroup runtime=mvvm?new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiView(context)
                        :outgoing?new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewTo(context)
                        :new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewFrom(context);
                ViewGroup entry=mvvm?new com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingEmojiMvvmView(context):runtime;
                entry.setId(0x7f090f5c);column.addView(entry);entry.layout(15,0,615,400);
                if(mvvm){entry.addView(runtime);runtime.layout(0,0,600,400);}
                ViewGroup.MarginLayoutParams margin=new ViewGroup.MarginLayoutParams(-2,-2);margin.leftMargin=margin.rightMargin=15;entry.setLayoutParams(margin);
                com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView pixels=new com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView(context);
                pixels.setId(0x7f091c52);runtime.addView(pixels);pixels.layout(0,0,600,400);
                TextView attribution=new TextView(context);attribution.layout(0,420,600,452);column.addView(attribution);
                list.addView(row);
            }
            list.setAdapter(adapter);draw(list);
            check(!list.getViewTreeObserver().lastPreDrawResult,
                    "sticker inset correction skips the stale layout before first display");
            draw(list);
            check(list.getViewTreeObserver().lastPreDrawResult,
                    "sticker draws after one layout with its final inset");
            check(avatars[0].getVisibility()==View.INVISIBLE&&avatars[1].getVisibility()==View.VISIBLE,
                    "consecutive native sticker messages retain only the tail avatar");
            check(slots[0].getLayoutParams().height==0&&slots[1].getLayoutParams().height==156,
                    "sticker avatar slots use final grouped geometry");
            check(((ViewGroup.MarginLayoutParams)columns[0].getLayoutParams()).bottomMargin==6
                    &&((ViewGroup.MarginLayoutParams)columns[1].getLayoutParams()).topMargin==6,
                    "sticker rows without standard message body IDs participate in compact spacing");
            check(slots[1].getTranslationY()==280f&&columns[1].getTranslationY()==0f,
                    "sticker tail aligns to the artwork surface, above its attribution footer");
            draw(list);check(slots[1].getTranslationY()==280f,"sticker avatar alignment does not accumulate");
            list.dispatchDetach();
            check(slots[1].getTranslationY()==0f&&slots[0].getLayoutParams().height==156
                    &&((ViewGroup.MarginLayoutParams)columns[1].getLayoutParams()).topMargin==18,
                    "sticker row detachment restores avatar and spacing");
        }
    }
    private static void nativeVoiceGeometry() throws Throwable {
        for(boolean outgoing:new boolean[]{false,true}){
            Context context=new Context();context.getResources().getDisplayMetrics().density=3f;
            ChattingRecyclerView list=new ChattingRecyclerView(context);r0 adapter=new r0();
            ViewGroup[] slots=new ViewGroup[2],columns=new ViewGroup[2],shells=new ViewGroup[2];
            ImageView[] avatars=new ImageView[2];
            for(int i=0;i<2;i++){
                adapter.items.add(new e9("contact",outgoing?1:0,34,100+i*100,"",""));
                ViewGroup row=new ViewGroup(context),body=new ViewGroup(context),wrapper=new ViewGroup(context);
                row.addView(body);body.layout(0,0,1200,160);row.setTag(new k3(row,i));
                ViewGroup slot=new ViewGroup(context);slot.setId(0x7f090f43);body.addView(slot);slots[i]=slot;
                slot.setLayoutParams(new ViewGroup.LayoutParams(156,156));slot.layout(0,0,156,156);
                ImageView avatar=new ImageView(context);avatar.setId(0x7f090f40);slot.addView(avatar);avatars[i]=avatar;
                avatar.layout(0,0,156,156);avatar.setPadding(18,18,18,18);
                wrapper.setId(0x7f0910b4);ViewGroup column=outgoing?wrapper:new ViewGroup(context);columns[i]=column;
                body.addView(column);column.layout(174,18,474,140);
                if(column!=wrapper){column.addView(wrapper);wrapper.layout(0,0,300,122);}
                ViewGroup.MarginLayoutParams margin=new ViewGroup.MarginLayoutParams(-2,-2);margin.topMargin=margin.bottomMargin=18;column.setLayoutParams(margin);
                ViewGroup shell=new ViewGroup(context);shell.setId(0x7f0910b3);wrapper.addView(shell);shell.layout(0,0,300,122);shells[i]=shell;
                TextView idle=new TextView(context),duration=new TextView(context);idle.setId(0x7f0910b2);duration.setId(0x7f090f5b);
                shell.addView(idle);shell.addView(duration);idle.layout(0,0,300,122);duration.layout(30,40,90,80);
                com.tencent.mm.ui.base.AnimImageView playing=new com.tencent.mm.ui.base.AnimImageView(context);playing.setId(0x7f0910ac);shell.addView(playing);playing.setVisibility(View.GONE);
                // xe has a username, errors and transcript siblings alongside the voice wrapper.
                TextView user=new TextView(context);user.layout(0,0,100,30);body.addView(user);
                ViewGroup transcript=new ViewGroup(context);transcript.layout(0,160,300,250);body.addView(transcript);
                list.addView(row);
            }
            list.setAdapter(adapter);draw(list);
            check(avatars[0].getVisibility()==View.INVISIBLE&&avatars[1].getVisibility()==View.VISIBLE,
                    "native voice layouts group avatars in both directions");
            check(slots[0].getLayoutParams().height==0&&slots[1].getLayoutParams().height==156,
                    "voice grouping contracts only the repeated avatar slot");
            check(((ViewGroup.MarginLayoutParams)columns[0].getLayoutParams()).bottomMargin==6
                    &&((ViewGroup.MarginLayoutParams)columns[1].getLayoutParams()).topMargin==6,
                    "voice spacing uses the validated content column with visible side labels present");
            check(slots[1].getTranslationY()==2f&&columns[1].getTranslationY()==0f,
                    "voice tail avatar aligns to the voice shell bottom instead of the duration text");
            list.dispatchDetach();
            check(slots[1].getTranslationY()==0f&&slots[0].getLayoutParams().height==156
                    &&((ViewGroup.MarginLayoutParams)columns[1].getLayoutParams()).topMargin==18,
                    "voice geometry restores on list detach");
        }
    }
    private static void sendMotion() throws Throwable {
        android.animation.ValueAnimator.enabled = true;
        Context context = new Context();
        context.getResources().getDisplayMetrics().density = 1;
        ChattingRecyclerView list = new ChattingRecyclerView(context);
        r0 adapter = new r0();
        long now = System.currentTimeMillis();
        adapter.items.add(new e9("contact",1,1,now,"",""));
        Row history = new Row(context,0);
        list.layout(0,0,360,180);
        history.layout(0,0,360,52);
        list.addView(history);
        list.setAdapter(adapter);
        draw(list);
        check(history.getAnimation()==null,"opening a recent conversation does not replay sends");
        Row sent = new Row(context,1);
        sent.layout(0,52,360,104);
        list.addView(sent);
        adapter.items.add(new e9("contact",1,1,System.currentTimeMillis()+1,"",""));
        adapter.y(sent.holder,1,List.of());
        draw(list);
        check(sent.getAnimation() instanceof ChatSendMotion,"new outgoing row animates");
        var animation = (ChatSendMotion)sent.getAnimation();
        var frame = new android.view.animation.Transformation();
        animation.applyTransformation(0,frame);
        check(frame.y>0 && frame.scale<1 && frame.alpha<1,"message rises from below");
        ChatTailSpacer.height=72;
        animation.applyTransformation(.05f,frame);
        check(frame.y<=4,"toolbar moving during send limits travel to remaining space");
        ChatTailSpacer.height=88;
        draw(list);
        check(list.scrolled==12,"late toolbar layout exposes only the covered part of the new tail");
        sent.layout(0,40,360,92);
        animation.applyTransformation(.1f,frame);
        check(frame.y==0 && frame.scale<1,"flush message scales above the toolbar");
        draw(list);
        check(list.scrolled==12,"settled send does not scroll twice");
        ChatTailSpacer.height=0;
        animation.applyTransformation(1,frame);
        check(frame.y==0 && frame.scale==1 && frame.alpha==1,"final frame matches native row");
        adapter.y(sent.holder,1,List.of("status"));
        draw(list);
        check(sent.getAnimation()==animation,"status rebind preserves active send");
        adapter.onViewRecycled(sent.holder);
        check(sent.getAnimation()==null,"recycled row drops old motion");
        adapter.items.set(1,new e9("contact",0,1,System.currentTimeMillis()+10,"",""));
        adapter.y(sent.holder,1,List.of());
        draw(list);
        check(sent.getAnimation()==null,"incoming messages do not animate");
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_SEND_MOTION,false);
        ChatAvatarGrouping.refresh();
        adapter.items.set(1,new e9("contact",1,1,System.currentTimeMillis()+20,"",""));
        adapter.y(sent.holder,1,List.of());
        draw(list);
        check(sent.getAnimation()==null,"switch disables motion immediately");
        list.dispatchDetach();
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_SEND_MOTION,true);
        ChatAvatarGrouping.refresh();
        android.animation.ValueAnimator.enabled = false;
    }
    private static void tailMotion(boolean reverse, boolean motionOnly) throws Throwable {
        android.animation.ValueAnimator.enabled = true;
        Context context = new Context();
        ChattingRecyclerView list = new ChattingRecyclerView(context);
        list.reverse = reverse;
        list.layout(0, 0, 360, 600);
        r0 adapter = new r0();
        Row[] rows = new Row[10];
        for (int i = 0; i < rows.length; i++) {
            int position = reverse ? rows.length - 1 - i : i;
            rows[i] = new Row(context, position);
            rows[i].layout(0, i * 58, 360, i * 58 + 52);
            adapter.items.add(reverse ? 0 : i, new e9("contact", 1, 1, 100 + i, "", ""));
        }
        for (int i = 0; i < rows.length; i++) list.addView(rows[reverse ? rows.length - 1 - i : i]);
        list.setAdapter(adapter);
        draw(list);
        long now = System.currentTimeMillis();
        for (int i = 5; i < rows.length; i++) {
            adapter.items.add(reverse ? 0 : adapter.items.size(), new e9("contact", 1, 1, now + i, "", ""));
        }
        if (!reverse) for (Row row : rows) row.holder.position += 5;
        avatarReads = adapter.itemReads = k3.positionReads = 0;
        list.onMeasure(360, 600);
        if (motionOnly) check(adapter.itemReads == 0 && k3.positionReads == 0,
                "motion alone skips row lookup during measurement");
        list.getViewTreeObserver().dispatchPreDraw();
        if (motionOnly) check(adapter.itemReads == 4 && k3.positionReads == 4,
                "motion alone reads only the four tail candidates");
        if (motionOnly) check(avatarReads == 0, "motion alone skips avatar traversal");
        check(rows[5].getAnimation() == null, "the fifth newest row stays still");
        for (int i = 6; i < rows.length; i++) check(rows[i].getAnimation() instanceof ChatSendMotion,
                "batched sends animate oldest first, reverse=" + reverse + ", row=" + i);
        int reads = adapter.itemReads;
        ChatTailSpacer.height = 40;
        list.getViewTreeObserver().dispatchPreDraw();
        check(list.scrolled == 14 && adapter.itemReads == reads,
                "only the newest row follows a late inset without rereading messages");
        ChatTailSpacer.height = 0;
        if (motionOnly) {
            for (Row row : rows) row.holder.position += reverse ? 5 : -5;
            draw(list);
            check(adapter.itemReads == reads, "offscreen tail does not trigger history reads");
        }
        list.dispatchDetach();
        android.animation.ValueAnimator.enabled = false;
    }

    private static void sendingMeasuresFinalGeometry() throws Throwable {
        Context context=new Context();context.getResources().getDisplayMetrics().density=1f;
        ChattingRecyclerView list=new ChattingRecyclerView(context);r0 adapter=new r0();
        adapter.items.add(group(1,100,"a",""));
        Row first=unmeasuredRow(context,0);list.addView(first);list.setAdapter(adapter);
        adapter.y(first.holder,0,List.of());list.onMeasure(360,800);
        check(ChatMessageGrouping.position(first.bubble)==0&&!first.hidden(),"initial standalone row is ready before measurement");
        adapter.items.add(group(1,200,"a",""));
        Row next=unmeasuredRow(context,1);list.addView(next);adapter.y(next.holder,1,List.of());
        ViewGroup.MarginLayoutParams firstMargin=(ViewGroup.MarginLayoutParams)first.content.getLayoutParams();
        ViewGroup.MarginLayoutParams nextMargin=(ViewGroup.MarginLayoutParams)next.content.getLayoutParams();
        check(next.content.getHeight()==0&&nextMargin.topMargin==2&&ChatMessageGrouping.position(next.bubble)==1,
                "a new unmeasured holder already has its final grouped margin after binding");
        list.onMeasure(360,800);
        check(firstMargin.bottomMargin==2&&first.slot.getLayoutParams().height==0&&first.hidden(),
                "append updates the old tail before RecyclerView measures existing rows");
        int writes=first.content.layoutWrites+first.slot.layoutWrites+next.content.layoutWrites+next.slot.layoutWrites;
        list.getViewTreeObserver().dispatchPreDraw();
        check(list.getViewTreeObserver().lastPreDrawResult&&writes==first.content.layoutWrites+first.slot.layoutWrites+next.content.layoutWrites+next.slot.layoutWrites,
                "first displayed frame needs no second layout after send");
        adapter.y(first.holder,0,List.of("status"));
        check(firstMargin.bottomMargin==2&&first.slot.getLayoutParams().height==0&&first.hidden(),
                "send-status payload finishes binding with compact spacing and hidden avatar");
        writes=first.content.layoutWrites+first.slot.layoutWrites;
        list.onMeasure(360,800);list.getViewTreeObserver().dispatchPreDraw();
        check(list.getViewTreeObserver().lastPreDrawResult&&writes==first.content.layoutWrites+first.slot.layoutWrites,
                "status payload does not cause another layout at draw time");
        next.time.setText("12:00");next.time.setVisibility(View.VISIBLE);
        list.getViewTreeObserver().globalLayout();
        list.getViewTreeObserver().dispatchPreDraw();
        check(!list.getViewTreeObserver().lastPreDrawResult&&firstMargin.bottomMargin==6&&nextMargin.topMargin==6,
                "late time separator cancels the intermediate frame until restored geometry is measured");
        list.onMeasure(360,800);list.getViewTreeObserver().dispatchPreDraw();
        check(list.getViewTreeObserver().lastPreDrawResult&&!first.hidden()&&first.slot.getLayoutParams().height==52,
                "late correction settles on the next traversal without repeated frame cancellation");
        int reads = adapter.itemReads;
        for (int frame = 0; frame < 60; frame++) list.getViewTreeObserver().dispatchPreDraw();
        check(adapter.itemReads == reads, "scroll-only frames reuse the grouping of the visible rows");
        list.dispatchDetach();
    }
    private static void groupShapesAndSpacing() throws Throwable {
        Context context=new Context();context.getResources().getDisplayMetrics().density=1f;
        ChattingRecyclerView list=new ChattingRecyclerView(context);r0 adapter=new r0();
        adapter.items.addAll(List.of(group(1,100,"a",""),group(1,200,"a",""),group(1,300,"a","")));
        Row[] rows={new Row(context,0),new Row(context,1),new Row(context,2)};
        for(Row row:rows){
            row.size(40,52,0x7f090f5b);
            ViewGroup.MarginLayoutParams margin=new ViewGroup.MarginLayoutParams(-2,-2);margin.topMargin=margin.bottomMargin=6;
            row.content.setLayoutParams(margin);row.slot.setLayoutParams(new ViewGroup.LayoutParams(52,52));list.addView(row);
        }
        list.setAdapter(adapter);draw(list);
        check(ChatMessageGrouping.position(rows[0].bubble)==2 && ChatMessageGrouping.position(rows[1].bubble)==3
                && ChatMessageGrouping.position(rows[2].bubble)==1,"first/middle/last are derived from real neighboring messages");
        check(ChatMessageGrouping.top(2,12,1)==12 && ChatMessageGrouping.bottom(2,12,1)==4
                && ChatMessageGrouping.top(1,12,1)==4 && ChatMessageGrouping.bottom(1,12,1)==12
                && ChatMessageGrouping.top(0,12,1)==12 && ChatMessageGrouping.bottom(0,12,1)==12,
                "group ends retain outer radii and inner edges use small radii while solo remains round");
        ViewGroup.MarginLayoutParams first=(ViewGroup.MarginLayoutParams)rows[0].content.getLayoutParams();
        ViewGroup.MarginLayoutParams middle=(ViewGroup.MarginLayoutParams)rows[1].content.getLayoutParams();
        ViewGroup.MarginLayoutParams last=(ViewGroup.MarginLayoutParams)rows[2].content.getLayoutParams();
        check(first.topMargin==6&&first.bottomMargin==2&&middle.topMargin==2&&middle.bottomMargin==2&&last.topMargin==2&&last.bottomMargin==6,
                "4dp internal gap replaces 12dp native gap and keeps outer margins");
        check(rows[0].slot.getLayoutParams().height==0&&rows[1].slot.getLayoutParams().height==0&&rows[2].slot.getLayoutParams().height==52,
                "hidden avatars no longer impose minimum row height; visible tail keeps touch slot");
        draw(list);check(middle.topMargin==2&&middle.bottomMargin==2,"spacing is stable across frames");
        WexStore.INSTANCE.putString(ChatMessageGrouping.KEY_GAP,"8");ChatAvatarGrouping.refresh();draw(list);
        check(middle.topMargin==4&&middle.bottomMargin==4,"gap slider updates both inner margins without accumulating offsets");
        WexStore.INSTANCE.putString(ChatMessageGrouping.KEY_GAP,"4");ChatAvatarGrouping.refresh();draw(list);
        rows[1].time.setText("12:00");rows[1].time.setVisibility(View.VISIBLE);draw(list);
        check(ChatMessageGrouping.position(rows[0].bubble)==0&&first.bottomMargin==6&&rows[0].slot.getLayoutParams().height==52
                &&ChatMessageGrouping.position(rows[1].bubble)==2&&middle.topMargin==6,"time label restores prior end and opens new group");
        rows[1].time.setVisibility(View.GONE);draw(list);
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_GROUPING,false);ChatAvatarGrouping.refresh();draw(list);
        check(ChatMessageGrouping.position(rows[1].bubble)==3&&rows[0].slot.getLayoutParams().height==52,"bubble grouping works independently and keeps visible avatar touch size");
        WexStore.INSTANCE.putBool(ChatMessageGrouping.KEY_ENABLED,false);ChatAvatarGrouping.refresh();draw(list);
        check(ChatMessageGrouping.position(rows[1].bubble)==0&&middle.topMargin==6&&middle.bottomMargin==6,"disable restores native layout gaps");
        WexStore.INSTANCE.putBool(ChatMessageGrouping.KEY_ENABLED,true);WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_GROUPING,true);
        ChatAvatarGrouping.refresh();draw(list);
        middle.topMargin=9;adapter.onViewRecycled(rows[1].holder);
        check(middle.topMargin==9&&middle.bottomMargin==6&&ChatMessageGrouping.position(rows[1].bubble)==0,
                "recycling clears group state and preserves a newer native margin");
        list.dispatchDetach();
        check(first.bottomMargin==6&&last.topMargin==6&&rows[0].slot.getLayoutParams().height==52,"detach restores native spacing and hidden avatar size");
    }
    private static void paddedAvatarAlignment() throws Throwable {
        Context context=new Context();
        ChattingRecyclerView list=new ChattingRecyclerView(context);
        r0 adapter=new r0();
        adapter.items.addAll(List.of(new e9("contact",0,1,100,"",""),new e9("contact",1,1,200,"","")));
        Row incoming=new Row(context,0),outgoing=new Row(context,1);
        for(Row row:List.of(incoming,outgoing)) {
            row.size(122,158,0x7f090f5b);
            row.slot.layout(0,0,156,156);row.avatar.layout(0,0,156,156);
            row.avatar.setPadding(18,18,18,18);
            row.content.layout(174,18,774,140);
            list.addView(row);
        }
        list.setAdapter(adapter);draw(list);
        check(incoming.aligned()&&outgoing.aligned(),"padded avatars align the visible image bottom for both directions");
        check(incoming.content.getTranslationY()==0f&&incoming.slot.getTranslationY()==2f,
                "short bubble stays in place while the padded avatar meets its bottom");
        draw(list);check(incoming.aligned()&&outgoing.aligned(),"padded alignment is stable across frames");
        outgoing.size(400,436,0x7f090f5b);
        outgoing.slot.layout(0,0,156,156);outgoing.avatar.layout(0,0,156,156);
        outgoing.content.layout(174,18,774,418);
        draw(list);check(outgoing.aligned(),"recycled tall message uses visible avatar bounds");
        list.dispatchDetach();
        check(incoming.slot.getTranslationY()==0f&&outgoing.slot.getTranslationY()==0f,
                "detach restores padded avatar touch slots");
    }
    private static void draw(ChattingRecyclerView list) throws Throwable { list.onMeasure(360,800);list.getViewTreeObserver().dispatchPreDraw(); }
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
}
