package dev.weliquid.feature;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.ImageView;
import android.widget.TextView;
import com.tencent.mm.ui.chatting.viewitems.mvvmview.*;
import dev.weliquid.WexStore;

public final class ChatMessageCardsChecks {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    private static void fileIcons(Context context) {
        for (FileCard card : new FileCard[]{new ChattingNewFileMvvmView(context),new ChattingFileMvvmView(context)}) {
            ViewGroup row = new ViewGroup(context);
            row.addView(card);
            card.addView(card.icon);
            card.layout(0,0,255,154);
            card.q = 1;
            card.i = "some.long.filename.APK.12";
            card.icon.setImageDrawable(new ColorDrawable(-1));
            ChatMessageCards.apply(row);
            Drawable written = card.icon.getDrawable();
            check(written instanceof FileIcon && ((FileIcon)written).data == FileIconData.APK,
                    "light generic icon replaced from the full model name");
            written.setBounds(0,0,48,64);
            android.graphics.Canvas canvas = new android.graphics.Canvas();
            written.draw(canvas);
            check(canvas.drawnPaths == 3, "sheet, corner and mark drawn");
            ChatMessageCards.apply(row);
            check(card.icon.getDrawable() == written && card.reads == 1, "stable card skips rebinding");
            card.q = 2;
            card.i = "main.Py";
            Drawable dark = new ColorDrawable(-2);
            card.icon.setImageDrawable(dark);
            ChatMessageCards.apply(row);
            check(((FileIcon)card.icon.getDrawable()).data == FileIconData.PYTHON, "reused dark card updates its mark");
            ChatMessageCards.restore(row);
            check(card.icon.getDrawable() == dark, "restore uses latest original");
            for (int resource : new int[]{0,1,3,4,5}) {
                card.q = resource;
                card.o = resource == 1 ? new Object() : null;
                Drawable nativeIcon = new ColorDrawable(resource);
                card.icon.setImageDrawable(nativeIcon);
                ChatMessageCards.apply(row);
                check(card.icon.getDrawable() == nativeIcon, "keep thumbnails, status and known resources " + resource);
            }
            card.q = 1;
            card.icon.setImageDrawable(dark);
            ChatMessageCards.apply(row);
            Drawable replacement = new ColorDrawable(123);
            card.icon.setImageDrawable(replacement);
            ChatMessageCards.restore(row);
            check(card.icon.getDrawable() == replacement, "host image replacement survives teardown");
        }
    }

