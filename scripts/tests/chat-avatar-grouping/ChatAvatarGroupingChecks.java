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
            this(context, position, new View(context));
        }

        Row(Context context, int position, View surface) {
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
            bubble = surface;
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
        composerMorph();
        recallBeforeReplacement();
        recallParticles();
        recallMedia();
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
    private static void composerMorph() throws Throwable {
        android.animation.ValueAnimator.enabled = true;
        FloatingChatFooterFeature.visible = true;
        Context context = new Context();
        ChattingRecyclerView list = new ChattingRecyclerView(context);
        list.layout(0,0,360,740);
        list.screenX = 10;
        list.screenY = 40;
        r0 adapter = new r0();
        adapter.items.add(new e9("contact",1,1,System.currentTimeMillis(),"",""));
        list.addView(new Row(context,0));
        list.setAdapter(adapter);
        draw(list);
        Row row = new Row(context,1,new com.tencent.mm.ui.widget.MMNeat7extView(context));
        row.layout(0,480,360,540);
        row.bubble.layout(0,0,90,42);
        row.bubble.screenX = 224;
        row.bubble.screenY = 530;
        list.addView(row);
        adapter.items.add(new e9("contact",1,1,System.currentTimeMillis()+1,"",""));
        adapter.y(row.holder,1,List.of());
        draw(list);
        var overlay = list.getOverlay();
        check(overlay.size()==1 && row.getAnimation()==null && row.bubble.getTransitionAlpha()==0
                && row.avatar.getTransitionAlpha()==1 && row.getAlpha()==1, "only the outgoing bubble leaves the row");
        var clock = android.animation.ValueAnimator.last;
        var copy = overlay.get(0);
        check(copy.getBounds().left==59 && copy.getBounds().top==599 && copy.getBounds().right==301,
                "origin uses window offsets and input width");
        var canvas = new android.graphics.Canvas();
        copy.draw(canvas);
        check(canvas.drawnNodes.size()==1 && canvas.drawnPaths==1 && canvas.drawnNodes.get(0).name.endsWith("-text"),
                "opening frame contains only one shell and the host's text");
        clock.frame(.25f);
        int left = copy.getBounds().left;
        check(left>59 && left<213 && copy.getBounds().top<599 && copy.getBounds().width()<242,
                "bubble moves up while narrowing");
        adapter.y(row.holder,1,List.of("status"));
        draw(list);
        check(overlay.size()==1 && overlay.get(0)==copy, "status does not restart the flight");
        row.bubble.screenY -= 40;
        clock.frame(.99f);
        copy.draw(canvas);
        check(canvas.drawnNodes.size()==2 && canvas.drawnNodes.get(1).name.equals("WeLiquid-send"),
                "final frame hands off the unmodified native bubble");
        check(Math.abs(copy.getBounds().left-213)<=1 && Math.abs(copy.getBounds().top-449)<=1,
                "end follows the new keyboard and tail position");
        clock.frame(1f);
        check(overlay.isEmpty() && row.bubble.getTransitionAlpha()==1 && !canvas.drawnNodes.get(0).hasDisplayList(),
                "hand-off restores the destination and releases its recording");
        ChatSendMotion.play(row,70,row.bubble);
        ChatSendMotion.clearIfReused(row,71);
        check(overlay.isEmpty() && row.bubble.getTransitionAlpha()==1, "recycle cancels before binding new content");
        ChatSendMotion.play(row,72,row.bubble);
        row.bubble.dispatchDetach();
        check(overlay.isEmpty() && row.bubble.getTransitionAlpha()==1, "detaching also cancels");
        row.bubble.dispatchAttach();
        row.bubble.throwOnDraw = true;
        ChatSendMotion.play(row,73,row.bubble);
        check(row.getAnimation() instanceof ChatSendMotion && overlay.isEmpty() && row.bubble.getTransitionAlpha()==1,
                "unsafe snapshot falls back without hiding native content");
        list.dispatchDetach();
        FloatingChatFooterFeature.visible = false;
        android.animation.ValueAnimator.enabled = false;
    }

    private static void recallBeforeReplacement() throws Throwable {
        android.animation.ValueAnimator.enabled=true;
        Context context=new Context();
        ChattingRecyclerView list=new ChattingRecyclerView(context);
        list.layout(0,0,360,750);
        Row row=new Row(context,0,new com.tencent.mm.ui.widget.MMNeat7extView(context));
        row.layout(0,200,360,264);
        row.size(46,64,0x7f090f5b);
        list.addView(row);
        r0 adapter=new r0();
        e9 original=new e9("room",1,1,223,"","text");
        e9 folded=new e9("room",1,0x11002712,223,"","<sysmsg/>");
        adapter.items.add(original);
        list.setAdapter(adapter);
        adapter.y(row.holder,0,List.of());
        draw(list);
        var overlay=list.getOverlay();
        com.tencent.mm.modelsimple.d1.J(null,null,original,null);
        com.tencent.mm.modelsimple.d1.J(null,null,new e9("other",1,0x11002712,223,"",""),null);
        com.tencent.mm.modelsimple.d1.J(null,null,new e9("room",1,0x11002712,224,"",""),null);
        check(overlay.isEmpty(),"ignore unchanged type, other conversations and other messages");
        row.holder.position=-1;
        com.tencent.mm.modelsimple.d1.J(null,null,folded,null);
        check(overlay.size()==1 && adapter.items.get(0)==original,
                "capture while original pixels still exist, without a position or localized notice");
        row.holder.position=0;
        com.tencent.mm.modelsimple.d1.J(null,null,folded,null);
        adapter.items.set(0,folded);
        list.onMeasure(360,750);
        adapter.y(row.holder,0,List.of());
        check(overlay.size()==1,"notice callback and subsequent bind share a single animation");
        android.animation.ValueAnimator.last.frame(1);
        var action = new com.tencent.mm.ui.chatting.component.dk();
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        action.l0(original,null,false,false);
        check(overlay.isEmpty() && row.bubble.getTransitionAlpha()==1, "request alone leaves the bubble intact");
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try { com.tencent.mm.modelsimple.d1.J(null,null,folded,null); }
            catch(Throwable t) { throw new AssertionError(t); }
        });
        adapter.onViewRecycled(row.holder);
        adapter.items.set(0,folded);
        adapter.y(row.holder,0,List.of());
        row.bubble.throwOnDraw=true;
        com.tencent.mm.modelsimple.d1.J(null,null,new e9("other",1,0x11002712,223,"",""),null);
        check(overlay.isEmpty(),"different chat cannot start the pending animation");
        android.os.Handler.drain();
        check(overlay.size()==1,"recycle before main-thread delivery uses the original recording");
        android.animation.ValueAnimator.last.frame(1);
        row.bubble.throwOnDraw=false;
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        action.l0(original,null,false,false);
        android.os.Handler.expire();
        check(!ChatRecallParticles.playPrepared("room",223) && overlay.isEmpty(),"unused capture expires silently");
        action.l0(original,null,false,false);
        list.dispatchDetach();
        check(!ChatRecallParticles.playPrepared("room",223),"detach drops the pending recording");
        list.dispatchAttach();
        for(e9 notice:List.of(folded,new e9("room",1,0x10002712,223,"",""),
                new e9("room",1,10002,223,"","<sysmsg><invokeMessage>...</invokeMessage></sysmsg>"))) {
            adapter.items.set(0,original);
            adapter.y(row.holder,0,List.of());
            adapter.items.set(0,notice);
            list.onMeasure(360,750);
            check(overlay.size()==1,"structured replacement works without the outgoing callback");
            android.animation.ValueAnimator.last.frame(1);
        }
        list.dispatchDetach();
        android.animation.ValueAnimator.enabled=false;
    }

    private static void recallParticles() throws Throwable {
        android.animation.ValueAnimator.enabled = true;
        Context context = new Context();
        ChattingRecyclerView list = new ChattingRecyclerView(context);
        list.layout(0,0,360,760);
        Row row = new Row(context,0);
        row.layout(0,220,360,382);
        row.size(148,162,0x7f090f5b);
        row.bubble.screenX=80;
        row.bubble.screenY=225;
        list.addView(row);
        r0 adapter = new r0();
        e9 original = new e9("room",1,1,101,"","hello");
        e9 recalled = new e9("room",1,10000,101,"","你撤回了一条消息");
        adapter.items.add(recalled);
        list.setAdapter(adapter);
        var overlay = list.getOverlay();
        adapter.y(row.holder,0,List.of());
        draw(list);
        check(overlay.isEmpty(),"no replay when opening a historical notice");
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        draw(list);
        adapter.y(row.holder,0,List.of("status"));
        check(overlay.isEmpty(),"a status update or retained message keeps the original bubble");
        adapter.items.set(0,recalled);
        list.onMeasure(360,760);
        check(overlay.size()==1 && row.bubble.getTransitionAlpha()==1, "measure captures a visible recall without hiding the replacement");
        var effect = overlay.get(0);
        var clock = android.animation.ValueAnimator.last;
        var canvas = new android.graphics.Canvas();
        effect.draw(canvas);
        check(canvas.drawnNodes.size()==1 && canvas.drawnNodes.get(0).cached, "first frame replays one cached original");
        var source = canvas.drawnNodes.get(0);
        var dust = android.graphics.RuntimeShader.dust;
        check(dust!=null && dust.timing.width*dust.timing.height<=480,"shared timing texture is bounded");
        adapter.y(row.holder,0,List.of());
        adapter.onViewRecycled(row.holder);
        check(overlay.size()==1 && overlay.get(0)==effect, "holder replacement does not duplicate or stop the flight");
        canvas.drawnNodes.clear();
        clock.frame(.09f);
        effect.draw(canvas);
        check(canvas.drawnNodes.size()==1 && canvas.drawnNodes.get(0)==source && source.renderEffect==null,
                "the original stays intact through the first 130ms without a filter");
        canvas.drawnNodes.clear();
        clock.frame(.17f);
        effect.draw(canvas);
        check(canvas.drawnNodes.size()==1 && source.renderEffect!=null,
                "the first grains separate in the original silhouette before any flight");
        canvas.drawnNodes.clear();
        clock.frame(.38f);
        effect.draw(canvas);
        int count=dust.timing.pixels.length;
        check(count>400 && count<=480 && canvas.drawnNodes.stream().allMatch(n -> n==source),
                "large bubbles split into bounded fragments sharing the same image");
        check(canvas.drawnNodes.size()>count*.25f && canvas.drawnNodes.size()<count*.65f
                && dust.floats.get("elapsed")[0]==.38f,"partial flight leaves a substantial intact region");
        int width=dust.timing.width;
        for(int r=0;r<dust.timing.height;r++) {
            int left=(dust.timing.pixels[r*width]>>16)&255;
            int right=(dust.timing.pixels[r*width+width-1]>>16)&255;
            if(right-left<90)throw new AssertionError("wave must travel from inner edge to right avatar");
        }
        int distinct=0;
        for(int pixel : dust.timing.pixels) {
            int start=(pixel>>16)&255, life=(pixel>>8)&255;
            if(start+life>255 || life==0)throw new AssertionError("invalid particle lifetime");
            if(start+life<.8f*255f)distinct++;
        }
        check(distinct>0 && distinct<count,"grains expire independently");
        check(clock.duration==1440,"allow time for the full bubble, breakup and drift");
        canvas.drawnNodes.clear();
        clock.frame(.6f);
        effect.draw(canvas);
        check(canvas.drawnNodes.size()>count*.5f && source.alpha==1f,"many grains remain in flight after 860ms");
        canvas.drawnNodes.clear();
        clock.frame(.8f);
        effect.draw(canvas);
        check(canvas.drawnNodes.size()<count && source.alpha==1f && dust.floats.get("elapsed")[0]==.8f
                && dust==android.graphics.RuntimeShader.dust,"progressive fade uses the original mask, no group fade");
        clock.frame(1f);
        check(overlay.isEmpty() && !source.hasDisplayList(), "completion removes pixels and recording");
        float density = row.getResources().getDisplayMetrics().density;
        row.bubble.layout(0,0,Math.round(54*density),Math.round(42*density));
        ChatRecallParticles.play(list,row.bubble,103);
        var shortClock = android.animation.ValueAnimator.last;
        canvas.drawnNodes.clear();
        shortClock.frame(.09f);
        overlay.get(0).draw(canvas);
        check(canvas.drawnNodes.size()==1,"short text also starts as a complete bubble");
        canvas.drawnNodes.clear();
        shortClock.frame(.4f);
        overlay.get(0).draw(canvas);
        var shortMap=android.graphics.RuntimeShader.dust.timing;
        check(((shortMap.pixels[0]>>16)&255)-((shortMap.pixels[shortMap.width-1]>>16)&255)>90,
                "left-hand bubble reverses the wave");
        check(shortMap.pixels.length==252
                && canvas.drawnNodes.size()>70 && canvas.drawnNodes.size()<180,
                "short text retains its 3dp grain density without releasing everything at once");
        shortClock.frame(1);
        android.graphics.RuntimeShader.rejectBuffer=true;
        ChatRecallParticles.play(list,row.bubble,104);
        android.graphics.RuntimeShader.rejectBuffer=false;
        var fallbackClock=android.animation.ValueAnimator.last;
        canvas.drawnNodes.clear();
        fallbackClock.frame(.8f);
        overlay.get(0).draw(canvas);
        check(!canvas.drawnNodes.isEmpty() && canvas.drawnNodes.get(0).renderEffect==null
                && canvas.drawnNodes.get(0).alpha<1f,"unsupported shaders keep motion and fading");
        fallbackClock.frame(1);
        check(overlay.isEmpty(),"fallback animation releases its layer");
        for (e9 replacement : List.of(
                new e9("other",1,10000,101,"","你撤回了一条消息"),
                new e9("room",1,10000,102,"","你撤回了一条消息"),
                new e9("room",1,10000,101,"","系统消息"),
                new e9("room",1,1,101,"","你撤回了一条消息"))) {
            adapter.items.set(0,original);
            adapter.y(row.holder,0,List.of());
            adapter.items.set(0,replacement);
            adapter.y(row.holder,0,List.of());
            check(overlay.isEmpty(),"require matching identity, system type and recall marker");
        }
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        adapter.items.clear();
        adapter.onViewDetachedFromWindow(row.holder);
        check(overlay.isEmpty(),"deleting without a notice does not emit particles");
        adapter.items.add(new e9("room",0,1,120,"","text"));
        adapter.y(row.holder,0,List.of());
        adapter.items.set(0,new e9("room",0,10002,120,"","<revokemsg/>"));
        adapter.onViewDetachedFromWindow(row.holder);
        check(overlay.size()==1,"incoming message replaced by a different holder");
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_RECALL_MOTION,false);
        ChatAvatarGrouping.refresh();
        check(overlay.isEmpty(),"turning effect off cancels current flight");
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        adapter.items.set(0,recalled);
        adapter.y(row.holder,0,List.of());
        check(overlay.isEmpty(),"disabled setting leaves recall native");
        WexStore.INSTANCE.putBool(ChatAvatarGrouping.KEY_RECALL_MOTION,true);
        ChatAvatarGrouping.refresh();
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        adapter.items.set(0,recalled);
        adapter.y(row.holder,0,List.of());
        check(overlay.size()==1,"in-place recall works without a measure pass");
        list.setAdapter(adapter);
        check(overlay.isEmpty(),"adapter changes do not carry fragments to another conversation");
        adapter.items.set(0,original);
        adapter.y(row.holder,0,List.of());
        adapter.onViewDetachedFromWindow(row.holder);
        check(overlay.isEmpty(),"scrolling out of view leaves the bubble intact");
        row.holder.position=-1;
        adapter.items.set(0,recalled);
        list.onMeasure(360,760);
        check(overlay.size()==1,"cached holder still identifies recall during a full refresh");
        list.dispatchDetach();
        check(overlay.isEmpty(),"leaving a conversation releases in-flight fragments");
        android.animation.ValueAnimator.enabled=false;
        ChatRecallParticles.play(list,row.bubble,8);
        check(overlay.isEmpty(),"respect system animation preference");
        android.animation.ValueAnimator.enabled=true;
        list.dispatchAttach();
        row.bubble.throwOnDraw=true;
        ChatRecallParticles.play(list,row.bubble,9);
        check(overlay.isEmpty() && row.bubble.getTransitionAlpha()==1, "recording failure leaves the notice untouched");
        list.dispatchDetach();
        android.animation.ValueAnimator.enabled=false;
    }

    private static void recallMedia() throws Throwable {
        android.animation.ValueAnimator.enabled = true;
        var request = new com.tencent.mm.ui.chatting.component.dk();
        for (int kind : new int[]{3, 47}) for (boolean mvvm : new boolean[]{false, true})
                for (boolean sent : new boolean[]{false, true}) {
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_IMAGES, mvvm);
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_STICKERS, mvvm);
            ChatMessageCards.refresh();
            Context context = new Context();
            ChattingRecyclerView list = new ChattingRecyclerView(context);
            list.layout(0,0,400,760);
            Row row = new Row(context,0,new com.tencent.mm.ui.widget.MMNeat7extView(context));
            row.layout(0,130,400,420);
            row.size(190,280,0x7f090f5b);
            // A text label, avatar and overlay must never stand in for missing art.
            row.bubble.throwOnDraw = row.avatar.throwOnDraw = true;
            ViewGroup shell;
            ImageView pixels;
            if (kind == 3) {
                ViewGroup container = mvvm ? new com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingImgMvvmView(context)
                        : new ViewGroup(context);
                row.content.addView(container);
                shell = new ViewGroup(context);
                shell.setId(0x7f090f51);
                container.addView(shell);
                pixels = new ImageView(context);
                pixels.setId(0x7f090f5c);
            } else {
                shell = mvvm ? new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiView(context)
                        : sent ? new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewTo(context)
                        : new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewFrom(context);
                ViewGroup entry = mvvm ? new com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingEmojiMvvmView(context) : shell;
                entry.setId(0x7f090f5c);
                row.content.addView(entry);
                if (mvvm) entry.addView(shell);
                pixels = new com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView(context);
                pixels.setId(0x7f091c52);
            }
            shell.layout(0,0,192,180);
            shell.screenX = sent ? 175 : 45;
            shell.screenY = 170;
            shell.throwOnDraw = true;
            shell.addView(pixels);
            pixels.layout(5,7,187,173);
            pixels.screenX = shell.screenX+5;
            pixels.screenY = shell.screenY+7;
            shell.addView(new ImageView(context));
            list.addView(row);
            long id = 800+kind;
            var original = new e9(ROOM,sent?1:0,kind | 0x10000,id,"","<media/>");
            var recalled = new e9(ROOM,sent?1:0,10002,id,"","<revokemsg/>");
            r0 adapter = new r0();
            adapter.items.add(original);
            list.setAdapter(adapter);
            adapter.y(row.holder,0,List.of());
            ChatMessageCards.apply(row);
            check(ChatMessageCards.recallPixels(row,kind)==null,"no placeholder capture without artwork");
            pixels.setImageDrawable(new android.graphics.drawable.ColorDrawable(0x8067dca9));
            check(ChatMessageCards.recallPixels(row,kind)==pixels && ChatMessageCards.recallPixels(row,kind==3?47:3)==null,
                    "only the original media type selects this leaf, independent of card settings");
            pixels.setVisibility(View.INVISIBLE);
            check(ChatMessageCards.recallPixels(row,kind)==null,"hidden media skipped");
            pixels.setVisibility(View.VISIBLE);
            var overlay = list.getOverlay();
            request.l0(original,null,false,false);
            check(overlay.isEmpty() && pixels.drawCount==(sent?1:0),"only one's own media request captures early");
            if (sent) {
                adapter.onViewRecycled(row.holder);
                pixels.setImageDrawable(null);
                pixels.throwOnDraw = true;
                adapter.items.set(0,recalled);
                adapter.y(row.holder,0,List.of());
                com.tencent.mm.modelsimple.d1.J(null,null,recalled,null);
            } else {
                adapter.items.set(0,recalled);
                row.holder.position = -1;
                adapter.onViewDetachedFromWindow(row.holder);
            }
            check(overlay.size()==1 && pixels.drawCount==1 && shell.drawCount==0,
                    "one recording for incoming replacement or outgoing confirmation after recycle");
            var clock = android.animation.ValueAnimator.last;
            var canvas = new android.graphics.Canvas();
            overlay.get(0).draw(canvas);
            var image = canvas.drawnNodes.get(0);
            check(image.r==182 && image.b==166 && image.clipped==mvvm,
                    "recording uses the actual leaf and preserves the enabled shell clip");
            if (mvvm) check(image.outline.left==-5 && image.outline.top==-7 && image.outline.radius>0,
                    "rounded outline translated to image coordinates");
            var shader = android.graphics.RuntimeShader.dust;
            check(shader.floats.get("ink")[0]<0 && shader.timing.pixels.length<=480,
                    "media particles keep original colors and the shared budget");
            pixels.throwOnDraw = true;
            canvas.drawnNodes.clear();
            clock.frame(.57f);
            overlay.get(0).draw(canvas);
            check(canvas.drawnNodes.size()>1 && canvas.drawnNodes.stream().allMatch(n -> n==image)
                    && pixels.drawCount==1, "flight never samples a later animation frame or reused holder");
            clock.frame(1);
            check(overlay.isEmpty() && !image.hasDisplayList(),"release media after the last frame");
            list.dispatchDetach();
        }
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
        } else {
            for (int i = 0; i < 20; i++) adapter.items.add(new e9("contact", 1, 1, 100 + i, "", ""));
            for (Row row : rows) row.holder.position += 10;
            ChatTailSpacer.directionReads = 0;
            for (int i = 0; i < 60; i++) draw(list);
            check(ChatTailSpacer.directionReads == 0, "skip direction lookup while scrolling through history");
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
