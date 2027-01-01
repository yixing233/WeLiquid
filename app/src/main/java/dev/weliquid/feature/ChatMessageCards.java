package dev.weliquid.feature;

import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Decoration of the native media/card shells; message contents and actions remain host-owned. */
final class ChatMessageCards {
    private static final int MESSAGE_SHELL = 0x7f090f51;
    private static final int VOICE_CONTAINER = 0x7f0910b4;
    private static final int IMAGE_ENTRY = 0x7f090f5c;
    private static final int STICKER_PIXELS = 0x7f091c52;
    private static final int AVATAR_SLOT = 0x7f090f43;
    private static final int IMAGE_COLUMN = 0x7f096d11;
    static final String KEY_IMAGES = "chat_message_images_rounded";
    static final String KEY_CARDS = "chat_message_cards_enabled";
    static final String KEY_CORNER = "chat_message_cards_corner_dp";
    static final String KEY_VOICE = "chat_message_voice_enabled";
    static final String KEY_VOICE_CORNER = "chat_message_voice_corner_dp";
    static final String KEY_STICKERS = "chat_message_stickers_enabled";
    static final String KEY_STICKER_CORNER = "chat_message_stickers_corner_dp";
    private static final String MATERIAL = "message_cards";
    private static final String VOICE_MATERIAL = "message_voice";
    private static final int VOICE_SHELL = 0x7f0910b3, VOICE_IDLE = 0x7f0910b2, VOICE_PLAYING = 0x7f0910ac;
    private static final WeakHashMap<View, State> STATES = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> PRESS_TARGETS = new WeakHashMap<>();
    private static boolean pressHooked;
    private static boolean images = true, cards = true, voices = true, stickers = true;
    private static int corner = 12, voiceCorner = 12, stickerCorner = 12;
    private static long revision;

    static boolean enabled() { return images || cards || voices || stickers; }