    public static void main(String[] args) throws Throwable {
        Context context=new Context();ChatMessageCards.init(ChatMessageCardsChecks.class.getClassLoader());
        fileIcons(context);
        imageAlignment(context);
        voiceMessages(context);
        stickerMessages(context);
        com.tencent.mm.ui.chatting.n5 nativeTint=new com.tencent.mm.ui.chatting.n5();
        for(ViewGroup card:new ViewGroup[]{new ChattingUrlMvvmView(context),new ChattingNewFileMvvmView(context),new ChattingFileMvvmView(context)}) {
            ViewGroup row=new ViewGroup(context);row.addView(card);card.layout(0,0,255,154);
            ColorDrawable nativeBackground=new ColorDrawable(0xFFFFFFFF),innerBackground=new ColorDrawable(0xFFEEEEEE);
            ColorDrawable nativeForeground=new ColorDrawable(0x22000000);card.setForeground(nativeForeground);
            card.setBackground(nativeBackground);card.setPadding(1,2,3,4);
            ViewGroup inner=new ViewGroup(context);inner.layout(0,0,250,154);inner.setBackground(innerBackground);card.addView(inner);
            ImageView thumbnail=new ImageView(context);thumbnail.layout(0,0,56,56);
            ColorDrawable thumbnailBackground=new ColorDrawable(0xFF123456);thumbnail.setBackground(thumbnailBackground);inner.addView(thumbnail);
            int[] clicks={0};card.setOnClickListener(()->clicks[0]++);
            ChatMessageDirection.bind(row,true);ChatMessageCards.apply(row);
            check(card.getForeground() instanceof HeaderButtonRipple,"message card uses shared glass press foreground");
            check(card.getBackground() instanceof BubbleLiveGlass,"file/link keeps glass below shared feedback");
            BubbleLiveGlass glass=(BubbleLiveGlass)card.getBackground();
            check(glass.outgoing&&"message_cards".equals(glass.component),"sent cards use sender direction and independent optics");
            check(((ColorDrawable)inner.getBackground()).getColor()==0,"inner native chrome exposes glass");
            check(thumbnail.getBackground()==thumbnailBackground,"cover and file artwork retained");
            check(card.getPaddingLeft()==1&&card.getPaddingBottom()==4,"native content spacing retained");
            card.performClick();check(clicks[0]==1,"native open action survives decoration");
            Outline outline=new Outline();card.getOutlineProvider().getOutline(card,outline);
            check(card.getClipToOutline()&&outline.radius==12*context.getResources().getDisplayMetrics().density,"unified rounded clip respects display density");
            check(ChatMessageCards.bubbleFor(row)==card,"avatar aligns against the styled card surface");
            ChatMessageCards.apply(row);check(card.getBackground()==glass,"stable frame reuses material");
            for(int group:new int[]{2,3,1,0}){
                ChatMessageGrouping.apply(row,(group&1)!=0,(group&2)!=0,false);ChatMessageCards.apply(row);
                Outline grouped=new Outline();card.getOutlineProvider().getOutline(card,grouped);
                float radius=12*context.getResources().getDisplayMetrics().density;
                check(group==0 ? grouped.radius==radius : grouped.path.radii[0]==ChatMessageGrouping.top(group,radius,context.getResources().getDisplayMetrics().density)
                        && grouped.path.radii[4]==ChatMessageGrouping.bottom(group,radius,context.getResources().getDisplayMetrics().density),
                        "card outline follows first/middle/last and returns to solo");
            }
            glass=(BubbleLiveGlass)card.getBackground();
            HeaderButtonRipple press=(HeaderButtonRipple)card.getForeground();
            press.setState(new int[]{android.R.attr.state_pressed});
            check(card.getScaleX()==.97f&&card.getScaleY()==.97f&&press.strength()==1f,"press scales the whole material and contents with edge feedback");
            android.graphics.Canvas feedbackCanvas=new android.graphics.Canvas();press.draw(feedbackCanvas);
            check(feedbackCanvas.drawnCircles>0,"glass card presses still draw their existing visual feedback");
            press.setState(new int[]{});
            check(card.getScaleX()==1f&&card.getScaleY()==1f&&press.strength()==0f,"release or cancellation restores card geometry");
            int tints=nativeTint.tints;
            nativeTint.onTouch(card,new MotionEvent());nativeTint.onTouch(thumbnail,new MotionEvent());
            check(nativeTint.tints==tints,"native multiply tint suppressed only inside styled card");
            nativeTint.onTouch(row,new MotionEvent());check(nativeTint.tints==tints+1,"outside row and avatar touch effects remain native");
            android.animation.ValueAnimator.enabled=true;
            press.setState(new int[]{android.R.attr.state_pressed});android.animation.ValueAnimator.last.frame(.5f);
            check(Math.abs(card.getScaleX()-.97f)<.001f,"animated press reaches restrained card scale");
            press.setState(new int[]{});android.animation.ValueAnimator.last.frame(1f);
            check(card.getScaleX()==1f&&press.strength()==0f,"spring release finishes without stale feedback");
            android.animation.ValueAnimator.enabled=false;
            ChatMessageDirection.bind(row,false);ChatMessageCards.apply(row);
            check(glass.disposed&&!((BubbleLiveGlass)card.getBackground()).outgoing,"rebind replaces outgoing tint and releases old glass");
            press.setState(new int[]{android.R.attr.state_pressed});
            ChatMessageCards.restore(row);
            check(card.getBackground()==nativeBackground&&inner.getBackground()==innerBackground&&!card.getClipToOutline(),"restore returns native shell and inner chrome");
            check(card.getForeground()==nativeForeground&&card.getScaleX()==1f,"recycling while pressed restores original foreground and scale");
            tints=nativeTint.tints;nativeTint.onTouch(card,new MotionEvent());check(nativeTint.tints==tints+1,"restored cards resume native tint handling");
        }
        ViewGroup row=new ViewGroup(context);ChattingImgMvvmView image=new ChattingImgMvvmView(context);row.addView(image);
        ViewGroup shell=new ViewGroup(context);shell.setId(0x7f090f51);shell.layout(0,0,150,200);image.addView(shell);
        ImageView photo=new ImageView(context);photo.setId(0x7f090f5c);shell.addView(photo);
        ColorDrawable nativeImage=new ColorDrawable(0xFF102030);shell.setBackground(nativeImage);
        ChatMessageCards.apply(row);
        check(shell.getBackground()==nativeImage&&shell.getClipToOutline(),"images keep original pixels with rounded clipping");
        check(shell.getForeground() instanceof HeaderButtonRipple,"image gets the same glass foreground feedback");
        ((HeaderButtonRipple)shell.getForeground()).setState(new int[]{android.R.attr.state_pressed});
        check(shell.getScaleX()==.97f,"image and overlays scale together on press");
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_IMAGES,false);ChatMessageCards.refresh();ChatMessageCards.apply(row);
        check(!shell.getClipToOutline()&&shell.getBackground()==nativeImage,"image switch restores native shape");
        check(shell.getForeground()==null&&shell.getScaleX()==1f,"disabling image style clears in-flight press feedback");
        ViewGroup unrelated=new ViewGroup(context);ColorDrawable payment=new ColorDrawable(0xFFFFAA00);unrelated.setBackground(payment);
        ChatMessageCards.apply(unrelated);check(unrelated.getBackground()==payment,"unrecognized payment/location cards remain host-owned");
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_CARDS,false);ChatMessageCards.refresh();
        check(ChatMessageCards.enabled(),"voice style is independent of image and share-card switches");
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_VOICE,false);ChatMessageCards.refresh();
        check(ChatMessageCards.enabled(),"sticker style works with other message decoration disabled");
        WexStore.INSTANCE.putBool(ChatMessageCards.KEY_STICKERS,false);ChatMessageCards.refresh();
        check(!ChatMessageCards.enabled(),"all message style switches can be disabled independently of avatars");
        System.out.println("PASS message cards ("+checks+" checks)");
    }

    private static void stickerMessages(Context context) throws Throwable {
        for(boolean outgoing:new boolean[]{false,true})for(boolean mvvm:new boolean[]{false,true}){
            ViewGroup row=new ViewGroup(context),column=new ViewGroup(context);row.addView(column);
            ViewGroup runtime=mvvm?new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiView(context)
                    :outgoing?new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewTo(context)
                    :new com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewFrom(context);
            ViewGroup entry=mvvm?new ChattingEmojiMvvmView(context):runtime;entry.setId(0x7f090f5c);column.addView(entry);
            if(mvvm)entry.addView(runtime);
            entry.layout(0,0,300,240);runtime.layout(0,0,300,240);runtime.setPadding(1,2,3,4);
            ViewGroup.MarginLayoutParams margin=new ViewGroup.MarginLayoutParams(-2,-2);
            margin.leftMargin=margin.rightMargin=15;margin.topMargin=6;margin.bottomMargin=7;entry.setLayoutParams(margin);
            com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView pixels=new com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView(context);
            pixels.setId(0x7f091c52);runtime.addView(pixels);pixels.layout(0,0,300,240);
            ColorDrawable artwork=new ColorDrawable(0x55FFFFFF);pixels.setImageDrawable(artwork);
            TextView status=new TextView(context);status.setText("loading");runtime.addView(status);
            ColorDrawable statusBg=new ColorDrawable(0x22000000);status.setBackground(statusBg);
            ColorDrawable originalFeedback=new ColorDrawable(0x18000000);runtime.setForeground(originalFeedback);
            int[] clicks={0};runtime.setOnClickListener(()->clicks[0]++);
            ChatMessageDirection.bind(row,outgoing);ChatMessageCards.apply(row);
            check(ChatMessageCards.bubbleFor(row)==runtime,"sticker surface is the native runtime that owns click and animation");
            check(runtime.getBackground()==null&&entry.getBackground()==null&&pixels.getDrawable()==artwork,
                    "static and animated stickers keep transparent backgrounds and the live artwork object");
            check(runtime.getWidth()==300&&runtime.getHeight()==240&&runtime.getPaddingLeft()==1&&runtime.getPaddingBottom()==4,
                    "sticker sizing and native content padding remain unchanged");
            check(outgoing?margin.rightMargin==0&&margin.leftMargin==15:margin.leftMargin==0&&margin.rightMargin==15,
                    "sticker sender-side margin aligns with the neighboring text column");
            check(margin.topMargin==6&&margin.bottomMargin==7&&status.getBackground()==statusBg,
                    "alignment preserves vertical spacing and native loading overlays");
            HeaderButtonRipple press=(HeaderButtonRipple)runtime.getForeground();
            press.setState(new int[]{android.R.attr.state_pressed});
            check(runtime.getScaleX()==.97f&&runtime.getScaleY()==.97f,"sticker feedback scales content on the actual click surface");
            android.graphics.Canvas canvas=new android.graphics.Canvas();press.draw(canvas);
            check(canvas.drawnPaths==0&&canvas.drawnCircles==0&&canvas.drawnRects.isEmpty(),
                    "pressed transparent pixels never receive a rectangular wash, rim or wave");
            press.setState(new int[]{});runtime.performClick();pixels.advance();
            check(clicks[0]==1&&pixels.frames==1&&pixels.getDrawable()==artwork&&runtime.getScaleX()==1f,
                    "click and live animation continue through press and release");
            com.tencent.mm.ui.chatting.n5 tint=new com.tencent.mm.ui.chatting.n5();tint.onTouch(runtime,new MotionEvent());
            check(tint.tints==0,"native multiply tint is suppressed for the styled sticker");
            for(int group:new int[]{2,3,1,0}){
                ChatMessageGrouping.apply(row,(group&1)!=0,(group&2)!=0,false);ChatMessageCards.apply(row);
                Outline outline=new Outline();runtime.getOutlineProvider().getOutline(runtime,outline);
                float r=12*context.getResources().getDisplayMetrics().density;
                check(group==0?outline.radius==r:outline.path.radii[0]==ChatMessageGrouping.top(group,r,context.getResources().getDisplayMetrics().density)
                        &&outline.path.radii[4]==ChatMessageGrouping.bottom(group,r,context.getResources().getDisplayMetrics().density),
                        "sticker clip follows first/middle/last and solo without changing pixels");
            }
            WexStore.INSTANCE.putString(ChatMessageCards.KEY_STICKER_CORNER,"0");ChatMessageCards.refresh();ChatMessageCards.apply(row);
            Outline square=new Outline();runtime.getOutlineProvider().getOutline(runtime,square);
            check(square.radius==0,"sticker corners can be disabled without disabling alignment or feedback");
            press.setState(new int[]{android.R.attr.state_pressed});
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_STICKERS,false);ChatMessageCards.refresh();ChatMessageCards.apply(row);
            check(runtime.getForeground()==originalFeedback&&!runtime.getClipToOutline()&&runtime.getScaleX()==1f
                    &&margin.leftMargin==15&&margin.rightMargin==15,"disabling restores original feedback, geometry and margins mid-press");
            check(pixels.getDrawable()==artwork&&runtime.getBackground()==null,"restoring never replaces animation data or adds a fill");
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_STICKERS,true);WexStore.INSTANCE.putString(ChatMessageCards.KEY_STICKER_CORNER,"12");ChatMessageCards.refresh();
            pixels.setId(55);ChatMessageCards.apply(row);
            check(ChatMessageCards.bubbleFor(row)==null,"unrecognized sticker content is left with its native behavior");
            ChatMessageGrouping.restore(row);
        }
    }

    private static void voiceMessages(Context context) throws Throwable {
        for(boolean outgoing:new boolean[]{false,true}){
            ViewGroup row=new ViewGroup(context),wrapper=new ViewGroup(context),shell=new ViewGroup(context);
            wrapper.setId(0x7f0910b4);shell.setId(0x7f0910b3);row.addView(wrapper);wrapper.addView(shell);
            shell.layout(0,0,240,120);shell.setPadding(1,2,3,4);
            TextView idle=new TextView(context),duration=new TextView(context);
            idle.setId(0x7f0910b2);duration.setId(0x7f090f5b);duration.setText("8″");
            idle.layout(0,0,240,120);idle.setPadding(15,12,19,12);
            com.tencent.mm.ui.base.AnimImageView playing=new com.tencent.mm.ui.base.AnimImageView(context);
            playing.setId(0x7f0910ac);playing.layout(0,0,240,120);playing.setVisibility(View.GONE);
            shell.addView(idle);shell.addView(playing);shell.addView(duration);
            View unread=new View(context);unread.setId(0x7f090f97);row.addView(unread);
            ColorDrawable unreadBg=new ColorDrawable(0xFFFF0000);unread.setBackground(unreadBg);
            ColorDrawable nativeIdle=new ColorDrawable(0xFF95EC69),nativePlaying=new ColorDrawable(0xFFF0F0F0);
            ColorDrawable nativeFeedback=new ColorDrawable(0x22000000);idle.setForeground(nativeFeedback);
            idle.setBackground(nativeIdle);playing.setBackground(nativePlaying);Object waveform=playing.waveform;
            int[] clicks={0};idle.setOnClickListener(()->{clicks[0]++;playing.playing=true;playing.setVisibility(View.VISIBLE);});
            ChatMessageDirection.bind(row,outgoing);ChatMessageCards.apply(row);
            check(shell.getBackground() instanceof BubbleLiveGlass,"voice gets a single glass surface below duration and playback");
            BubbleLiveGlass glass=(BubbleLiveGlass)shell.getBackground();
            check(glass.outgoing==outgoing&&"message_voice".equals(glass.component),"voice uses actual sender and its own material settings");
            check(ChatMessageCards.bubbleFor(row)==shell,"avatar alignment targets the full voice surface rather than the duration label");
            check(((ColorDrawable)idle.getBackground()).getColor()==0&&((ColorDrawable)playing.getBackground()).getColor()==0,
                    "idle and hidden playback backgrounds are both cleared before playback starts");
            check(idle.getPaddingLeft()==15&&idle.getPaddingRight()==19&&shell.getWidth()==240&&shell.getPaddingLeft()==1,
                    "voice width, icon spacing and shell padding remain host-owned");
            check(duration.getText().toString().equals("8″")&&unread.getBackground()==unreadBg&&unread.getVisibility()==View.VISIBLE,
                    "duration and unread badge remain intact outside the clipped voice surface");
            check(idle.getForeground() instanceof HeaderButtonRipple,"feedback is attached to the actual clickable voice layer");
            HeaderButtonRipple press=(HeaderButtonRipple)idle.getForeground();press.setState(new int[]{android.R.attr.state_pressed});
            check(shell.getScaleX()==.97f&&shell.getScaleY()==.97f,"press scales the whole voice surface including duration");
            press.setState(new int[]{});idle.performClick();
            check(clicks[0]==1&&playing.playing&&playing.waveform==waveform,"native playback action and waveform object are preserved");
            ColorDrawable refreshedPlaying=new ColorDrawable(0xFF95EC69);playing.setBackground(refreshedPlaying);
            ChatMessageCards.apply(row);
            check(shell.getBackground()==glass&&((ColorDrawable)playing.getBackground()).getColor()==0,
                    "playback background refresh reuses the glass without exposing the native rectangle");
            com.tencent.mm.ui.chatting.n5 tint=new com.tencent.mm.ui.chatting.n5();tint.onTouch(idle,new MotionEvent());
            check(tint.tints==0,"voice click target suppresses native multiply feedback");
            ChatMessageGrouping.apply(row,true,true,false);ChatMessageCards.apply(row);
            Outline shape=new Outline();shell.getOutlineProvider().getOutline(shell,shape);
            check(shape.path.radii[0]==4*context.getResources().getDisplayMetrics().density&&shape.path.radii[4]==shape.path.radii[0],
                    "consecutive voice messages share the grouped inner corners");
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_VOICE,false);ChatMessageCards.refresh();ChatMessageCards.apply(row);
            check(shell.getBackground()==null&&idle.getBackground()==nativeIdle&&playing.getBackground()==refreshedPlaying,
                    "disabling voice restores the most recent native idle and playback backgrounds");
            check(idle.getForeground()==nativeFeedback&&!shell.getClipToOutline()&&shell.getScaleX()==1f,
                    "voice switch restores clip and native feedback");
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_VOICE,true);ChatMessageCards.refresh();
            TextView pending=outgoing?new TextView(context):new com.tencent.mm.ui.base.AnimImageView(context);
            pending.setId(outgoing?0x7f0910bd:0x7f0910b1);pending.layout(0,0,180,120);
            ColorDrawable pendingBg=new ColorDrawable(0xFFEEEEEE);pending.setBackground(pendingBg);row.addView(pending);
            wrapper.setVisibility(View.GONE);ChatMessageCards.apply(row);
            check(pending.getBackground() instanceof BubbleLiveGlass&&ChatMessageCards.bubbleFor(row)==pending,
                    "pending download/send placeholder uses its own measured surface");
            pending.setVisibility(View.GONE);wrapper.setVisibility(View.VISIBLE);ChatMessageCards.apply(row);
            check(pending.getBackground()==pendingBg&&shell.getBackground() instanceof BubbleLiveGlass,
                    "placeholder-to-ready transition restores the old surface and styles the new one");
            ChatMessageCards.restore(row);ChatMessageGrouping.restore(row);
            shell.setId(12);ChatMessageCards.apply(row);
            check(idle.getBackground()==nativeIdle,"unrecognized voice-like layouts are not decorated");
        }
    }

    private static void imageAlignment(Context context) {
        for(boolean outgoing:new boolean[]{false,true}){
            ViewGroup row=new ViewGroup(context),column=new ViewGroup(context),strip=new ViewGroup(context);
            column.setId(0x7f096d11);row.addView(column);column.addView(strip);
            ChattingImgMvvmView image=new ChattingImgMvvmView(context);strip.addView(image);
            ViewGroup shell=new ViewGroup(context);shell.setId(0x7f090f51);shell.layout(0,0,266,600);image.addView(shell);
            ImageView photo=new ImageView(context);photo.setId(0x7f090f5c);shell.addView(photo);
            ViewGroup.MarginLayoutParams stripParams=new ViewGroup.MarginLayoutParams(-2,-2);
            ViewGroup.MarginLayoutParams imageParams=new ViewGroup.MarginLayoutParams(-2,-2);
            stripParams.rightMargin=outgoing?15:0;imageParams.leftMargin=outgoing?0:15;
            stripParams.topMargin=6;imageParams.bottomMargin=7;
            strip.setLayoutParams(stripParams);image.setLayoutParams(imageParams);
            ChatMessageDirection.bind(row,outgoing);
            check(ChatMessageCards.apply(row),"first image inset correction requires layout");
            check(stripParams.rightMargin==0&&imageParams.leftMargin==0,"image aligns with native text column for "+outgoing);
            check(stripParams.topMargin==6&&imageParams.bottomMargin==7&&shell.getWidth()==266&&shell.getHeight()==600,
                    "alignment retains vertical group gaps and image size");
            check(!ChatMessageCards.apply(row),"aligned image draws without another layout");
            check(stripParams.rightMargin==0&&imageParams.leftMargin==0,"image alignment does not accumulate");
            ChatMessageCards.restore(row);
            check(stripParams.rightMargin==(outgoing?15:0)&&imageParams.leftMargin==(outgoing?0:15),"recycling restores native image inset");
            ChatMessageCards.apply(row);
            if(outgoing)stripParams.rightMargin=21;else imageParams.leftMargin=21;
            ChatMessageCards.restore(row);
            check((outgoing?stripParams.rightMargin:imageParams.leftMargin)==21,"restore preserves newer host image margins");
            ChatMessageCards.apply(row);WexStore.INSTANCE.putBool(ChatMessageCards.KEY_IMAGES,false);
            ChatMessageCards.refresh();ChatMessageCards.apply(row);
            check((outgoing?stripParams.rightMargin:imageParams.leftMargin)==21,"disabling image style restores latest host inset");
            WexStore.INSTANCE.putBool(ChatMessageCards.KEY_IMAGES,true);ChatMessageCards.refresh();
        }
    }
}