    static void init(ClassLoader loader) {
        refresh();
        if (pressHooked) return;
        try {
            // 8.0.76 ChangeViewBgOnTouchListener only applies/removes a MULTIPLY filter.
            // Keep its caller, which tracks menu coordinates, click and dismiss behavior.
            Class<?> tint = Class.forName("com.tencent.mm.ui.chatting.n5", false, loader);
            XposedBridge.hookMethod(tint.getDeclaredMethod("onTouch", View.class, MotionEvent.class), new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    View view = (View) param.args[0];
                    while (view != null) {
                        if (PRESS_TARGETS.containsKey(view)) { param.setResult(false); return; }
                        view = view.getParent() instanceof View ? (View)view.getParent() : null;
                    }
                }
            });
            pressHooked = true;
        } catch (ReflectiveOperationException error) {
            XposedBridge.log("WEX: 消息卡片原生按压效果未识别 " + error.getClass().getSimpleName());
        }
    }

    static void refresh() {
        images = WexStore.INSTANCE.getBool(KEY_IMAGES, true);
        cards = WexStore.INSTANCE.getBool(KEY_CARDS, true);
        voices = WexStore.INSTANCE.getBool(KEY_VOICE, true);
        stickers = WexStore.INSTANCE.getBool(KEY_STICKERS, true);
        corner = BubbleSettings.readInt(KEY_CORNER, 12, 0, 40);
        voiceCorner = BubbleSettings.readInt(KEY_VOICE_CORNER, 12, 0, 40);
        stickerCorner = BubbleSettings.readInt(KEY_STICKER_CORNER, 12, 0, 40);
        revision++;
        ChatAvatarGrouping.refresh();
    }

    static boolean apply(View row) {
        View voice = voices ? findVoice(row) : null;
        View sticker = stickers ? findSticker(row) : null;
        View target = voice != null ? voice : sticker != null ? sticker : enabled() ? find(row, 0, new int[]{0}) : null;
        State state = STATES.get(row);
        boolean layoutChanged = false;
        if (state != null && (target == null || state.owner.get() != target)) { layoutChanged = restore(row); state = null; }
        if (target == null || target.getWidth() <= 0 || target.getHeight() <= 0) return layoutChanged;
        if (state == null) {
            boolean image = target.getId() == MESSAGE_SHELL && hasImageParent(target);
            state = new State(target, image, voice != null, sticker != null); STATES.put(row, state);
        }
        return state.apply(ChatMessageDirection.isOutgoing(target)) | layoutChanged;
    }

    static View bubbleFor(View row) {
        State state = STATES.get(row);
        return state == null ? null : state.owner.get();
    }

    static void updateBackdrop(View row) {
        State state = STATES.get(row);
        if (state != null && state.glass != null) state.glass.update();
    }

    static boolean restore(View row) {
        State state = STATES.remove(row);
        return state != null && state.restore();
    }

    private static boolean hasImageParent(View target) {
        return target.getParent() instanceof View
                && named((View)target.getParent(), "ChattingImgMvvmView");
    }

    private static boolean named(View view, String name) {
        return view.getClass().getName().equals("com.tencent.mm.ui.chatting.viewitems.mvvmview." + name);
    }

    private static boolean visibleIn(View view, View row) {
        for (View current=view; current!=null; current=current.getParent() instanceof View ? (View)current.getParent() : null) {
            if(current.getVisibility()!=View.VISIBLE)return false;
            if(current==row)return true;
        }
        return false;
    }

    static View findVoice(View row) {
        // WeChat 8.0.76 vv/xe: only this frame holds the idle waveform, playback and duration.
        View shell=row.findViewById(VOICE_SHELL),idle=row.findViewById(VOICE_IDLE),playing=row.findViewById(VOICE_PLAYING);
        if(!(shell instanceof ViewGroup)||!(idle instanceof TextView)||playing==null
                ||!"com.tencent.mm.ui.base.AnimImageView".equals(playing.getClass().getName())
                ||idle.getParent()!=shell||playing.getParent()!=shell
                ||!(shell.getParent() instanceof View)||((View)shell.getParent()).getId()!=VOICE_CONTAINER)return null;
        if(visibleIn(shell,row))return shell;
        // Download/send placeholders are siblings of the normal surface, with their own width.
        for(int id:new int[]{0x7f0910b1,0x7f0910bd}){
            View placeholder=row.findViewById(id);
            if(placeholder instanceof TextView&&placeholder.getParent()==((View)shell.getParent()).getParent()
                    &&visibleIn(placeholder,row))return placeholder;
        }
        return null;
    }

    private static boolean stickerRuntime(View view) {
        String name=view.getClass().getName();
        return name.equals("com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiView")
                ||name.equals("com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewFrom")
                ||name.equals("com.tencent.mm.pluginsdk.ui.emoji.RTChattingEmojiViewTo");
    }

    static View findSticker(View row) {
        View entry=row.findViewById(IMAGE_ENTRY);
        if(entry==null||!visibleIn(entry,row))return null;
        View runtime=entry;
        if(named(entry,"ChattingEmojiMvvmView")&&entry instanceof ViewGroup){
            runtime=null;
            ViewGroup group=(ViewGroup)entry;
            for(int i=0;i<group.getChildCount();i++){
                View child=group.getChildAt(i);
                if(stickerRuntime(child)){runtime=child;break;}
            }
        }
        if(runtime==null||!stickerRuntime(runtime)||!visibleIn(runtime,row))return null;
        View pixels=runtime.findViewById(STICKER_PIXELS);
        return pixels!=null&&pixels.getParent()==runtime
                &&pixels.getClass().getName().equals("com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView")?runtime:null;
    }

    static View nativeSurface(View row) {
        View voice=findVoice(row);
        return voice!=null?voice:findSticker(row);
    }

    // Draw the leaf, not the holder's display list: RecyclerView can reuse its
    // children before the first animation frame. This also excludes progress,
    // press feedback and the avatar, even when card styling is disabled.
    static ImageView recallPixels(View row, int kind) {
        View pixels;
        if (kind == 47) {
            View sticker = findSticker(row);
            if (sticker == null) return null;
            pixels = sticker.findViewById(STICKER_PIXELS);
        } else if (kind == 3) {
            // Both vy/xh and ChattingImgMvvmView place the thumbnail in bkg.
            pixels = row.findViewById(IMAGE_ENTRY);
            if (!(pixels instanceof ImageView) || !(pixels.getParent() instanceof ViewGroup shell)
                    || shell.getId() != MESSAGE_SHELL) return null;
        } else return null;
        if (!(pixels instanceof ImageView image) || image.getDrawable() == null || !visibleIn(image, row)) return null;
        return image;
    }

    static ViewGroup nativeBody(View row) {
        View surface=nativeSurface(row),avatar=row.findViewById(AVATAR_SLOT);
        if(surface==null||avatar==null||!(avatar.getParent() instanceof ViewGroup))return null;
        ViewGroup body=(ViewGroup)avatar.getParent();
        return visibleIn(surface,body)?body:null;
    }

    static View nativeColumn(View row,ViewGroup body) {
        View surface=nativeSurface(row);
        if(surface==null||!visibleIn(surface,body))return null;
        while(surface.getParent()!=body){
            if(!(surface.getParent() instanceof View))return null;
            surface=(View)surface.getParent();
        }
        return surface;
    }

    private static View find(View view, int depth, int[] visited) {
        if (view == null || view.getVisibility() != View.VISIBLE || depth > 14 || ++visited[0] > 160) return null;
        if (cards && (named(view,"ChattingUrlMvvmView") || named(view,"ChattingNewFileMvvmView") || named(view,"ChattingFileMvvmView"))) return view;
        if (images && named(view,"ChattingImgMvvmView")) {
            View image = view.findViewById(IMAGE_ENTRY);
            View shell = view.findViewById(MESSAGE_SHELL);
            if (image != null && shell instanceof ViewGroup && image.getParent() == shell) return shell;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) {
                View found=find(group.getChildAt(i),depth+1,visited);
                if(found!=null)return found;
            }
        }
        return null;
    }

    private static void background(View view, Drawable value) {
        int left=view.getPaddingLeft(),top=view.getPaddingTop(),right=view.getPaddingRight(),bottom=view.getPaddingBottom();
        view.setBackground(value);view.setPadding(left,top,right,bottom);
    }

    private static final class State implements HeaderButtonRipple.Listener {
        final WeakReference<View> owner;
        final boolean image, voice, sticker;
        final String material;
        final FileIcon.Binding fileIcon;
        final WeakReference<View> pressTarget;
        final List<Cleared> cleared=new ArrayList<>();
        ViewOutlineProvider originalOutline;
        boolean originalClip;
        Drawable originalBackground, written;
        Drawable originalForeground;
        final HeaderButtonRipple press;
        final float scaleX, scaleY, pivotX, pivotY;
        BubbleLiveGlass glass;
        float radius;
        int groupPosition=-1;
        final float[] corners=new float[8];
        final Path shapePath=new Path();
        final RectF shapeRect=new RectF();
        WeakReference<View> imageMarginView;
        boolean imageMarginRight;
        int imageMarginOriginal;
        long appliedRevision=-1, materialRevision=-1;
        boolean dark, outgoing;
        final ViewOutlineProvider outline = new ViewOutlineProvider() {
            @Override public void getOutline(View view,Outline shape) {
                float r=Math.min(radius,Math.min(view.getWidth(),view.getHeight())/2f);
                if(groupPosition==0){shape.setRoundRect(0,0,view.getWidth(),view.getHeight(),r);return;}
                float density=view.getResources().getDisplayMetrics().density;
                ChatMessageGrouping.radii(corners,ChatMessageGrouping.top(groupPosition,r,density),ChatMessageGrouping.bottom(groupPosition,r,density));
                shapeRect.set(0,0,view.getWidth(),view.getHeight());
                shapePath.reset();shapePath.addRoundRect(shapeRect,corners,Path.Direction.CW);
                shape.setPath(shapePath);
            }
        };

        State(View view,boolean image,boolean voice,boolean sticker) {
            owner=new WeakReference<>(view);this.image=image;this.voice=voice;this.sticker=sticker;
            fileIcon = named(view,"ChattingNewFileMvvmView") || named(view,"ChattingFileMvvmView")
                    ? new FileIcon.Binding() : null;
            press=new HeaderButtonRipple(.97f,!sticker);
            material=voice?VOICE_MATERIAL:MATERIAL;
            View touch=voice&&view.getId()==VOICE_SHELL?view.findViewById(VOICE_IDLE):view;
            pressTarget=new WeakReference<>(touch);
            originalOutline=view.getOutlineProvider();originalClip=view.getClipToOutline();
            originalBackground=view.getBackground();
            originalForeground=touch.getForeground();
            scaleX=view.getScaleX();scaleY=view.getScaleY();pivotX=view.getPivotX();pivotY=view.getPivotY();
            press.setListener(this);PRESS_TARGETS.put(view,true);
        }

        boolean apply(boolean nextOutgoing) {
            View view=owner.get();if(view==null)return false;
            if(fileIcon!=null)fileIcon.syncCard(view);
            float density=view.getResources().getDisplayMetrics().density;
            boolean nextDark=SettingsTheme.isDark(view.getContext());
            float nextRadius=(voice?voiceCorner:sticker?stickerCorner:corner)*density;
            int nextGroup=ChatMessageGrouping.position(view);
            if(groupPosition!=nextGroup){groupPosition=nextGroup;appliedRevision=-1;view.invalidateOutline();}
            if(radius!=nextRadius){radius=nextRadius;view.invalidateOutline();}
            if(view.getOutlineProvider()!=outline){originalOutline=view.getOutlineProvider();originalClip=view.getClipToOutline();view.setOutlineProvider(outline);}
            if(!view.getClipToOutline())view.setClipToOutline(true);
            View touch=pressTarget.get();
            if(touch!=null&&touch.getForeground()!=press){originalForeground=touch.getForeground();touch.setForeground(press);}
            press.pill(0,0,view.getWidth(),view.getHeight(),radius,nextDark,density);
            float top=ChatMessageGrouping.top(groupPosition,radius,density),bottom=ChatMessageGrouping.bottom(groupPosition,radius,density);
            press.verticalCorners(top,bottom);
            if(image||sticker)return alignImage(nextOutgoing);
            if(voice)clearVoiceLayers(view);
            else clearContainers(view,view,0,new int[]{0});
            if(written!=null&&view.getBackground()!=written){originalBackground=view.getBackground();appliedRevision=-1;}
            if(appliedRevision!=revision||materialRevision!=GlassMaterialSettings.revision()||dark!=nextDark||outgoing!=nextOutgoing) {
                if(glass!=null){glass.dispose();glass=null;}
                dark=nextDark;outgoing=nextOutgoing;
                int mode=ChatGlassSurface.mode(material),blur=ChatGlassSurface.blurRadiusDp(material,mode);
                Drawable fill;
                if(mode==ChatGlassSurface.PLAIN) {
                    GradientDrawable solid=new GradientDrawable();ChatMessageGrouping.radii(corners,top,bottom);solid.setCornerRadii(corners);solid.setColor(voice&&outgoing?(dark?0xFF2AA146:0xFF95EC69):(dark?0xFF242424:0xFFF7F7F7));fill=solid;
                } else {
                    int tint=LiquidGlassLayer.tintAlpha(ChatGlassSurface.opacity(material),mode==ChatGlassSurface.LIQUID,blur);
                    glass=new BubbleLiveGlass(view,mode==ChatGlassSurface.LIQUID,radius,blur*density,tint,dark,density,outgoing).material(material);
                    fill=glass;
                }
                written=fill;
                background(view,written);
                appliedRevision=revision;materialRevision=GlassMaterialSettings.revision();
            }
            if(glass!=null)glass.update();
            return false;
        }

        private void clearVoiceLayers(View shell) {
            if(shell.getId()!=VOICE_SHELL)return;
            for(int id:new int[]{VOICE_IDLE,VOICE_PLAYING}){
                View layer=shell.findViewById(id);
                if(layer==null||layer.getParent()!=shell)continue;
                Cleared saved=null;
                for(Cleared item:cleared)if(item.view.get()==layer){saved=item;break;}
                if(saved==null){saved=new Cleared(layer);cleared.add(saved);}
                // Playback swaps only the background; keep compound waveform drawables and padding.
                saved.apply(layer);
            }
        }

        private boolean alignImage(boolean outgoing) {
            View shell=owner.get();
            View imageView=shell!=null&&shell.getParent() instanceof View?(View)shell.getParent():null;
            View strip=imageView!=null&&imageView.getParent() instanceof View?(View)imageView.getParent():null;
            View column=strip!=null&&strip.getParent() instanceof View?(View)strip.getParent():null;
            // Verified e1i/e1y host layouts: incoming image owns a 5dp left margin;
            // outgoing image strip owns a 5dp right margin inside the aligned content column.
            View target=imageView!=null&&named(imageView,"ChattingImgMvvmView")
                    && column!=null&&column.getId()==IMAGE_COLUMN ? (outgoing?strip:imageView) : null;
            if(sticker&&shell!=null){
                // e1h/e1x and ut/wd put 5dp margins on the emoji entry itself.
                target=imageView!=null&&named(imageView,"ChattingEmojiMvvmView")?imageView:shell;
                if(target.getId()!=IMAGE_ENTRY)target=null;
            }
            if(target==null||!(target.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)){
                return restoreImageMargin();
            }
            boolean changed = false;
            if(imageMarginView==null||imageMarginView.get()!=target||imageMarginRight!=outgoing){
                changed = restoreImageMargin();
                imageMarginView=new WeakReference<>(target);imageMarginRight=outgoing;
                ViewGroup.MarginLayoutParams params=(ViewGroup.MarginLayoutParams)target.getLayoutParams();
                imageMarginOriginal=outgoing?params.rightMargin:params.leftMargin;
            }
            ViewGroup.MarginLayoutParams params=(ViewGroup.MarginLayoutParams)target.getLayoutParams();
            int current=outgoing?params.rightMargin:params.leftMargin;
            if(current!=0){
                imageMarginOriginal=current;
                if(outgoing)params.rightMargin=0;else params.leftMargin=0;
                target.setLayoutParams(params);
                changed = true;
            }
            return changed;
        }

        private boolean restoreImageMargin() {
            boolean changed = false;
            View target=imageMarginView==null?null:imageMarginView.get();
            if(target!=null&&target.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){
                ViewGroup.MarginLayoutParams params=(ViewGroup.MarginLayoutParams)target.getLayoutParams();
                int current=imageMarginRight?params.rightMargin:params.leftMargin;
                if(current==0&&imageMarginOriginal!=0){
                    if(imageMarginRight)params.rightMargin=imageMarginOriginal;else params.leftMargin=imageMarginOriginal;
                    target.setLayoutParams(params);
                    changed = true;
                }
            }
            imageMarginView=null;
            return changed;
        }

        @Override public void onMotion(float scale,float strength) {
            View view=owner.get();if(view==null)return;
            if(scale!=1f){view.setPivotX(view.getWidth()/2f);view.setPivotY(view.getHeight()/2f);}
            view.setScaleX(scaleX*scale);view.setScaleY(scaleY*scale);
            if(scale==1f){view.setPivotX(pivotX);view.setPivotY(pivotY);}
            view.invalidate();
        }

        void clearContainers(View root,View node,int depth,int[] count) {
            if(!(node instanceof ViewGroup)||depth>10||++count[0]>100)return;
            if(node!=root&&node.getWidth()>=root.getWidth()*.7f&&node.getBackground()!=null) {
                Cleared saved=null;
                for(Cleared item:cleared)if(item.view.get()==node){saved=item;break;}
                if(saved==null){saved=new Cleared(node);cleared.add(saved);}
                saved.apply(node);
            }
            ViewGroup group=(ViewGroup)node;
            for(int i=0;i<group.getChildCount();i++)clearContainers(root,group.getChildAt(i),depth+1,count);
        }

        boolean restore() {
            if(fileIcon!=null)fileIcon.restore();
            View view=owner.get();
            boolean layoutChanged = restoreImageMargin();
            press.stop();press.setListener(null);
            View touch=pressTarget.get();
            if(touch!=null&&touch.getForeground()==press)touch.setForeground(originalForeground);
            if(view!=null) {
                PRESS_TARGETS.remove(view);
                if(written!=null&&view.getBackground()==written)background(view,originalBackground);
                if(view.getOutlineProvider()==outline){view.setOutlineProvider(originalOutline);view.setClipToOutline(originalClip);}
            }
            for(Cleared item:cleared)item.restore();cleared.clear();
            if(glass!=null){glass.dispose();glass=null;}
            return layoutChanged;
        }
    }

    private static final class Cleared {
        final WeakReference<View> view;
        final Drawable transparent=new ColorDrawable(0);
        Drawable original;
        Cleared(View view){this.view=new WeakReference<>(view);original=view.getBackground();}
        void apply(View target){if(target.getBackground()!=transparent){original=target.getBackground();background(target,transparent);}}
        void restore(){View target=view.get();if(target!=null&&target.getBackground()==transparent)background(target,original);}
    }
}
