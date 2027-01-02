package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.widget.ActionBarContainer;
import androidx.appcompat.widget.ActionBarOverlayLayout;
import androidx.appcompat.widget.Toolbar;
import com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI;
import com.tencent.mm.ui.FrostedContentView;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.ui.base.CustomViewPager;
import com.tencent.mm.ui.conversation.ConversationListView;
import com.tencent.mm.ui.widget.imageview.WeImageView;
import dev.weliquid.xposed.XposedBridge;

/** Same full-window content / status-padding / native action geometry as the device dump. */
public final class MomentsTopBarChecks {
    static int assertions;
    static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }

    public static void main(String[] args) throws Throwable {
        if (args.length == 1 && "reader".equals(args[0])) {
            NativeTopBarCards.initReader();
            readerProcess();
            System.out.println("PASS isolated reader process (" + assertions + " assertions)");
            return;
        }
        ImproveSnsTimelineUI activity = new ImproveSnsTimelineUI();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        ActionBarContainer bar = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
        WeImageView arrow = new WeImageView(activity); arrow.setImageDrawable(new ColorDrawable(-1));
        WeImageView camera = new WeImageView(activity); camera.setImageDrawable(new ColorDrawable(-1));
        TextView title = new TextView(activity); title.setId(android.R.id.text1); title.setText("Moments");
        title.setTextColor(0xFF2468AC); title.setAlpha(0f);
        int[] clicks = new int[3];
        back.setOnClickListener(v -> clicks[0]++);
        camera.setOnClickListener(v -> clicks[1]++);
        camera.setOnLongClickListener(v -> { clicks[2]++; return true; });
        decor.addView(content); decor.addView(bar); bar.addView(toolbar);
        toolbar.addView(back); toolbar.addView(camera); toolbar.addView(title); back.addView(arrow);
        decor.layout(0,0,1200,2670); content.layout(0,0,1200,2670); bar.layout(0,0,1200,278);
        toolbar.layout(0,134,1200,278); back.layout(0,0,120,144); arrow.layout(24,0,96,144);
        camera.layout(1032,0,1200,144); title.layout(523,0,676,144); decor.attach();
        camera.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        Drawable nativeToolbar = new ColorDrawable(0x11223344), nativeBar = new ColorDrawable(0x55667788);
        toolbar.setBackground(nativeToolbar); bar.setBackground(nativeBar);
        ColorFilter hostFilter = new ColorFilter(); arrow.setColorFilter(hostFilter);
        activity.getWindow().setStatusBarColor(0xFFAABBCC);

        check(MomentsTopBarCards.findToolbar(decor) == toolbar, "find unique real toolbar outside the content tree");
        check(MomentsTopBarCards.actions(toolbar)[1] == camera, "preserve native long-click camera action");
        MomentsTopBarCards.Session session = new MomentsTopBarCards.Session(activity, toolbar);
        session.cards.configure(ChatGlassSurface.PLAIN, 8, true);
        session.sync();
        check(title.getAlpha() == 0f, "expanded cover keeps native title hidden");
        check(title.getTextColors().getDefaultColor() == 0xFF191919, "light gradient gets readable title color");
        check(arrow.getIconColor() == 0xFF191919, "native return icon matches the material");
        check(camera.getAlpha() == 1f && camera.getLayerType() == View.LAYER_TYPE_SOFTWARE
                        && ((ColorDrawable)camera.getDrawable()).getColor() == 0,
                "native camera keeps accessibility visibility, gestures and its original layer type");
        check(session.cards.left.left == 36 && session.cards.right.right == 1164, "both cards use 12dp outer margins");
        check(session.cards.left.height() == 120 && session.cards.right.height() == 120, "cards fit the 48dp toolbar with breathing room");
        float leftTranslation = back.getTranslationX(), rightTranslation = camera.getTranslationX();
        int colorWrites = camera.colorWrites;
        for (int i=0;i<10;i++) session.sync();
        check(camera.colorWrites == colorWrites, "stable icon state never invalidates every frame");
        check(back.getTranslationX() == leftTranslation && camera.getTranslationX() == rightTranslation, "repeated frames do not accumulate translation");
        check(!bar.getClipChildren() && !bar.getClipToPadding(), "gradient reaches the status bar beyond toolbar bounds");
        check(decor.getClipChildren() && decor.getClipToPadding(), "Moments keeps window clipping");
        session.cards.draw(new Canvas());
        check(session.cards.cameraGlyph != null && session.cards.glyphColor == 0xFF191919,
                "camera glyph is drawn by the independent card layer");
        check(session.cards.band.top == -134 && session.cards.band.bottom == 194, "progressive band covers window top through 1.18 bar heights");
        check(session.cards.bandBackdrop.source == content && session.cards.bandBackdrop.running, "plain cards still sample the sibling content for blur");
        session.cards.configure(ChatGlassSurface.PLAIN, 8, false);
        check(!session.cards.bandBackdrop.running, "disabling blur releases the private sampler");
        session.cards.configure(ChatGlassSurface.PLAIN, 8, true); session.cards.draw(new Canvas());
        check(session.cards.bandBackdrop.source == content && session.cards.bandBackdrop.running, "re-enabling blur restores its explicit content source");
        session.cards.configure(ChatGlassSurface.LIQUID, 8, true);
        check(!session.cards.bandBackdrop.running, "glass material does not keep the redundant sampler");

        Drawable scrolledBar = new ColorDrawable(-1);
        Drawable outlinedCamera = new ColorDrawable(0xFFFFFFFF);
        bar.setBackground(scrolledBar); camera.setImageDrawable(outlinedCamera); camera.setColorFilter(hostFilter);
        arrow.setIconColor(-1); camera.setIconColor(-1);
        camera.setEnableColorFilter(false); camera.setClearColorFilter(true);
        title.setAlpha(0.65f); session.sync();
        check(!camera.p && camera.o, "native drawable filter flags keep the host's semantics");
        Drawable moduleCamera = session.cards.cameraGlyph;
        check(camera.getDrawable() != outlinedCamera && camera.getAlpha() == 1f,
                "host can replace its SVG without changing the visible card glyph or click target");
        for (int i=0;i<10;i++) session.sync();
        check(session.cards.cameraGlyph == moduleCamera, "stable frames reuse the camera glyph");
        check(arrow.getIconColor() == 0xFF191919 && camera.getIconColor() == -1, "scroll keeps back tint and native camera state separate");
        check(bar.getBackground() == null && toolbar.getBackground() == session.cards, "scroll/unread native background writes get redressed");
        check(title.getAlpha() == 0.65f, "transition keeps native title alpha");
        check(session.cards.glyphColor == 0xFF191919, "replacement camera stays readable on light material");
        back.performClick(); camera.performClick(); camera.performLongClick();
        check(clicks[0] == 1 && clicks[1] == 1 && clicks[2] == 1, "back, camera, long-press still invoke original actions");
        SettingsTheme.dark = true; session.sync(); session.cards.draw(new Canvas());
        check(session.cards.glyphColor == 0xFFF2F2F2, "night material gets light camera glyphs");
        SettingsTheme.dark = false; session.sync();
        session.dispose(); session.dispose();
        check(toolbar.getBackground() == nativeToolbar && bar.getBackground() == scrolledBar, "release restores latest host background");
        check(back.getTranslationX() == 0f && camera.getTranslationX() == 0f, "release restores hit-target positions");
        check(camera.getColorFilter() == hostFilter && arrow.getColorFilter() == hostFilter, "release restores native image filters");
        check(camera.getIconColor() == -1 && arrow.getIconColor() == -1, "release restores the host's latest native icon color");
        check(!camera.p && camera.o && camera.getLayerType() == View.LAYER_TYPE_SOFTWARE, "release keeps native flags and restores original layer type");
        check(camera.getDrawable() == outlinedCamera, "release restores the host's latest camera resource");
        check(camera.getAlpha() == 1f, "release reveals native camera again");
        check(title.getTextColors().getDefaultColor() == 0xFF2468AC && title.getAlpha() == 0.65f, "release restores title colors without touching native fade");
        check(bar.getClipChildren() && bar.getClipToPadding(), "release restores ancestor clipping");
        check(toolbar.getViewTreeObserver().listeners.isEmpty(), "release removes pre-draw observer");
        check(activity.getWindow().getStatusBarColor() == 0xFFAABBCC, "release restores status bar color");

        MomentsTopBarCards.init(MomentsTopBarChecks.class.getClassLoader());
        XposedBridge.invoke(activity, "setActionbarFrosted", new Class<?>[]{boolean.class,int.class,int.class,int.class}, true,0,0,45);
        XposedBridge.invoke(activity, "onResume", new Class<?>[0]); Handler.drain();
        check(!activity.frosted, "resume suppresses native flat frosted layer");
        XposedBridge.invoke(activity, "setActionbarFrosted", new Class<?>[]{boolean.class,int.class,int.class,int.class}, true,0,0,100);
        check(!activity.frosted, "scrolled native frosted request stays off while dressed");
        XposedBridge.invoke(activity, "onPause", new Class<?>[0]);
        check(!activity.frosted, "pause keeps Moments floating cards active across forward navigation");
        check(!toolbar.getViewTreeObserver().listeners.isEmpty(), "pause keeps Moments session observer attached");
        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        check(activity.frosted && activity.frostAlpha == 100, "destroy restores latest requested native frosted state");
        check(toolbar.getViewTreeObserver().listeners.isEmpty(), "destroy releases session observer");
        Activity unrelated = new Activity(); XposedBridge.invoke(unrelated, "onResume", new Class<?>[0]); Handler.drain();
        check(unrelated.getWindow().getDecorView().getViewTreeObserver().listeners.isEmpty(), "other activities are untouched");
        nativeBarsOpaque();
        personalMomentsBar();
        fileReceiptAndArchive();
        previewBars();
        packageReceiptAction();
        nativeBarsOverlay(new Activity(), false);
        nativeBarsOverlay(new com.tencent.mm.plugin.subapp.ui.gallery.GestureGalleryUI(), true);
        var picker = new com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI();
        ViewGroup pickerRoot = (ViewGroup) picker.getWindow().getDecorView();
        Toolbar pickerBar = new Toolbar(picker);
        pickerRoot.addView(pickerBar);
        pickerRoot.attach();
        XposedBridge.invoke(picker, "onPostResume", new Class<?>[0]);
        check(pickerBar.getViewTreeObserver().listeners.isEmpty(), "photo picker keeps native layout during selection");
        nativeBarsPromotedOverlay();
        nativeBarsSafeFallbacks();
        nativeBarsFrostedAndChromePromotion();
        nativeBarsEmbeddedCustomBarPromotion();
        permissionToolbarDiscovery();
        embeddedFriendsToolbar();
        chatInfoFirstFrame(new com.tencent.mm.ui.SingleChatInfoUI());
        chatInfoFirstFrame(new com.tencent.mm.chatroom.ui.ChatroomInfoUI());
        vasActivityNestedToolbar();
        nativeBarsTransientHidePreservesCards();
        nativeBarsEdgeToEdgeStatusBarExtension();
        homeTopBarCards();
        homeTopBarAlignsWithGroupCard();
        homeContactsDiscoverResumeNoJump();
        homeTopBarTitleNoFlash();
        homeTopBarStableOnSidebarScaleAndPullDown();
        unifiedPressFeedbackAcrossTopBars();
        notificationChatGuards();
        nativeBarsTopAnchoringAndGuards();
        System.out.println("PASS: Moments, standard, and home top bars, geometry, icon centering and restore ("+assertions+" assertions; host doubles, no GPU claim)");
    }

    private static void personalMomentsBar() {
        Activity activity = new com.tencent.mm.plugin.sns.ui.SnsUserUI();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup root = (ViewGroup)activity.getWindow().getDecorView();
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        android.widget.ListView posts = new android.widget.ListView(activity); content.addView(posts);
        ActionBarContainer container = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity); container.addView(toolbar);
        WeImageView back = new WeImageView(activity), camera = new WeImageView(activity);
        back.setImageDrawable(new ColorDrawable(-1)); camera.setImageDrawable(new ColorDrawable(-1));
        back.setClickable(true); camera.setClickable(true); toolbar.addView(back); toolbar.addView(camera);
        root.addView(content); root.addView(container);
        root.layout(0,0,1200,2670); content.layout(0,0,1200,2670); posts.layout(0,0,1200,2670);
        container.layout(0,0,1200,278); toolbar.layout(0,134,1200,278);
        back.layout(0,0,144,144); camera.layout(1056,0,1200,144); root.attach();
        NativeTopBarCards.Dressing dressing = new NativeTopBarCards.Dressing(activity, toolbar, content);
        dressing.update(java.util.List.of(back,camera));
        check(dressing.overlay && !dressing.promoted && posts.getPaddingTop() == 0,
                "personal cover stays under toolbar without list promotion");
        container.setBackground(new ColorDrawable(-1));
        toolbar.setBackground(new ColorDrawable(-1));
        dressing.update(java.util.List.of(back,camera));
        check(dressing.overlay && !dressing.promoted && posts.getPaddingTop() == 0 && content.getTop() == 0,
                "native white fill on scroll never shifts personal cover");
        check(back.getIconColor() == 0xff202124 && camera.getIconColor() == 0xff202124,
                "personal topbar native icons contrast with light glass");
        dressing.dispose();
        check(back.getIconColor() == -1 && camera.getIconColor() == -1,
                "personal topbar restores original native icon colors");
    }

    private static void fileReceiptAndArchive() throws Throwable {
        Activity a = new com.tencent.mm.ui.chatting.AppAttachNewDownloadUI();
        a.getResources().getDisplayMetrics().density = 1f;
        ViewGroup root = (ViewGroup) a.getWindow().getDecorView();
        LinearLayout body = new LinearLayout(a), info = new LinearLayout(a);
        body.setId(android.R.id.content);
        body.setOrientation(LinearLayout.VERTICAL); info.setOrientation(LinearLayout.VERTICAL);
        ImageView icon = new ImageView(a), back = new ImageView(a), more = new ImageView(a);
        TextView name = new TextView(a), size = new TextView(a), warning = new TextView(a);
        StateListDrawable nativeName = new StateListDrawable();
        nativeName.addState(new int[0], new ColorDrawable(0xFFFFFFFF));
        name.setBackground(nativeName);
        name.setOnLongClickListener(v -> true);
        name.setPadding(4,2,4,2);
        Toolbar bar = new Toolbar(a);
        root.addView(body); root.addView(bar); bar.addView(back); bar.addView(more);
        back.setClickable(true); more.setClickable(true);
        back.setImageDrawable(new ColorDrawable(-1)); more.setImageDrawable(new ColorDrawable(-1));
        body.addView(info); info.addView(icon); info.addView(name); info.addView(size); body.addView(warning);
        root.layout(0,0,400,900); bar.layout(0,44,400,92);
        back.layout(0,0,44,48); more.layout(344,0,400,48);
        body.layout(0,92,400,900); body.setPadding(1,2,3,6);
        info.layout(0,0,400,600); icon.layout(168,80,232,144);
        name.layout(24,168,376,222); size.layout(80,240,320,268);
        root.insets = new android.view.WindowInsets(); root.insets.nav = 24; root.attach();
        FeedCards.image = new ImageView(a);
        bar.setBackground(new ColorDrawable(-1));
        XposedBridge.invoke(a,"onPostResume",new Class<?>[0]);
        NativeTopBarCards.Dressing receipt = (NativeTopBarCards.Dressing) bar.getBackground();
        check(receipt.overlay && !receipt.fixedGradient && !receipt.promoted && body.getTop() == 92,
                "wallpaper replaces the white receipt toolbar immediately without moving content");
        FeedCards.image = null;
        XposedBridge.invoke(a,"onPostResume",new Class<?>[0]);
        check(bar.getBackground() instanceof NativeTopBarCards.Dressing
                && ((NativeTopBarCards.Dressing)bar.getBackground()).buttons.size()==2,
                "file receipt opts in both native actions despite chatting package");
        check(body.getPaddingBottom()==32 && body.getPaddingLeft()==1 && body.getPaddingTop()==2,
                "receipt clears gesture area with breathing room, preserving other padding");
        Canvas canvas = new Canvas(); info.getBackground().draw(canvas);
        check(canvas.roundRects.get(0).top==56 && canvas.roundRects.get(0).bottom==292,
                "summary wraps actual icon, multiline name and file size");
        StateListDrawable feedback = (StateListDrawable) name.getBackground();
        check(((ColorDrawable)feedback.forState(0)).getColor()==0,
                "filename rests directly on the card without an opaque rectangle");
        check(((GradientDrawable)feedback.forState(android.R.attr.state_pressed)).radius==8f
                        && name.performLongClick() && name.getPaddingTop()==2 && name.getPaddingLeft()==4,
                "rounded filename feedback preserves long press and padding");
        int writes = name.backgroundWrites;
        size.setVisibility(View.GONE); root.getViewTreeObserver().global();
        check(name.getBackground()==feedback && name.backgroundWrites==writes,
                "repeated layouts reuse the filename selector");
        canvas = new Canvas(); info.getBackground().draw(canvas);
        check(canvas.roundRects.get(0).bottom==246 && body.getPaddingBottom()==32,
                "hidden size shrinks card without accumulating bottom insets");
        body.layout(0,92,400,876); root.getViewTreeObserver().global();
        check(body.getPaddingBottom()==8,"already inset page only needs residual spacing");
        body.setPadding(1,2,3,14); root.getViewTreeObserver().global();
        check(body.getPaddingBottom()==14,"larger new host padding is retained");
        root.insets.nav=48; root.getViewTreeObserver().global();
        check(body.getPaddingBottom()==32,"navigation height changes re-evaluate remaining space");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED,false);
        NativeTopBarCards.refresh(); Handler.drain();
        check(info.getBackground()==null && body.getPaddingBottom()==14 && root.getViewTreeObserver().globals.isEmpty(),
                "disable restores latest host values and unregisters geometry observer");
        check(name.getBackground()==nativeName,"disable restores original filename selector");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED,true);
        NativeTopBarCards.refresh(); Handler.drain();
        check(body.getPaddingBottom()==32 && info.getBackground()!=null,"re-enable restores receipt styling");
        LinearLayout download = new LinearLayout(a), alternate = new LinearLayout(a);
        download.setOrientation(LinearLayout.VERTICAL); alternate.setOrientation(LinearLayout.VERTICAL);
        download.addView(alternate); download.addView(new TextView(a));
        alternate.addView(new ImageView(a)); alternate.addView(new TextView(a)); alternate.addView(new TextView(a));
        Drawable nativeBackground = new ColorDrawable(0xFF202020);
        alternate.setBackground(nativeBackground);
        alternate.getChildAt(1).setBackground(nativeName);
        root.addView(download); download.layout(0,92,400,900); download.attach();
        body.setVisibility(View.GONE); root.getViewTreeObserver().global();
        check(body.getPaddingBottom()==14 && info.getBackground()==null && download.getPaddingBottom()==56,
                "changing the active transfer state moves bottom spacing to the visible column");
        check(alternate.getBackground()==nativeBackground, "never replace an existing summary background");
        check(name.getBackground()==nativeName && alternate.getChildAt(1).getBackground()==nativeName,
                "only the active WeLiquid card changes filename styling");
        download.setVisibility(View.GONE); body.setVisibility(View.VISIBLE); root.getViewTreeObserver().global();
        check(download.getPaddingBottom()==0 && body.getPaddingBottom()==32,
                "switching back restores the original download column");
        Drawable replacement = new ColorDrawable(0xFF222222);
        name.setBackground(replacement);
        XposedBridge.invoke(a,"onDestroy",new Class<?>[0]);
        check(name.getBackground()==replacement,"teardown preserves a later host background");
        check(body.getPaddingBottom()==14 && info.getBackground()==null,"destroy restores receipt");

        Activity lite = new com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI();
        lite.getResources().getDisplayMetrics().density=3f;
        ViewGroup decor = (ViewGroup)lite.getWindow().getDecorView();
        ViewGroup flutter = new ViewGroup(lite); flutter.setId(android.R.id.content); decor.addView(flutter);
        decor.layout(0,0,1200,2670); flutter.layout(0,0,1200,2670); decor.attach();
        SystemBarsCoordinator.forcedTop=134;
        lite.getIntent().putExtra("page","pages/archiveLocal");
        check(!AttachmentPageStyle.isLitePreview(lite),"unrelated lite app cannot claim the archive route");
        lite.getIntent().putExtra("LiteAppId","wxalite1bb2f5d7cc00eda04a5fa173bf6643b8");
        XposedBridge.invoke(lite,"onPostResume",new Class<?>[0]);
        XposedBridge.invoke(lite,"onPostResume",new Class<?>[0]);
        check(flutter.getOverlay().items.size()==1 && flutter.getChildCount()==0,
                "one drawable with no input target even across resumes");
        canvas=new Canvas(); flutter.getOverlay().items.get(0).draw(canvas);
        check(canvas.roundRects.size()==4 && canvas.roundRects.get(0).centerY()==200
                && canvas.roundRects.get(2).centerX()==1116,"archive rings align with Flutter title actions");
        flutter.layout(0,134,900,2670); decor.getViewTreeObserver().global();
        canvas=new Canvas(); flutter.getOverlay().items.get(0).draw(canvas);
        check(canvas.roundRects.get(0).centerY()==66 && canvas.roundRects.get(2).centerX()==816,
                "inset Flutter root after resize does not double the status inset");
        lite.getIntent().putExtra("page","pages/markdown");
        XposedBridge.invoke(lite,"onPostResume",new Class<?>[0]);
        check(flutter.getOverlay().items.size()==1 && flutter.getOverlay().items.get(0).getBounds().bottom==156,
                "Markdown retains native touch routing, with fade beyond the action row");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE,false);
        NativeTopBarCards.refresh(); Handler.drain();
        check(flutter.getOverlay().items.size()==1 && flutter.getOverlay().items.get(0).getBounds().bottom==132,
                "gradient can be disabled independently of LiteApp buttons");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE,true);
        lite.getIntent().putExtra("page","pages/home");
        XposedBridge.invoke(lite,"onPostResume",new Class<?>[0]);
        check(flutter.getOverlay().items.isEmpty() && decor.getViewTreeObserver().globals.isEmpty(),
                "a different route on the same activity drops archive chrome");
        XposedBridge.invoke(lite,"onDestroy",new Class<?>[0]);
        SystemBarsCoordinator.forcedTop=0;
    }

    private static void readerProcess() throws Throwable {
        for (Activity activity : new Activity[]{new Activity(), new com.tencent.mm.pluginsdk.ui.tools.MiniQBReaderUI()}) {
            activity.getResources().getDisplayMetrics().density = 1f;
            ViewGroup root = (ViewGroup)activity.getWindow().getDecorView();
            ViewGroup row = new ViewGroup(activity);
            ImageView back = new ImageView(activity), more = new ImageView(activity);
            root.addView(row); row.addView(back); row.addView(more);
            back.setImageDrawable(new ColorDrawable(-1)); more.setImageDrawable(new ColorDrawable(-1));
            root.layout(0,0,400,900); row.layout(0,32,400,80);
            back.layout(0,0,44,48); more.layout(356,0,400,48);
            back.setClickable(true); root.attach();
            check(NativeTopBarCards.findPreviewBar(root)==null,"do not treat an in-document image as an action");
            more.setClickable(true);
            check(NativeTopBarCards.findPreviewBar(root)==row,"recognize custom reader controls");
            XposedBridge.invoke(activity,"onPostResume",new Class<?>[0]);
            boolean reader = activity instanceof com.tencent.mm.pluginsdk.ui.tools.MiniQBReaderUI;
            check((row.getBackground() instanceof NativeTopBarCards.Dressing)==reader,"only MiniQB is decorated in tools");
            XposedBridge.invoke(activity,"onDestroy",new Class<?>[0]);
            check(row.getBackground()==null,"reader restores the original background");
        }
    }

    private static void previewBars() throws Throwable {
        Activity a = new com.tencent.mm.ui.chatting.gallery.ImageGalleryUI();
        ViewGroup root = (ViewGroup)a.getWindow().getDecorView();
        ViewGroup layer = new ViewGroup(a), back = new ViewGroup(a), frame = new ViewGroup(a);
        View top = new View(a);
        layer.setId(0x7f09177b); back.setId(0x7f091766); top.setId(0x7f091779);
        Drawable shade = new ColorDrawable(-1), button = new ColorDrawable(-2);
        top.setBackground(shade); frame.setBackground(button);
        int[] taps = {0}; back.setOnClickListener(v -> taps[0]++);
        root.addView(layer); layer.addView(top); layer.addView(back); back.addView(frame);
        frame.addView(new ImageView(a)); root.layout(0,0,400,900); root.attach();
        XposedBridge.invoke(a,"onPostResume",new Class<?>[0]);
        check(frame.getBackground() instanceof GradientDrawable && top.getBackground()!=shade
                && back.performClick() && taps[0]==1, "gallery layer keeps the native back callback");
        int writes = frame.backgroundWrites;
        root.getViewTreeObserver().global();
        check(frame.backgroundWrites==writes,"unchanged gallery does not rewrite chrome");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE,false);
        NativeTopBarCards.refresh(); Handler.drain();
        check(top.getBackground()==shade && frame.getBackground()!=button,"restore only the gradient");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE,true);
        NativeTopBarCards.refresh(); Handler.drain();
        Drawable newer = new ColorDrawable(-3); top.setBackground(newer);
        XposedBridge.invoke(a,"onDestroy",new Class<?>[0]);
        check(top.getBackground()==newer && frame.getBackground()==button
                && root.getViewTreeObserver().globals.isEmpty(),"gallery restores only owned backgrounds and listeners");

        Activity reader = new com.tencent.mm.pluginsdk.ui.tools.MiniQBReaderUI();
        reader.getResources().getDisplayMetrics().density=1f;
        root = (ViewGroup)reader.getWindow().getDecorView();
        Toolbar bar = new Toolbar(reader); root.addView(bar);
        ImageView left = new ImageView(reader), right = new ImageView(reader);
        bar.addView(left); bar.addView(right); left.setClickable(true); right.setClickable(true);
        left.setImageDrawable(new ColorDrawable(-1)); right.setImageDrawable(new ColorDrawable(-1));
        root.layout(0,0,400,900); bar.layout(0,32,400,80);
        left.layout(0,0,48,48); right.layout(352,0,400,48);
        bar.setBackground(new ColorDrawable(-1)); root.attach();
        XposedBridge.invoke(reader,"onPostResume",new Class<?>[0]);
        NativeTopBarCards.Dressing style = (NativeTopBarCards.Dressing)bar.getBackground();
        style.draw(new Canvas());
        check(style.buttons.size()==2 && style.band.draws==1 && style.band.top==-32 && style.band.bottom>48,
                "fixed document toolbar uses two buttons and a gradient without moving the document");
        XposedBridge.invoke(reader,"onDestroy",new Class<?>[0]);
    }

    private static void packageReceiptAction() {
        Activity activity = new com.tencent.mm.ui.chatting.AppAttachNewDownloadUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        LinearLayout column = new LinearLayout(activity), info = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL); info.setOrientation(LinearLayout.VERTICAL);
        TextView file = new TextView(activity), status = new TextView(activity), notice = new TextView(activity);
        TextView blocked = new TextView(activity);
        Button other = new Button(activity), browser = new Button(activity);
        root.addView(column); column.addView(info);
        ImageView icon = new ImageView(activity);
        Drawable unknown = new ColorDrawable(-1);
        icon.setImageDrawable(unknown);
        info.addView(icon); info.addView(file); info.addView(new TextView(activity));
        column.addView(status); column.addView(notice); column.addView(blocked);
        column.addView(browser); column.addView(other);
        String warning = "安装未知来源的应用可能会造成你的个人隐私泄漏，或者影响财产安全。";
        file.setText("YuanADB.apk.1"); status.setText("已接收"); notice.setText(warning);
        blocked.setText("此文件已被用户投诉并核实存在安全风险，无法接收。"); blocked.setVisibility(View.GONE);
        browser.setText("用QQ浏览器打开"); browser.setVisibility(View.GONE);
        other.setText("用其他应用打开"); other.setVisibility(View.GONE);
        other.setId(0x7f091a89);
        root.layout(0,0,400,900); column.layout(0,80,400,900); root.attach();
        AttachmentPageStyle style = new AttachmentPageStyle(root,false);
        style.setEnabled(true);
        Drawable apkIcon = icon.getDrawable();
        other.setVisibility(View.VISIBLE);
        style.onPreDraw();
        check(GlassAction.lastShown == other, "late open-with action binds before paint without scroll or layout");
        other.setVisibility(View.GONE);
        check(apkIcon instanceof FileIcon && ((FileIcon)apkIcon).data==FileIconData.APK,
                "numeric APK suffix gets an Android mark");
        style.onGlobalLayout();
        check(icon.getDrawable()==apkIcon && apkIcon.getIntrinsicHeight()==unknown.getIntrinsicHeight()
                && apkIcon.getIntrinsicWidth()==unknown.getIntrinsicWidth(), "same icon and geometry on subsequent layouts");
        check(other.getVisibility()==View.GONE && warning.equals(notice.getText()),
                "no substitute action without a native listener");
        int[] calls = {0};
        other.setOnClickListener(v -> calls[0]++);
        other.setEnabled(false); style.onGlobalLayout();
        check(other.getVisibility()==View.GONE && !other.isEnabled(), "never enable a disabled action");
        other.setEnabled(true); status.setText("接收中"); style.onGlobalLayout();
        check(other.getVisibility()==View.GONE && warning.equals(notice.getText()), "ignore incomplete downloads");
        status.setText("已接收"); style.onGlobalLayout(); style.onGlobalLayout();
        check(other.isShown() && "未知来源应用".contentEquals(notice.getText()) && calls[0]==0,
                "received apk.1 shows the existing button and a short warning without launching anything");
        check(other.performClick() && calls[0]==1 && browser.getVisibility()==View.GONE,
                "the user's tap reaches the original open-with callback once");
        blocked.setVisibility(View.VISIBLE); style.onGlobalLayout();
        check(!other.isShown() && warning.equals(notice.getText()) && blocked.isShown(),
                "a separate verified risk message suspends the shortcut");
        blocked.setVisibility(View.GONE);
        for (String filename : new String[]{"sample.apk","sample.APK.12","some.file.apk.1"}) {
            file.setText(filename); style.onGlobalLayout();
            check(other.isShown() && "未知来源应用".contentEquals(notice.getText()),"package receipt " + filename);
        }
        for (String filename : new String[]{"sample.apk.pdf","sample.zip","sample.apk.1.png","sample.docx","sample.apkx"}) {
            file.setText(filename); style.onGlobalLayout();
            check(icon.getDrawable()==unknown, "native file icon kept for " + filename);
            check(!other.isShown() && warning.equals(notice.getText()),"native preview remains untouched for " + filename);
        }
        icon.source=5;
        file.setText("video.ts"); style.onGlobalLayout();
        check(icon.getDrawable()==unknown, "a recognized host resource wins over the extension");
        icon.source=2;
        file.setText("new.apk"); style.onGlobalLayout();
        check(icon.getDrawable() instanceof FileIcon, "generic dark receipt after a recognized file");
        notice.setText("文件已过期"); style.onGlobalLayout();
        check(!other.isShown() && "文件已过期".contentEquals(notice.getText()), "host expiration message wins");
        notice.setText(warning); style.onGlobalLayout(); style.setEnabled(false);
        check(icon.getDrawable()==unknown, "disabling receipt style restores the native icon");
        for (String ext : new String[]{"doc","xlsx","ppt","pdf","txt","md","epub","ofd","zip","rar","png","mp4","mp3","unknown",""}) {
            check(FileIcon.resolve("file."+ext)==null, "no replacement for " + ext);
        }
        check(FileIcon.resolve("source.TAR.GZ")==FileIconData.ARCHIVE
                && FileIcon.resolve("icon.SVG")==FileIconData.SVG
                && FileIcon.resolve(".env")==FileIconData.CONFIG, "case insensitive and compound names");
        check(other.getVisibility()==View.GONE && warning.equals(notice.getText()) && calls[0]==1,
                "teardown restores original text and visibility without any extra clicks");
    }

    private static void nativeBarsOpaque() throws Throwable {
        Activity activity = new Activity();
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        ActionBarContainer container = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
        ImageView left = new ImageView(activity), share = new ImageView(activity), more = new ImageView(activity);
        Drawable icon = new ColorDrawable(-1);
        left.setImageDrawable(icon); share.setImageDrawable(icon); more.setImageDrawable(icon);
        int[] actions = new int[2];
        share.setOnClickListener(view -> actions[0]++);
        more.setOnLongClickListener(view -> { actions[1]++; return true; });
        decor.addView(content); decor.addView(container); container.addView(toolbar);
        toolbar.addView(more); toolbar.addView(share); toolbar.addView(back); back.addView(left);
        decor.layout(0,0,400,800); content.layout(0,88,400,800); container.layout(0,0,400,88);
        toolbar.layout(0,24,400,88); back.layout(0,0,56,64); left.layout(12,20,36,44);
        share.layout(275,10,325,54); more.layout(325,10,375,54); decor.attach();
        Drawable nativeBackground = new ColorDrawable(0xFFEDEDED);
        toolbar.setBackground(nativeBackground); container.setBackground(nativeBackground);
        check(NativeTopBarCards.iconTargets(toolbar).equals(java.util.List.of(left, share, more)),
                "sort native actions by position and pick left glyph inside its click target");
        NativeTopBarCards.init();
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing dressing = (NativeTopBarCards.Dressing) toolbar.getBackground();
        check(!dressing.overlay && container.getBackground() == nativeBackground,
                "standard opaque page preserves container background and skips overlay mode");
        check(dressing.buttons.size() == 3 && dressing.buttons.get(1).right < dressing.buttons.get(2).left,
                "right-hand actions have separate circles with a gap");
        check(dressing.buttons.get(0).left >= 10f, "left circle keeps outer margin off screen edge");
        check(Math.abs(dressing.buttons.get(0).width() - dressing.buttons.get(1).width()) < 0.1f,
                "left and right circles share equal radius");
        int[] tAt = new int[2], lAt = new int[2];
        toolbar.getLocationInWindow(tAt); left.getLocationInWindow(lAt);
        float leftCenter = lAt[0] - tAt[0] + left.getWidth() / 2f;
        check(left.getTranslationX() > 0f && Math.abs(leftCenter - dressing.buttons.get(0).centerX()) < 0.5f,
                "left icon is translated to center inside the inset circle");
        float shiftedX = left.getTranslationX();
        toolbar.getViewTreeObserver().listeners.get(0).onPreDraw();
        check(Math.abs(left.getTranslationX() - shiftedX) < 0.1f, "repeated frames do not drift icon translation");
        dressing.draw(new Canvas());
        check(!dressing.bandBackdrop.running && dressing.band.draws == 0,
                "opaque standard bar never draws progressive blur band");
        share.performClick(); more.performLongClick();
        check(actions[0] == 1 && actions[1] == 1 && share.getDrawable() == icon && more.getDrawable() == icon,
                "original icon, click and long-press survive styling");
        android.widget.EditText search = new android.widget.EditText(activity);
        toolbar.addView(search); search.layout(65,0,265,64);
        toolbar.getViewTreeObserver().listeners.get(0).onPreDraw();
        check(toolbar.getBackground() == nativeBackground && container.getClipChildren()
                        && back.getClipChildren() && left.getTranslationX() == 0f && !dressing.bandBackdrop.running,
                "expanded search restores original background, clipping and icon translation");
        toolbar.removeView(search);
        toolbar.getViewTreeObserver().listeners.get(0).onPreDraw();
        check(toolbar.getBackground() instanceof NativeTopBarCards.Dressing, "leaving search restores circles");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, false);
        NativeTopBarCards.refresh(); Handler.drain();
        check(toolbar.getBackground() == nativeBackground && left.getTranslationX() == 0f,
                "disabling top_floating_cards restores native top bar");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        NativeTopBarCards.refresh(); Handler.drain();
        NativeTopBarCards.Dressing redressed = (NativeTopBarCards.Dressing) toolbar.getBackground();
        check(redressed != null, "re-enabling top_floating_cards restores circles");
        XposedBridge.invoke(activity, "onPause", new Class<?>[0]);
        check(toolbar.getBackground() == redressed && Math.abs(left.getTranslationX() - shiftedX) < 0.1f
                        && !toolbar.getViewTreeObserver().listeners.isEmpty(),
                "pause keeps native bar cards and observer across forward navigation");
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        check(toolbar.getBackground() == redressed, "post-resume reuses existing dressing without reverting");
        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        check(toolbar.getBackground() == nativeBackground && container.getBackground() == nativeBackground
                        && left.getTranslationX() == 0f && toolbar.getViewTreeObserver().listeners.isEmpty(),
                "destroy restores the native tab, icon shift and detaches its observer");
    }

    private static void nativeBarsOverlay(Activity activity, boolean gallery) throws Throwable {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        ActionBarContainer container = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
        ImageView left = new ImageView(activity), more = new ImageView(activity);
        Drawable icon = new ColorDrawable(-1);
        left.setImageDrawable(icon); more.setImageDrawable(icon);
        more.setOnClickListener(view -> {});
        decor.addView(content); decor.addView(container); container.addView(toolbar);
        toolbar.addView(more); toolbar.addView(back); back.addView(left);
        decor.layout(0,0,400,800); content.layout(0,0,400,800); container.layout(0,0,400,88);
        toolbar.layout(0,24,400,88); back.layout(0,0,56,64); left.layout(12,20,36,44);
        more.layout(325,10,375,54); decor.attach();
        toolbar.setBackground(null); container.setBackground(null);
        NativeTopBarCards.init();
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing dressing = (NativeTopBarCards.Dressing) toolbar.getBackground();
        check(dressing.overlay && dressing.bandBackdrop.source == content
                        && dressing.top == -24 && dressing.bottom > toolbar.getHeight(),
                "true transparent overlay bar enables band and samples the full-window content");
        dressing.draw(new Canvas());
        check(dressing.bandBackdrop.running && dressing.band.draws > 0,
                "the hardware band requests backdrop and draws in overlay mode");
        check(dressing.band.dark == gallery, "dark fullscreen album uses dark blur even with light app theme");
        check(decor.getClipChildren() && decor.getClipToPadding(), "native bar keeps window clipping");
        if (gallery) {
            content.setBackground(new ColorDrawable(0xFFF7F7F7));
            dressing.draw(new Canvas());
            check(!dressing.band.dark, "an explicitly light album canvas keeps a light blur");
            content.setBackground(new ColorDrawable(0xFF333333));
            dressing.draw(new Canvas());
            check(dressing.band.dark, "album blur follows a switch back to the dark canvas");
        }
        XposedBridge.invoke(activity, "onPause", new Class<?>[0]);
        check(toolbar.getBackground() == dressing && dressing.overlay && dressing.bandBackdrop.running,
                "pause preserves transparent overlay bar cards");
        XposedBridge.invoke(activity, "onStop", new Class<?>[0]);
        check(toolbar.getBackground() == dressing && dressing.overlay && !dressing.bandBackdrop.running,
                "stop pauses live backdrop capture while keeping dressing");
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        dressing.draw(new Canvas());
        check(toolbar.getBackground() == dressing && dressing.bandBackdrop.running,
                "post-resume after stop reuses dressing and resumes backdrop");
        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        check(toolbar.getBackground() == null && container.getBackground() == null && !dressing.bandBackdrop.running,
                "destroy restores transparent overlay bar and stops backdrop capture");
    }

    private static void nativeBarsPromotedOverlay() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);

        Activity activity = new Activity();
        activity.getWindow().setStatusBarColor(0xFFEDEDED);
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ActionBarOverlayLayout overlayLayout = new ActionBarOverlayLayout(activity);
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        android.widget.ListView list = new android.widget.ListView(activity);
        content.addView(list);

        // Include a GONE duplicate toolbar to confirm findTopBar skips hidden bars.
        Toolbar hiddenBar = new Toolbar(activity);
        hiddenBar.setVisibility(View.GONE);
        decor.addView(hiddenBar);

        ActionBarContainer container = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
        ImageView left = new ImageView(activity); left.setImageDrawable(new ColorDrawable(-1));
        back.addView(left);
        toolbar.addView(back);
        container.addView(toolbar);
        overlayLayout.addView(content);
        overlayLayout.addView(container);
        decor.addView(overlayLayout);

        decor.layout(0, 0, 400, 800);
        overlayLayout.layout(0, 0, 400, 800);
        hiddenBar.layout(0, 0, 400, 64);
        content.layout(0, 88, 400, 800);
        list.layout(0, 0, 400, 712);
        container.layout(0, 0, 400, 88);
        toolbar.layout(0, 24, 400, 88);
        back.layout(0, 0, 56, 64);
        left.layout(12, 20, 36, 44);
        overlayLayout.setOverlayMode(false);

        Drawable nativeToolbarBg = new ColorDrawable(0xFFEDEDED);
        Drawable nativeContainerBg = new ColorDrawable(0xFFEDEDED);
        toolbar.setBackground(nativeToolbarBg);
        container.setBackground(nativeContainerBg);
        decor.attach();

        check(NativeTopBarCards.findTopBar(decor) == toolbar, "findTopBar picks visible AppCompat toolbar over GONE bar");
        check(NativeTopBarCards.iconTargets(toolbar).equals(java.util.List.of(left)),
                "back-only subpage toolbar returns its back icon target");

        NativeTopBarCards.init();
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing dressing = (NativeTopBarCards.Dressing) toolbar.getBackground();
        check(overlayLayout.isInOverlayMode() && dressing.promoted && !dressing.overlay
                        && container.getBackground() == nativeContainerBg,
                "frame 1 enables overlay mode while keeping opaque container until content re-layouts (no black flash)");

        android.view.ViewTreeObserver.OnPreDrawListener listener =
                toolbar.getViewTreeObserver().listeners.get(0);
        // Simulate ActionBarOverlayLayout re-layout under overlayMode=true.
        content.layout(0, 0, 400, 800);
        list.layout(0, 0, 400, 800);
        check(!listener.onPreDraw(), "frame 2 pads primary scroller and suppresses unpadded draw");
        check(list.getPaddingTop() == 88 && !list.getClipToPadding()
                        && dressing.overlay && container.getBackground() == null
                        && activity.getWindow().getStatusBarColor() == 0,
                "frame 2 moves bar inset into list, clears container bg, and transparentizes status bar");

        check(listener.onPreDraw(), "frame 3 settles and draws cleanly");
        dressing.draw(new Canvas());
        check(dressing.band.draws > 0 && dressing.bandBackdrop.running
                        && dressing.top == -24 && dressing.bottom > toolbar.getHeight(),
                "promoted subpage draws ProgressiveTopBlur band above and below bar");

        // Disabling overlay reverts to non-overlay opaque floating cards without removing button circles.
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, false);
        NativeTopBarCards.refresh(); Handler.drain();
        check(!dressing.overlay && !dressing.promoted && !overlayLayout.isInOverlayMode()
                        && list.getPaddingTop() == 0 && list.getClipToPadding()
                        && container.getBackground() == nativeContainerBg
                        && activity.getWindow().getStatusBarColor() == 0xFFEDEDED,
                "disabling KEY_OVERLAY cleanly restores list padding, overlayMode, and status bar color");

        // Re-enable, simulate re-layout, test pause/stop preservation & resume reuse, then destroy.
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        NativeTopBarCards.refresh(); Handler.drain();
        content.layout(0, 0, 400, 800);
        list.layout(0, 0, 400, 800);
        listener.onPreDraw();
        listener.onPreDraw();
        check(dressing.overlay && list.getPaddingTop() == 88, "re-enabling KEY_OVERLAY re-promotes subpage");

        XposedBridge.invoke(activity, "onPause", new Class<?>[0]);
        check(toolbar.getBackground() == dressing && dressing.overlay && list.getPaddingTop() == 88
                        && overlayLayout.isInOverlayMode() && container.getBackground() == null,
                "pause preserves promoted overlay, list padding and cards when navigating forward");
        XposedBridge.invoke(activity, "onStop", new Class<?>[0]);
        check(!dressing.bandBackdrop.running && toolbar.getBackground() == dressing && list.getPaddingTop() == 88,
                "stop pauses backdrop sampler while preserving promoted layout");
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        dressing.draw(new Canvas());
        check(toolbar.getBackground() == dressing && dressing.band.draws > 1 && dressing.bandBackdrop.running,
                "returning via post-resume reuses dressing without flickering back to native");

        View profileMarker=new View(activity);profileMarker.setId(0x7f0947e0);content.addView(profileMarker);
        ViewGroup profileHeader=new ViewGroup(activity);profileHeader.setId(0x7f0915b1);
        View details=new View(activity);details.setId(0x7f0915ad);profileHeader.addView(details);list.addView(profileHeader);
        int nativeGap=Math.round(16*activity.getResources().getDisplayMetrics().density);
        profileHeader.layout(0,88,400,400);details.layout(0,64+nativeGap,400,300);
        listener.onPreDraw();listener.onPreDraw();
        check(list.getPaddingTop()==24,"profile header's native action-bar clearance is not reserved twice");
        list.removeView(profileHeader);listener.onPreDraw();
        check(list.getPaddingTop()==24,"scrolling profile header offscreen keeps the corrected inset stable");

        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        check(toolbar.getBackground() == nativeToolbarBg && container.getBackground() == nativeContainerBg
                        && !overlayLayout.isInOverlayMode() && list.getPaddingTop() == 0
                        && list.getClipToPadding() && activity.getWindow().getStatusBarColor() == 0xFFEDEDED,
                "destroy completely restores promoted subpage state");
    }

    private static void nativeBarsSafeFallbacks() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);

        // (a) WebView inside content -> stays non-overlay with circular back button card.
        Activity webAct = new Activity();
        ViewGroup decorA = (ViewGroup) webAct.getWindow().getDecorView();
        ActionBarOverlayLayout ovA = new ActionBarOverlayLayout(webAct);
        ViewGroup contentA = new ViewGroup(webAct); contentA.setId(android.R.id.content);
        android.widget.ListView listA = new android.widget.ListView(webAct);
        android.webkit.WebView webView = new android.webkit.WebView(webAct);
        contentA.addView(listA); contentA.addView(webView);
        ActionBarContainer barA = new ActionBarContainer(webAct); barA.setBackground(new ColorDrawable(0xFFEDEDED));
        Toolbar tbA = new Toolbar(webAct); tbA.setBackground(new ColorDrawable(0xFFEDEDED));
        ViewGroup backA = new ViewGroup(webAct); backA.setId(700); backA.setClickable(true);
        ImageView leftA = new ImageView(webAct); leftA.setImageDrawable(new ColorDrawable(-1));
        backA.addView(leftA); tbA.addView(backA); barA.addView(tbA);
        ovA.addView(contentA); ovA.addView(barA); decorA.addView(ovA);
        decorA.layout(0, 0, 400, 800); ovA.layout(0, 0, 400, 800);
        contentA.layout(0, 88, 400, 800); listA.layout(0, 0, 400, 712); webView.layout(0, 0, 400, 712);
        barA.layout(0, 0, 400, 88); tbA.layout(0, 24, 400, 88); backA.layout(0, 0, 56, 64); leftA.layout(12, 20, 36, 44);
        decorA.attach();
        NativeTopBarCards.init();
        XposedBridge.invoke(webAct, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing drA = (NativeTopBarCards.Dressing) tbA.getBackground();
        check(!drA.overlay && !drA.promoted && drA.buttons.size() == 1 && !ovA.isInOverlayMode(),
                "WebView page keeps non-overlay floating back card without promoting");
        drA.draw(new Canvas());
        check(drA.band.draws == 0, "WebView fallback never draws blur band");
        XposedBridge.invoke(webAct, "onDestroy", new Class<?>[0]);

        // (b) Saturated green bar (#07C160) with ListView -> stays non-overlay so colored bar stays intact.
        Activity greenAct = new Activity();
        ViewGroup decorB = (ViewGroup) greenAct.getWindow().getDecorView();
        ActionBarOverlayLayout ovB = new ActionBarOverlayLayout(greenAct);
        ViewGroup contentB = new ViewGroup(greenAct); contentB.setId(android.R.id.content);
        android.widget.ListView listB = new android.widget.ListView(greenAct);
        contentB.addView(listB);
        ActionBarContainer barB = new ActionBarContainer(greenAct); barB.setBackground(new ColorDrawable(0xFF07C160));
        Toolbar tbB = new Toolbar(greenAct); tbB.setBackground(new ColorDrawable(0xFF07C160));
        ViewGroup backB = new ViewGroup(greenAct); backB.setId(700); backB.setClickable(true);
        ImageView leftB = new ImageView(greenAct); leftB.setImageDrawable(new ColorDrawable(-1));
        backB.addView(leftB); tbB.addView(backB); barB.addView(tbB);
        ovB.addView(contentB); ovB.addView(barB); decorB.addView(ovB);
        decorB.layout(0, 0, 400, 800); ovB.layout(0, 0, 400, 800);
        contentB.layout(0, 88, 400, 800); listB.layout(0, 0, 400, 712);
        barB.layout(0, 0, 400, 88); tbB.layout(0, 24, 400, 88); backB.layout(0, 0, 56, 64); leftB.layout(12, 20, 36, 44);
        decorB.attach();
        XposedBridge.invoke(greenAct, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing drB = (NativeTopBarCards.Dressing) tbB.getBackground();
        check(!drB.overlay && !drB.promoted && drB.buttons.size() == 1,
                "saturated colored bar stays non-overlay while still showing back circle");
        XposedBridge.invoke(greenAct, "onDestroy", new Class<?>[0]);

        // (c) Fixed sibling header above ListView -> stays non-overlay so fixed banner is not covered.
        Activity hdrAct = new Activity();
        ViewGroup decorC = (ViewGroup) hdrAct.getWindow().getDecorView();
        ActionBarOverlayLayout ovC = new ActionBarOverlayLayout(hdrAct);
        ViewGroup contentC = new ViewGroup(hdrAct); contentC.setId(android.R.id.content);
        View banner = new View(hdrAct);
        android.widget.ListView listC = new android.widget.ListView(hdrAct);
        contentC.addView(banner); contentC.addView(listC);
        ActionBarContainer barC = new ActionBarContainer(hdrAct); barC.setBackground(new ColorDrawable(0xFFEDEDED));
        Toolbar tbC = new Toolbar(hdrAct); tbC.setBackground(new ColorDrawable(0xFFEDEDED));
        ViewGroup backC = new ViewGroup(hdrAct); backC.setId(700); backC.setClickable(true);
        ImageView leftC = new ImageView(hdrAct); leftC.setImageDrawable(new ColorDrawable(-1));
        backC.addView(leftC); tbC.addView(backC); barC.addView(tbC);
        ovC.addView(contentC); ovC.addView(barC); decorC.addView(ovC);
        decorC.layout(0, 0, 400, 800); ovC.layout(0, 0, 400, 800);
        contentC.layout(0, 88, 400, 800); banner.layout(0, 0, 400, 48); listC.layout(0, 48, 400, 712);
        barC.layout(0, 0, 400, 88); tbC.layout(0, 24, 400, 88); backC.layout(0, 0, 56, 64); leftC.layout(12, 20, 36, 44);
        decorC.attach();
        XposedBridge.invoke(hdrAct, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing drC = (NativeTopBarCards.Dressing) tbC.getBackground();
        check(!drC.overlay && !drC.promoted && drC.buttons.size() == 1,
                "fixed header above scroller prevents overlay promotion safely");
        XposedBridge.invoke(hdrAct, "onDestroy", new Class<?>[0]);

        // (d) Custom top bar without AppCompat Toolbar/ActionBarOverlayLayout -> gets circular button cards safely.
        Activity customAct = new Activity();
        ViewGroup decorD = (ViewGroup) customAct.getWindow().getDecorView();
        ViewGroup customBar = new ViewGroup(customAct); customBar.setBackground(new ColorDrawable(0xFFEDEDED));
        ViewGroup customBack = new ViewGroup(customAct); customBack.setId(700); customBack.setClickable(true);
        ImageView customLeft = new ImageView(customAct); customLeft.setImageDrawable(new ColorDrawable(-1));
        ViewGroup customMoreBtn = new ViewGroup(customAct); customMoreBtn.setClickable(true);
        ImageView customMore = new ImageView(customAct); customMore.setImageDrawable(new ColorDrawable(-1));
        customBack.addView(customLeft); customMoreBtn.addView(customMore);
        customBar.addView(customBack); customBar.addView(customMoreBtn);
        ViewGroup contentD = new ViewGroup(customAct); contentD.setId(android.R.id.content);
        decorD.addView(customBar); decorD.addView(contentD);
        decorD.layout(0, 0, 400, 800); customBar.layout(0, 24, 400, 88); contentD.layout(0, 88, 400, 800);
        customBack.layout(0, 0, 56, 64); customLeft.layout(12, 20, 36, 44);
        customMoreBtn.layout(336, 0, 400, 64); customMore.layout(16, 20, 40, 44);
        decorD.attach();
        check(NativeTopBarCards.findTopBar(decorD) == customBar, "findTopBar locates custom WeChat header via back indicator");
        XposedBridge.invoke(customAct, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing drD = (NativeTopBarCards.Dressing) customBar.getBackground();
        check(drD != null && !drD.overlay && !drD.promoted && drD.buttons.size() == 2,
                "custom top bar without AppCompat overlay gets non-overlay circular button cards");
        XposedBridge.invoke(customAct, "onDestroy", new Class<?>[0]);
    }

    private static void nativeBarsFrostedAndChromePromotion() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);

        Activity activity = new Activity();
        activity.getResources().getDisplayMetrics().density = 3f;
        activity.getWindow().setStatusBarColor(0xFFEDEDED);
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        android.widget.FrameLayout rootContent = new android.widget.FrameLayout(activity);
        rootContent.setId(android.R.id.content);
        ViewGroup swipeBack = new ViewGroup(activity);
        ActionBarOverlayLayout overlayLayout = new ActionBarOverlayLayout(activity);
        android.widget.FrameLayout contentFrame = new android.widget.FrameLayout(activity);
        View statusMask = new View(activity);
        Drawable maskBg = new ColorDrawable(0xFFEDEDED);
        statusMask.setBackground(maskBg);
        FrostedContentView frosted = new FrostedContentView(activity);
        android.widget.ListView list = new android.widget.ListView(activity);
        frosted.addView(list);
        contentFrame.addView(statusMask);
        contentFrame.addView(frosted);

        ActionBarContainer bar = new ActionBarContainer(activity);
        android.graphics.drawable.LayerDrawable barBg = new android.graphics.drawable.LayerDrawable(new Drawable[0]);
        bar.setBackground(barBg);
        Toolbar toolbar = new Toolbar(activity);
        toolbar.setBackground(null);
        android.widget.LinearLayout chrome = new android.widget.LinearLayout(activity);
        Drawable chromeBg = new ColorDrawable(0xFFEDEDED);
        chrome.setBackground(chromeBg);
        ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
        ImageView left = new ImageView(activity); left.setImageDrawable(new ColorDrawable(-1));
        ViewGroup moreBtn = new ViewGroup(activity); moreBtn.setClickable(true);
        ImageView more = new ImageView(activity); more.setImageDrawable(new ColorDrawable(-1));
        back.addView(left);
        moreBtn.addView(more);
        chrome.addView(back);
        chrome.addView(moreBtn);
        toolbar.addView(chrome);
        bar.addView(toolbar);

        overlayLayout.addView(contentFrame);
        overlayLayout.addView(bar);
        swipeBack.addView(overlayLayout);
        rootContent.addView(swipeBack);
        decor.addView(rootContent);

        decor.layout(0, 0, 1200, 2670);
        rootContent.layout(0, 0, 1200, 2670);
        swipeBack.layout(0, 0, 1200, 2670);
        overlayLayout.layout(0, 0, 1200, 2670);
        contentFrame.layout(0, 0, 1200, 2670);
        statusMask.layout(0, 0, 1200, 134);
        frosted.layout(0, 0, 1200, 2670);
        frosted.setPadding(0, 278, 0, 0);
        list.layout(0, 278, 1200, 2670);
        bar.layout(0, 0, 1200, 278);
        toolbar.layout(0, 134, 1200, 278);
        chrome.layout(0, 0, 1200, 144);
        back.layout(0, 0, 168, 144);
        left.layout(36, 36, 108, 108);
        moreBtn.layout(1032, 0, 1200, 144);
        more.layout(48, 36, 120, 108);
        overlayLayout.setOverlayMode(false);
        decor.attach();

        NativeTopBarCards.init();
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing dressing = (NativeTopBarCards.Dressing) toolbar.getBackground();
        check(dressing != null && overlayLayout.isInOverlayMode() && dressing.promoted
                        && frosted.getPaddingTop() == 0 && !dressing.overlay && list.getPaddingTop() == 0,
                "frame 1 inside SwipeBackLayout lifts FrostedContentView padding and enables overlayMode");

        XposedBridge.invoke(frosted, "setPadding",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 278, 0, 0);
        XposedBridge.invoke(overlayLayout, "setOverlayMode", new Class<?>[]{boolean.class}, false);
        check(frosted.getPaddingTop() == 0 && overlayLayout.isInOverlayMode(),
                "shared padding and overlay guards block host writebacks on subpage");

        android.view.ViewTreeObserver.OnPreDrawListener listener =
                toolbar.getViewTreeObserver().listeners.get(0);
        list.layout(0, 0, 1200, 2670);
        check(!listener.onPreDraw(), "frame 2 pads primary list and suppresses unpadded draw");
        check(list.getPaddingTop() == 278 && !list.getClipToPadding() && dressing.overlay
                        && bar.getBackground() == null && chrome.getBackground() == null
                        && statusMask.getBackground() == null && activity.getWindow().getStatusBarColor() == 0,
                "frame 2 clears LayerDrawable container, inner chrome, status mask, status bar, and pads list");

        check(listener.onPreDraw(), "frame 3 settles");
        dressing.draw(new Canvas());
        check(dressing.band.draws > 0 && dressing.bandBackdrop.running
                        && dressing.bandBackdrop.source == contentFrame,
                "SwipeBack FrostedContentView subpage samples sibling body and draws ProgressiveTopBlur");

        XposedBridge.invoke(activity, "onPause", new Class<?>[0]);
        XposedBridge.invoke(activity, "onStop", new Class<?>[0]);
        check(toolbar.getBackground() == dressing && dressing.overlay && list.getPaddingTop() == 278
                        && frosted.getPaddingTop() == 0 && !dressing.bandBackdrop.running,
                "forward navigation pause+stop preserves cards, overlay and list padding while pausing sampler");

        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        dressing.draw(new Canvas());
        check(toolbar.getBackground() == dressing && dressing.bandBackdrop.running && dressing.band.draws > 1,
                "returning via post-resume reuses exact dressing and resumes blur");

        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        check(frosted.getPaddingTop() == 278 && !overlayLayout.isInOverlayMode() && list.getPaddingTop() == 0
                        && list.getClipToPadding() && bar.getBackground() == barBg
                        && chrome.getBackground() == chromeBg && statusMask.getBackground() == maskBg
                        && activity.getWindow().getStatusBarColor() == 0xFFEDEDED,
                "destroy restores FrostedContentView padding, overlayMode, bar chrome, status mask, and list padding");
        XposedBridge.invoke(frosted, "setPadding",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 300, 0, 0);
        check(frosted.getPaddingTop() == 300, "subpage padding guard detaches cleanly on destroy");
    }

    private static void permissionToolbarDiscovery() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);
        Activity activity=new Activity();ViewGroup decor=(ViewGroup)activity.getWindow().getDecorView();
        android.widget.FrameLayout content=new android.widget.FrameLayout(activity);content.setId(android.R.id.content);
        android.widget.FrameLayout page=new android.widget.FrameLayout(activity);
        int[] scrollPosition={0};
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity) {
            @Override public int getScrollY(){return scrollPosition[0];}
        };
        ViewGroup outer=new android.widget.FrameLayout(activity);outer.setId(0x7f09692e);
        ViewGroup toolbar=new android.widget.FrameLayout(activity);
        TextView title=new TextView(activity);title.setText("Location");title.setAlpha(0f);
        Drawable titleBg=new ColorDrawable(0xFFFFFFFF);title.setBackground(titleBg);
        TextView body=new TextView(activity);body.setText("Permission settings");scroll.addView(body);
        ImageView back=new ImageView(activity);back.setId(0x7f09070a);back.setClickable(true);
        back.setImageDrawable(new ColorDrawable(-1));
        decor.addView(content);content.addView(page);page.addView(scroll);page.addView(outer);
        outer.addView(toolbar);toolbar.addView(title);toolbar.addView(back);
        decor.layout(0,0,400,800);content.layout(0,0,400,800);page.layout(0,0,400,800);
        scroll.layout(0,0,400,800);outer.layout(0,24,400,72);toolbar.layout(0,0,400,48);
        body.layout(0,0,400,1200);
        title.layout(0,0,400,48);back.layout(8,12,32,36);decor.attach();
        check(NativeTopBarCards.findTopBar(decor)==toolbar,"permission frame toolbar is discovered by its verified back image");
        check(NativeTopBarCards.iconTargets(toolbar).contains(back),"permission back image receives glass action styling");
        XposedBridge.invoke(activity,"onPostResume",new Class<?>[0]);
        check(toolbar.getBackground() instanceof NativeTopBarCards.Dressing,"permission toolbar enters shared dressing pipeline");
        check(title.getAlpha()==0f,"expanded permission hero retains native title visibility");
        NativeTopBarCards.Dressing dressing=(NativeTopBarCards.Dressing)toolbar.getBackground();
        android.view.ViewTreeObserver.OnPreDrawListener listener=toolbar.getViewTreeObserver().listeners.get(0);
        for(int frame=0;frame<4;frame++) listener.onPreDraw();
        check(scroll.getPaddingTop()==72 && !scroll.getClipToPadding() && dressing.overlay,
                "scroll-root permission page keeps its overlay after adding status and toolbar clearance");
        check(title.getBackground()==null && title.getAlpha()==0f,
                "expanded title background is cleared without changing native fade visibility");
        title.setAlpha(1f);scrollPosition[0]=260;listener.onPreDraw();
        dressing.draw(new Canvas());
        check(dressing.overlay && dressing.band.draws>0 && dressing.band.top==-24,
                "scrolling permission content retains blur through the entire system status bar");
        check(title.getBackground()==null && title.getAlpha()==1f && scroll.getScrollY()==260,
                "collapsed title has no opaque slab and redraw preserves scroll position");
        XposedBridge.invoke(activity,"onDestroy",new Class<?>[0]);
        check(toolbar.getBackground()==null && title.getBackground()==titleBg && scroll.getPaddingTop()==0
                        && scroll.getClipToPadding(),"permission toolbar teardown restores native background and scroll insets");
    }

    private static void chatInfoFirstFrame(Activity activity) throws Throwable {
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ActionBarOverlayLayout overlay = new ActionBarOverlayLayout(activity);
        ViewGroup content = new ViewGroup(activity);
        content.setId(android.R.id.content);
        ActionBarContainer bar = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        View mask = new View(activity);
        Drawable white = new ColorDrawable(-1);
        toolbar.setBackground(white);
        bar.setBackground(new ColorDrawable(-1));
        mask.setBackground(new ColorDrawable(-1));
        activity.getWindow().setStatusBarColor(-1);
        decor.addView(overlay); overlay.addView(content); content.addView(mask);
        overlay.addView(bar); bar.addView(toolbar);
        FeedCards.image = new ImageView(activity);
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        decor.layout(0,0,400,900); overlay.layout(0,0,400,900); content.layout(0,0,400,900);
        bar.layout(0,24,400,72); toolbar.layout(0,0,400,48); mask.layout(0,0,400,24);
        decor.attach();
        var observer = decor.getViewTreeObserver().listeners.get(0);
        observer.onPreDraw();
        check(toolbar.getBackground() instanceof NativeTopBarCards.Dressing dressing && dressing.overlay
                        && bar.getBackground() == null && mask.getBackground() == null
                        && activity.getWindow().getStatusBarColor() == 0,
                "chat info clears bar and status on first layout before the back icon binds");
        ImageView back = new ImageView(activity);
        back.setClickable(true); back.setImageDrawable(new ColorDrawable(-1));
        toolbar.addView(back); back.layout(0,0,44,48);
        bar.setBackground(new ColorDrawable(-1));
        observer.onPreDraw();
        check(bar.getBackground() == null && ((NativeTopBarCards.Dressing)toolbar.getBackground()).buttons.size() == 1,
                "chat info clears host repaint while binding the native back button");
        FeedCards.image = null;
        observer.onPreDraw();
        check(toolbar.getBackground() == white && mask.getBackground() != null && bar.getBackground() != null,
                "removing wallpaper while the page is open restores toolbar, mask and container");
        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        check(toolbar.getBackground() == white && mask.getBackground() != null && bar.getBackground() != null
                        && decor.getViewTreeObserver().listeners.isEmpty(), "chat info restores native layers and detaches");
        FeedCards.image = null;
    }

    private static void embeddedFriendsToolbar() throws Throwable {
        LauncherUI activity=new LauncherUI();ViewGroup decor=(ViewGroup)activity.getWindow().getDecorView();
        android.widget.FrameLayout host=new android.widget.FrameLayout(activity);host.setId(android.R.id.content);
        android.widget.FrameLayout root=new android.widget.FrameLayout(activity);
        android.widget.ListView list=new android.widget.ListView(activity);
        ViewGroup toolbar=new android.widget.FrameLayout(activity);
        ViewGroup back=new android.widget.FrameLayout(activity);back.setId(700);back.setClickable(true);
        ImageView icon=new ImageView(activity);icon.setImageDrawable(new ColorDrawable(-1));back.addView(icon);
        toolbar.addView(back);Drawable barBg=new ColorDrawable(0xFFFFFFFF);toolbar.setBackground(barBg);
        View homeStatus=new View(activity),pageStatus=new View(activity);
        Drawable homeBg=new ColorDrawable(0xFFEDEDED),pageBg=new ColorDrawable(0xFFFFFFFF);
        homeStatus.setBackground(homeBg);pageStatus.setBackground(pageBg);
        decor.addView(host);host.addView(homeStatus);host.addView(root);
        root.addView(list);root.addView(pageStatus);root.addView(toolbar);
        decor.layout(0,0,400,800);host.layout(0,0,400,800);root.layout(0,0,400,800);
        list.layout(0,0,400,800);homeStatus.layout(0,0,400,24);pageStatus.layout(0,0,400,24);
        toolbar.layout(0,24,400,72);back.layout(0,0,40,48);icon.layout(8,12,32,36);decor.attach();
        host.setPadding(0,7,0,0);
        boolean hostClip=host.getClipChildren();Object owner=new Object();
        NativeTopBarCards.syncEmbedded(owner,activity,root);
        NativeTopBarCards.Dressing dressing=(NativeTopBarCards.Dressing)toolbar.getBackground();
        android.view.ViewTreeObserver.OnPreDrawListener listener=toolbar.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();listener.onPreDraw();
        check(dressing.overlay && dressing.buttons.size()==1 && list.getPaddingTop()==72,
                "embedded add friends page receives floating back action and scroll clearance");
        check(homeStatus.getBackground()==homeBg && host.getClipChildren()==hostClip && host.getPaddingTop()==7
                        && pageStatus.getBackground()==null,
                "embedded toolbar changes only its own status mask and clipping subtree");
        NativeTopBarCards.syncEmbedded(owner,activity,root);
        check(toolbar.getBackground()==dressing,"embedded resume retains existing dressing");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED,false);
        NativeTopBarCards.refresh();Handler.drain();
        check(toolbar.getBackground()==barBg && list.getPaddingTop()==0 && pageStatus.getBackground()==pageBg,
                "top bar switch restores embedded native toolbar and mask");
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED,true);
        NativeTopBarCards.refresh();Handler.drain();
        check(toolbar.getBackground() instanceof NativeTopBarCards.Dressing,"top bar switch reapplies embedded dressing");
        NativeTopBarCards.releaseEmbedded(owner);
        check(toolbar.getBackground()==barBg && list.getPaddingTop()==0 && list.getClipToPadding()
                        && pageStatus.getBackground()==pageBg && homeStatus.getBackground()==homeBg
                        && toolbar.getViewTreeObserver().listeners.isEmpty(),
                "leaving add friends restores native state and removes its observer");
    }

    private static void vasActivityNestedToolbar() throws Throwable {
        Activity activity=new Activity();ViewGroup decor=(ViewGroup)activity.getWindow().getDecorView();
        ActionBarOverlayLayout outer=new ActionBarOverlayLayout(activity);
        android.widget.FrameLayout root=new android.widget.FrameLayout(activity);root.setId(android.R.id.content);
        android.widget.FrameLayout body=new android.widget.FrameLayout(activity);
        android.widget.ListView list=new android.widget.ListView(activity);body.addView(list);
        ViewGroup toolbar=new android.widget.FrameLayout(activity);toolbar.setBackground(new ColorDrawable(0xFFFFFFFF));
        ViewGroup back=new android.widget.FrameLayout(activity);back.setId(700);back.setClickable(true);
        ImageView icon=new ImageView(activity);icon.setImageDrawable(new ColorDrawable(-1));back.addView(icon);toolbar.addView(back);
        decor.addView(outer);outer.addView(root);root.addView(body);root.addView(toolbar);
        decor.layout(0,0,400,800);outer.layout(0,0,400,800);root.layout(0,0,400,800);
        body.layout(0,0,400,800);list.layout(0,0,400,800);toolbar.layout(0,24,400,72);
        back.layout(0,0,40,48);icon.layout(8,12,32,36);decor.attach();
        XposedBridge.invoke(activity,"onPostResume",new Class<?>[0]);
        NativeTopBarCards.Dressing dressing=(NativeTopBarCards.Dressing)toolbar.getBackground();
        toolbar.getViewTreeObserver().listeners.get(0).onPreDraw();
        check(dressing.content==body && dressing.overlayLayout==null && dressing.overlay,
                "VAS custom toolbar resolves the inner body when outer overlay has no separate content sibling");
        dressing.draw(new Canvas());
        check(dressing.band.top==-24 && dressing.band.draws>0 && list.getPaddingTop()==72,
                "VAS about page renders progressive blur through status area and offsets first content");
        XposedBridge.invoke(activity,"onDestroy",new Class<?>[0]);
    }

    private static void nativeBarsEmbeddedCustomBarPromotion() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);

        // 1) Vertical LinearLayout inside #content holding customBar + MATCH_PARENT body.
        Activity vAct = new Activity();
        ViewGroup vDecor = (ViewGroup) vAct.getWindow().getDecorView();
        android.widget.FrameLayout vContent = new android.widget.FrameLayout(vAct);
        vContent.setId(android.R.id.content);
        android.widget.LinearLayout stack = new android.widget.LinearLayout(vAct);
        stack.setOrientation(android.widget.LinearLayout.VERTICAL);

        ViewGroup customBar = new ViewGroup(vAct);
        Drawable customBg = new ColorDrawable(0xFFEDEDED);
        customBar.setBackground(customBg);
        ViewGroup backBtn = new ViewGroup(vAct); backBtn.setId(700); backBtn.setClickable(true);
        ImageView backIcon = new ImageView(vAct); backIcon.setImageDrawable(new ColorDrawable(-1));
        ViewGroup moreBtn = new ViewGroup(vAct); moreBtn.setClickable(true);
        ImageView moreIcon = new ImageView(vAct); moreIcon.setImageDrawable(new ColorDrawable(-1));
        backBtn.addView(backIcon); moreBtn.addView(moreIcon);
        customBar.addView(backBtn); customBar.addView(moreBtn);

        android.widget.FrameLayout body = new android.widget.FrameLayout(vAct);
        android.widget.ListView vList = new android.widget.ListView(vAct);
        body.addView(vList);

        stack.addView(customBar, new android.widget.LinearLayout.LayoutParams(400, 88));
        stack.addView(body, new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        vContent.addView(stack);
        vDecor.addView(vContent);

        vDecor.layout(0, 0, 400, 800);
        vContent.layout(0, 0, 400, 800);
        stack.layout(0, 0, 400, 800);
        customBar.layout(0, 0, 400, 88);
        backBtn.layout(0, 0, 56, 88); backIcon.layout(12, 32, 36, 56);
        moreBtn.layout(336, 0, 400, 88); moreIcon.layout(16, 32, 40, 56);
        body.layout(0, 88, 400, 800);
        vList.layout(0, 0, 400, 712);
        vDecor.attach();

        NativeTopBarCards.init();
        XposedBridge.invoke(vAct, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing vDressing = (NativeTopBarCards.Dressing) customBar.getBackground();
        ViewGroup.MarginLayoutParams bodyLp = (ViewGroup.MarginLayoutParams) body.getLayoutParams();
        check(vDressing != null && vDressing.promoted && !vDressing.overlay
                        && bodyLp.topMargin == -88 && customBar.getTranslationZ() > 0f,
                "embedded vertical stack promotes body margin and raises custom top bar Z");

        android.view.ViewTreeObserver.OnPreDrawListener vListener =
                customBar.getViewTreeObserver().listeners.get(0);
        body.layout(0, 0, 400, 800);
        vList.layout(0, 0, 400, 800);
        check(!vListener.onPreDraw(), "frame 2 pads vertical stack list and skips unpadded frame");
        check(vDressing.overlay && vList.getPaddingTop() == 88 && !vList.getClipToPadding(),
                "frame 2 activates overlay and pads list under custom embedded bar");
        check(vListener.onPreDraw(), "frame 3 settles");
        vDressing.draw(new Canvas());
        check(vDressing.band.draws > 0 && vDressing.bandBackdrop.running
                        && vDressing.bandBackdrop.source == body,
                "vertical embedded custom bar draws ProgressiveTopBlur using sibling body");

        XposedBridge.invoke(vAct, "onPause", new Class<?>[0]);
        check(vDressing.overlay && bodyLp.topMargin == -88 && vList.getPaddingTop() == 88,
                "pause preserves promoted embedded custom bar state");
        XposedBridge.invoke(vAct, "onDestroy", new Class<?>[0]);
        check(customBar.getBackground() == customBg && bodyLp.topMargin == 0
                        && customBar.getTranslationZ() == 0f && vList.getPaddingTop() == 0,
                "destroy restores embedded vertical stack margin, Z, list padding and bar bg");

        // 2) Z-stacked FrameLayout inside #content holding FrostedContentView + customBar.
        Activity zAct = new Activity();
        ViewGroup zDecor = (ViewGroup) zAct.getWindow().getDecorView();
        android.widget.FrameLayout zContent = new android.widget.FrameLayout(zAct);
        zContent.setId(android.R.id.content);
        android.widget.FrameLayout zHost = new android.widget.FrameLayout(zAct);
        FrostedContentView zFrosted = new FrostedContentView(zAct);
        android.widget.ListView zList = new android.widget.ListView(zAct);
        zFrosted.addView(zList);

        ViewGroup zBar = new ViewGroup(zAct);
        Drawable zBg = new ColorDrawable(0xFFEDEDED);
        zBar.setBackground(zBg);
        ViewGroup zBack = new ViewGroup(zAct); zBack.setId(700); zBack.setClickable(true);
        ImageView zLeft = new ImageView(zAct); zLeft.setImageDrawable(new ColorDrawable(-1));
        zBack.addView(zLeft); zBar.addView(zBack);

        zHost.addView(zFrosted);
        zHost.addView(zBar);
        zContent.addView(zHost);
        zDecor.addView(zContent);

        zDecor.layout(0, 0, 400, 800);
        zContent.layout(0, 0, 400, 800);
        zHost.layout(0, 0, 400, 800);
        zFrosted.layout(0, 0, 400, 800);
        zFrosted.setPadding(0, 88, 0, 0);
        zList.layout(0, 88, 400, 800);
        zBar.layout(0, 0, 400, 88);
        zBack.layout(0, 0, 56, 88); zLeft.layout(12, 32, 36, 56);
        zDecor.attach();

        XposedBridge.invoke(zAct, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing zDressing = (NativeTopBarCards.Dressing) zBar.getBackground();
        check(zDressing != null && zDressing.promoted && zFrosted.getPaddingTop() == 0 && !zDressing.overlay,
                "Z-stacked embedded bar resolves sibling FrostedContentView and lifts padding");
        XposedBridge.invoke(zFrosted, "setPadding",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 88, 0, 0);
        check(zFrosted.getPaddingTop() == 0, "Z-stacked FrostedContentView padding guard blocks host rewrite");

        android.view.ViewTreeObserver.OnPreDrawListener zListener =
                zBar.getViewTreeObserver().listeners.get(0);
        zList.layout(0, 0, 400, 800);
        check(!zListener.onPreDraw(), "frame 2 pads Z-stacked list");
        check(zDressing.overlay && zList.getPaddingTop() == 88,
                "Z-stacked custom bar enters overlay mode and pads list");
        check(zListener.onPreDraw(), "frame 3 settles");
        zDressing.draw(new Canvas());
        check(zDressing.band.draws > 0 && zDressing.bandBackdrop.running
                        && zDressing.bandBackdrop.source == zFrosted,
                "Z-stacked custom bar draws ProgressiveTopBlur over sibling FrostedContentView");
        XposedBridge.invoke(zAct, "onDestroy", new Class<?>[0]);
        check(zFrosted.getPaddingTop() == 88 && zList.getPaddingTop() == 0 && zBar.getBackground() == zBg,
                "destroy restores Z-stacked FrostedContentView padding, list padding and bar bg");
    }

    private static void nativeBarsTransientHidePreservesCards() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        Activity activity = new Activity();
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        ActionBarContainer container = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
        ImageView left = new ImageView(activity); left.setImageDrawable(new ColorDrawable(-1));
        back.addView(left); toolbar.addView(back); container.addView(toolbar);
        decor.addView(content); decor.addView(container);
        decor.layout(0, 0, 400, 800); content.layout(0, 88, 400, 800);
        container.layout(0, 0, 400, 88); toolbar.layout(0, 24, 400, 88);
        back.layout(0, 0, 56, 64); left.layout(12, 20, 36, 44);
        Drawable nativeBg = new ColorDrawable(0xFFEDEDED);
        toolbar.setBackground(nativeBg); container.setBackground(nativeBg);
        decor.attach();

        NativeTopBarCards.init();
        XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
        NativeTopBarCards.Dressing dressing = (NativeTopBarCards.Dressing) toolbar.getBackground();
        android.view.ViewTreeObserver.OnPreDrawListener listener =
                toolbar.getViewTreeObserver().listeners.get(0);
        check(dressing != null && dressing.buttons.size() == 1, "cards active before transient hide");

        toolbar.setVisibility(View.INVISIBLE);
        check(listener.onPreDraw() && toolbar.getBackground() == dressing && dressing.buttons.size() == 1,
                "transient INVISIBLE pre-draw keeps floating button cards intact");

        toolbar.setVisibility(View.VISIBLE);
        android.widget.EditText search = new android.widget.EditText(activity);
        toolbar.addView(search); search.layout(65, 0, 265, 64);
        check(listener.onPreDraw() && toolbar.getBackground() == nativeBg && left.getTranslationX() == 0f,
                "visible expanded search still restores native bar cleanly");
        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
    }

    private static void nativeBarsEdgeToEdgeStatusBarExtension() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);
        SystemBarsCoordinator.forcedTop = 134;
        try {
            Activity activity = new Activity();
            activity.getResources().getDisplayMetrics().density = 3f;
            activity.getWindow().setStatusBarColor(0xFFEDEDED);
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();

            com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout wrapper =
                    new com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout(activity);
            wrapper.setStatusBarStrategy(
                    com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout.StatusBarStrategy.ALWAYS_SHOW);
            wrapper.setStatusBarBackgroundColor(0xFFEDEDED);

            ActionBarOverlayLayout overlayLayout = new ActionBarOverlayLayout(activity);
            android.widget.FrameLayout contentFrame = new android.widget.FrameLayout(activity);
            android.widget.ListView list = new android.widget.ListView(activity);
            contentFrame.addView(list);

            ActionBarContainer bar = new ActionBarContainer(activity);
            Toolbar toolbar = new Toolbar(activity);
            Drawable nativeBg = new ColorDrawable(0xFFEDEDED);
            bar.setBackground(nativeBg);
            toolbar.setBackground(nativeBg);
            ViewGroup back = new ViewGroup(activity); back.setId(700); back.setClickable(true);
            ImageView left = new ImageView(activity); left.setImageDrawable(new ColorDrawable(-1));
            back.addView(left);
            toolbar.addView(back);
            bar.addView(toolbar);

            overlayLayout.addView(contentFrame);
            overlayLayout.addView(bar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            wrapper.addView(overlayLayout);
            decor.addView(wrapper);

            decor.layout(0, 0, 1200, 2670);
            wrapper.layout(0, 0, 1200, 2670);
            wrapper.setPadding(0, 134, 0, 0);
            overlayLayout.layout(0, 134, 1200, 2670);
            contentFrame.layout(0, 0, 1200, 2536);
            list.layout(0, 0, 1200, 2536);
            bar.layout(0, 0, 1200, 144);
            toolbar.layout(0, 0, 1200, 144);
            back.layout(0, 0, 168, 144);
            left.layout(36, 36, 108, 108);
            overlayLayout.setOverlayMode(false);
            decor.attach();

            NativeTopBarCards.init();
            XposedBridge.invoke(activity, "onPostResume", new Class<?>[0]);
            NativeTopBarCards.Dressing dressing = (NativeTopBarCards.Dressing) toolbar.getBackground();
            ViewGroup.MarginLayoutParams barLp = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            int layoutFlags = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            check(dressing != null
                            && wrapper.getStatusBarStrategy()
                            == com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout.StatusBarStrategy.ALWAYS_HIDE
                            && wrapper.getStatusBarBackgroundColor() == 0
                            && wrapper.getPaddingTop() == 0
                            && barLp.topMargin == 134
                            && (decor.getSystemUiVisibility() & layoutFlags) == layoutFlags
                            && activity.getWindow().getStatusBarColor() == 0,
                    "frame 1 hides EdgeToEdgeWrapperLayout bar, lifts outer padding, offsets bar below status bar and enables fullscreen layout");

            XposedBridge.invoke(wrapper, "setPadding",
                    new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 134, 0, 0);
            check(wrapper.getPaddingTop() == 0, "EdgeToEdgeWrapperLayout padding guard blocks host writeback");

            overlayLayout.layout(0, 0, 1200, 2670);
            contentFrame.layout(0, 0, 1200, 2670);
            list.layout(0, 0, 1200, 2670);
            bar.layout(0, 134, 1200, 278);
            toolbar.layout(0, 0, 1200, 144);
            back.layout(0, 0, 168, 144);
            left.layout(36, 36, 108, 108);

            android.view.ViewTreeObserver.OnPreDrawListener listener =
                    toolbar.getViewTreeObserver().listeners.get(0);
            check(!listener.onPreDraw(), "frame 2 pads primary list under status+action bar");
            check(list.getPaddingTop() == 278 && dressing.overlay && bar.getBackground() == null
                            && dressing.top == -134 && dressing.bottom > 144,
                    "frame 2 shifts blur band origin into system status bar and pads list by 278");

            check(listener.onPreDraw(), "frame 3 settles");
            dressing.draw(new Canvas());
            check(dressing.band.draws > 0 && dressing.band.top == -134 && dressing.band.bottom > 144,
                    "ProgressiveTopBlur renders across system status bar area below top=0");

            XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
            check(wrapper.getStatusBarStrategy()
                            == com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout.StatusBarStrategy.ALWAYS_SHOW
                            && wrapper.getStatusBarBackgroundColor() == 0xFFEDEDED
                            && wrapper.getPaddingTop() == 134
                            && barLp.topMargin == 0
                            && list.getPaddingTop() == 0
                            && activity.getWindow().getStatusBarColor() == 0xFFEDEDED
                            && (decor.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) == 0,
                    "destroy completely restores EdgeToEdgeWrapperLayout strategy, color, padding, bar margin, list padding and window flags");
        } finally {
            SystemBarsCoordinator.forcedTop = 0;
        }
    }

    private static void homeTopBarCards() {
        Activity activity = new Activity();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup plusAction = new ViewGroup(activity); plusAction.setClickable(true);
        WeImageView plusIcon = new WeImageView(activity); plusIcon.setImageDrawable(new ColorDrawable(-1));
        ViewGroup searchAction = new ViewGroup(activity); searchAction.setClickable(true);
        WeImageView searchIcon = new WeImageView(activity); searchIcon.setImageDrawable(new ColorDrawable(-1));
        decor.addView(toolbar);
        // Add plus before search to verify sorting pairs icons with their own slots.
        toolbar.addView(plusAction); plusAction.addView(plusIcon);
        toolbar.addView(searchAction); searchAction.addView(searchIcon);
        decor.layout(0,0,1200,2670);
        toolbar.layout(0,134,1200,278);
        searchAction.layout(912,0,1056,144); searchIcon.layout(48,36,120,108);
        plusAction.layout(1056,0,1200,144); plusIcon.layout(24,36,96,108);
        decor.attach();

        HomeTopBarCards.Cards cards = new HomeTopBarCards.Cards(toolbar);
        check(cards.layout(toolbar), "initial home card layout produces button circles");
        check(cards.rightButtons.size() == 2, "home top bar draws two separate circles for search and plus");
        check(searchIcon.getAlpha() == 1f && plusIcon.getAlpha() == 1f,
                "native search and plus icons stay visible so host draws unclipped glyphs");
        int[] origin = new int[2], sAt = new int[2], pAt = new int[2];
        toolbar.getLocationInWindow(origin);
        searchIcon.getLocationInWindow(sAt); plusIcon.getLocationInWindow(pAt);
        float searchCenter = sAt[0] - origin[0] + searchIcon.getWidth() / 2f;
        float plusCenter = pAt[0] - origin[0] + plusIcon.getWidth() / 2f;
        check(Math.abs(searchCenter - cards.rightButtons.get(0).centerX()) < 0.5f,
                "asymmetric search icon is shifted to the center of the search circle");
        check(Math.abs(plusCenter - cards.rightButtons.get(1).centerX()) < 0.5f,
                "asymmetric plus icon is shifted to the center of the plus circle");
        check(!searchAction.getClipChildren() && !plusAction.getClipChildren(),
                "action containers release clipping for shifted icons");
        float sTx = searchIcon.getTranslationX(), pTx = plusIcon.getTranslationX();
        check(!cards.layout(toolbar) && searchIcon.getTranslationX() == sTx && plusIcon.getTranslationX() == pTx,
                "repeated layout passes remain stable with zero drift");
        cards.draw(new Canvas());
        searchAction.setVisibility(View.GONE);
        check(cards.layout(toolbar) && cards.rightButtons.size() == 1,
                "hiding search button leaves only plus circle");
        check(searchIcon.getTranslationX() == 0f && searchAction.getClipChildren(),
                "hiding search button restores its icon shift and clipping");
        cards.stop();
        check(plusIcon.getTranslationX() == 0f && plusAction.getClipChildren(),
                "stop restores remaining icon shift and clipping");
    }

    private static void homeTopBarAlignsWithGroupCard() {
        Activity activity = new Activity();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup profile = new ViewGroup(activity);
        profile.setTag("w\u0435\u0445_top_profile");
        ViewGroup compose = new ViewGroup(activity);
        compose.setTag(SidePanelComposeBridge.TAG);
        ImageView statusIcon = new ImageView(activity);
        profile.addView(compose);
        compose.addView(statusIcon);
        ViewGroup menuView = new ViewGroup(activity);
        ViewGroup searchAction = new ViewGroup(activity); searchAction.setClickable(true);
        WeImageView searchIcon = new WeImageView(activity); searchIcon.setImageDrawable(new ColorDrawable(-1));
        ViewGroup plusAction = new ViewGroup(activity); plusAction.setClickable(true);
        WeImageView plusIcon = new WeImageView(activity); plusIcon.setImageDrawable(new ColorDrawable(-1));
        decor.addView(toolbar);
        toolbar.addView(profile);
        toolbar.addView(menuView);
        menuView.addView(searchAction); searchAction.addView(searchIcon);
        menuView.addView(plusAction); plusAction.addView(plusIcon);
        decor.layout(0, 0, 1200, 2670);
        toolbar.layout(0, 134, 1200, 278);
        profile.layout(0, 12, 300, 132);
        compose.layout(0, 0, 300, 120);
        statusIcon.layout(171, 60, 225, 114);
        menuView.layout(912, 0, 1200, 144);
        searchAction.layout(0, 0, 144, 144); searchIcon.layout(48, 36, 120, 108);
        plusAction.layout(144, 0, 288, 144); plusIcon.layout(24, 36, 96, 108);
        decor.attach();

        HomeTopBarCards.Cards cards = new HomeTopBarCards.Cards(toolbar);
        check(cards.layout(toolbar), "aligned home cards compute layout");
        check(Math.abs(cards.left.left - 36f) < 0.5f && Math.abs(cards.right.right - 1164f) < 0.5f
                && Math.abs(cards.rightButtons.get(1).right - 1164f) < 0.5f,
                "both home top cards and right button align to group card 12dp outer margins");
        check(Math.abs(menuView.getTranslationX() + 30f) < 0.5f
                && Math.abs(profile.getTranslationX() - 12f) < 0.5f,
                "action menu and profile wrapper shift to match 12dp outer margins");
        int[] origin = new int[2], sAt = new int[2], pAt = new int[2];
        toolbar.getLocationInWindow(origin);
        searchIcon.getLocationInWindow(sAt); plusIcon.getLocationInWindow(pAt);
        float searchCenter = sAt[0] - origin[0] + searchIcon.getWidth() / 2f;
        float plusCenter = pAt[0] - origin[0] + plusIcon.getWidth() / 2f;
        check(Math.abs(searchCenter - cards.rightButtons.get(0).centerX()) < 0.5f
                && Math.abs(plusCenter - cards.rightButtons.get(1).centerX()) < 0.5f,
                "aligned inner icons stay centered within right circles");
        check(!cards.layout(toolbar) && Math.abs(menuView.getTranslationX() + 30f) < 0.5f
                && Math.abs(profile.getTranslationX() - 12f) < 0.5f,
                "repeated aligned layout passes remain stable with zero drift");

        // Compose paints the avatar and text itself. Only the status icon is an AndroidView.
        android.graphics.RectF fullProfile = new android.graphics.RectF(cards.left);
        statusIcon.setImageDrawable(new ColorDrawable(-1));
        cards.layout(toolbar);
        check(cards.left.equals(fullProfile) && Math.abs(profile.getTranslationX() - 12f) < 0.5f,
                "loading the 18dp status icon keeps the whole profile capsule and avatar position");
        profile.layout(0, 12, 450, 132);
        compose.layout(0, 0, 450, 120);
        check(cards.layout(toolbar) && cards.left.width() == fullProfile.width() + 150f
                        && cards.left.left == fullProfile.left,
                "the capsule grows with the status text while the native icon stays the same size");
        statusIcon.setImageDrawable(null);
        check(!cards.layout(toolbar), "removing the status icon alone leaves the profile bounds stable");

        // Oversized left card caps its rightward shift without colliding with right circles.
        profile.layout(0, 12, 960, 132);
        check(cards.layout(toolbar) && cards.left.right <= cards.right.left - 24f + 0.5f,
                "oversized left card caps shift before colliding with right buttons");

        profile.removeView(compose);
        ImageView nativeAvatar = new ImageView(activity);
        nativeAvatar.setImageDrawable(new ColorDrawable(-1));
        profile.addView(nativeAvatar);
        nativeAvatar.layout(36, 0, 168, 132);
        cards.layout(toolbar);
        check(cards.left.width() == nativeAvatar.getWidth() + 66f,
                "native fallback still wraps visible content with 8dp and 14dp insets");

        cards.stop();
        check(menuView.getTranslationX() == 0f && profile.getTranslationX() == 0f
                && searchIcon.getTranslationX() == 0f && plusIcon.getTranslationX() == 0f
                && searchAction.getClipChildren() && plusAction.getClipChildren()
                && menuView.getClipChildren(),
                "stop restores all aligned shifts and clipping");
    }

    private static void homeContactsDiscoverResumeNoJump() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        LauncherUI activity = new LauncherUI();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ActionBarOverlayLayout overlay = new ActionBarOverlayLayout(activity);
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        CustomViewPager pager = new CustomViewPager(activity);
        ActionBarContainer bar = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup searchAction = new ViewGroup(activity); searchAction.setClickable(true);
        WeImageView searchIcon = new WeImageView(activity); searchIcon.setImageDrawable(new ColorDrawable(-1));

        FrostedContentView convFrosted = new FrostedContentView(activity);
        ConversationListView convList = new ConversationListView(activity);
        convFrosted.addView(convList);

        FrostedContentView contactsFrosted = new FrostedContentView(activity);
        android.widget.ListView contactsList = new android.widget.ListView(activity);
        contactsFrosted.addView(contactsList);

        ViewGroup discoverPage = new ViewGroup(activity);
        FrostedContentView discoverFrosted = new FrostedContentView(activity);
        android.widget.ListView discoverList = new android.widget.ListView(activity);
        discoverFrosted.addView(discoverList);
        discoverPage.addView(discoverFrosted);

        pager.addView(convFrosted);
        pager.addView(contactsFrosted);
        pager.addView(discoverPage);
        content.addView(pager);
        toolbar.addView(searchAction); searchAction.addView(searchIcon);
        bar.addView(toolbar);
        overlay.addView(content);
        overlay.addView(bar);
        decor.addView(overlay);

        decor.layout(0, 0, 1200, 2670);
        overlay.layout(0, 0, 1200, 2670);
        content.layout(0, 0, 1200, 2670);
        content.setPadding(0, 278, 0, 0);
        pager.layout(0, 0, 1200, 2670);
        bar.layout(0, 0, 1200, 278);
        toolbar.layout(0, 134, 1200, 278);
        searchAction.layout(1056, 0, 1200, 144);
        searchIcon.layout(24, 36, 96, 108);

        convFrosted.layout(0, 0, 1200, 2670);
        convFrosted.setPadding(0, 278, 0, 0);
        convList.layout(0, 0, 1200, 2670);

        contactsFrosted.layout(1200, 0, 2400, 2670);
        contactsFrosted.setPadding(0, 278, 0, 168);
        contactsList.layout(0, 278, 1200, 2670);

        discoverPage.layout(2400, 0, 3600, 2670);
        discoverFrosted.layout(0, 0, 1200, 2670);
        discoverFrosted.setPadding(0, 278, 0, 168);
        discoverList.layout(0, 278, 1200, 2670);

        overlay.setOverlayMode(false);
        pager.setCurrentItem(0);
        decor.attach();

        HomeTopBarCards.init();
        XposedBridge.invoke(activity, "onResume", new Class<?>[0]);
        Handler.drain();

        check(!toolbar.getViewTreeObserver().listeners.isEmpty(), "home top bar installs pre-draw listener");
        android.view.ViewTreeObserver.OnPreDrawListener listener =
                toolbar.getViewTreeObserver().listeners.get(0);
        check(convFrosted.getPaddingTop() == 278 && content.getPaddingTop() == 0 && overlay.isInOverlayMode(),
                "chats page never lifts its own FrostedContentView while overlay mode is active");

        // Switch to Contacts (slot 1): lift FrostedContentView first, then pad inner list on next layout.
        pager.setCurrentItem(1);
        check(!listener.onPreDraw(), "lifting Contacts FrostedContentView cancels stale double-padded frame");
        check(contactsFrosted.getPaddingTop() == 0 && contactsFrosted.getPaddingBottom() == 168
                && contactsList.getPaddingTop() == 0,
                "first Contacts frame zeroes FrostedContentView top padding cleanly");
        contactsList.layout(0, 0, 1200, 2670);
        check(!listener.onPreDraw(), "padding Contacts list cancels unpadded frame before draw");
        int expectedListPad = 278 + Math.round(12f * 3f);
        check(contactsList.getPaddingTop() == expectedListPad,
                "Contacts list receives bar bottom plus 12dp top gap");
        check(listener.onPreDraw(), "settled Contacts frame draws cleanly");

        // Return from a secondary page: host tries to restore frosted top padding, content padding, and overlayMode=false.
        XposedBridge.invoke(activity, "onResume", new Class<?>[0]);
        XposedBridge.invoke(contactsFrosted, "setPadding",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 290, 0, 168);
        XposedBridge.invoke(content, "setPaddingRelative",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 278, 0, 0);
        XposedBridge.invoke(overlay, "setOverlayMode", new Class<?>[]{boolean.class}, false);
        check(contactsFrosted.getPaddingTop() == 0 && contactsFrosted.getPaddingBottom() == 168
                && content.getPaddingTop() == 0 && overlay.isInOverlayMode(),
                "padding and overlay guards block double-whitespace writeback on return");
        check(listener.onPreDraw(), "guarded Contacts return draws immediately with no skipped jump frame");
        Handler.drain();
        check(contactsFrosted.getPaddingTop() == 0 && contactsList.getPaddingTop() == expectedListPad,
                "post-resume sync keeps Contacts padding stable without jump");

        // Switch to Discover (slot 2), where FrostedContentView is a descendant inside page.
        pager.setCurrentItem(2);
        check(!listener.onPreDraw(), "lifting Discover descendant FrostedContentView suppresses stale frame");
        check(discoverFrosted.getPaddingTop() == 0, "Discover FrostedContentView is lifted");
        discoverList.layout(0, 0, 1200, 2670);
        check(!listener.onPreDraw(), "padding Discover list suppresses unpadded frame");
        check(discoverList.getPaddingTop() == expectedListPad, "Discover list receives bar bottom plus 12dp gap");
        check(listener.onPreDraw(), "settled Discover frame draws cleanly");

        // Even a direct padding mutation bypassing hooks within SCAN_MS triggers immediate drift recovery and cancels draw.
        discoverFrosted.setPadding(0, 278, 0, 168);
        check(!listener.onPreDraw(), "direct descendant FrostedContentView drift is caught immediately and frame draw skipped");
        check(discoverFrosted.getPaddingTop() == 0, "direct drift immediately re-zeroes Discover FrostedContentView");
        check(listener.onPreDraw(), "recovered Discover frame draws normally");

        // ConversationListView container stays unguarded.
        XposedBridge.invoke(convFrosted, "setPadding",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 278, 0, 0);
        check(convFrosted.getPaddingTop() == 278, "chats FrostedContentView stays unguarded");

        // Disabling overlay restores latest intercepted padding (290) and overlayMode=false.
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, false);
        HomeTopBarCards.refresh();
        Handler.drain();
        check(contactsFrosted.getPaddingTop() == 290 && discoverFrosted.getPaddingTop() == 278
                && !overlay.isInOverlayMode() && content.getPaddingTop() == 278
                && contactsList.getPaddingTop() == 0 && discoverList.getPaddingTop() == 0,
                "disabling overlay restores latest host paddings and non-overlay state");
        XposedBridge.invoke(contactsFrosted, "setPadding",
                new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 300, 0, 168);
        check(contactsFrosted.getPaddingTop() == 300, "padding guard detaches cleanly after release");

        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        ChatWindowInsetsCoordinator.topOwned = true;
        try {
            activity.getWindow().setStatusBarColor(0xFF112233);
            HomeTopBarCards.refresh(); Handler.drain();
            XposedBridge.invoke(activity, "onResume", new Class<?>[0]); Handler.drain();
            drawTreeListeners((ViewGroup) activity.getWindow().getDecorView());
            check(!overlay.isInOverlayMode() && activity.getWindow().getStatusBarColor() == 0xFF112233,
                    "HomeTopBarCards yields overlay and status strip while chat owns top bar");
        } finally {
            ChatWindowInsetsCoordinator.topOwned = false;
        }
        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
    }

    private static void drawTreeListeners(ViewGroup group) {
        for (android.view.ViewTreeObserver.OnPreDrawListener l :
                new java.util.ArrayList<>(group.getViewTreeObserver().listeners)) {
            check(l.onPreDraw(), "HomeTopBarCards onPreDraw returns true when yielding to owned chat");
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) drawTreeListeners((ViewGroup) child);
            else {
                for (android.view.ViewTreeObserver.OnPreDrawListener l :
                        new java.util.ArrayList<>(child.getViewTreeObserver().listeners)) {
                    check(l.onPreDraw(), "HomeTopBarCards leaf onPreDraw returns true when yielding to owned chat");
                }
            }
        }
    }

    private static void notificationChatGuards() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        com.tencent.mm.plugin.forcenotify.ui.ForceNotifyAcceptUI fn =
                new com.tencent.mm.plugin.forcenotify.ui.ForceNotifyAcceptUI();
        ViewGroup decor = (ViewGroup) fn.getWindow().getDecorView();
        ActionBarOverlayLayout ov = new ActionBarOverlayLayout(fn);
        ActionBarContainer bar = new ActionBarContainer(fn);
        Toolbar tb = new Toolbar(fn);
        Drawable nativeBg = new ColorDrawable(0xFFEDEDED);
        tb.setBackground(nativeBg);
        bar.addView(tb);
        ov.addView(bar);
        decor.addView(ov);
        decor.attach();
        NativeTopBarCards.init();
        XposedBridge.invoke(fn, "onPostResume", new Class<?>[0]);
        Handler.drain();
        java.lang.reflect.Method eligible = NativeTopBarCards.class.getDeclaredMethod("eligible", Activity.class);
        eligible.setAccessible(true);
        check(!(Boolean) eligible.invoke(null, fn), "NativeTopBarCards.eligible rejects .forcenotify. activities");
        check(tb.getBackground() == nativeBg && tb.getViewTreeObserver().listeners.isEmpty(),
                "NativeTopBarCards leaves .forcenotify. toolbar completely untouched");
        decor.detach();

        for (Activity payAct : new Activity[]{
                new com.tencent.mm.framework.app.UIPageFragmentActivity(),
                new com.tencent.mm.plugin.offline.ui.WalletOfflineCoinPurseUI(),
                new com.tencent.mm.plugin.collect.ui.CollectMainUI()
        }) {
            ViewGroup payDecor = (ViewGroup) payAct.getWindow().getDecorView();
            com.tencent.kinda.framework.app.KindaPlatformLayout kinda =
                    new com.tencent.kinda.framework.app.KindaPlatformLayout(payAct);
            ActionBarContainer payBar = new ActionBarContainer(payAct);
            Toolbar payTb = new Toolbar(payAct);
            Drawable payBg = new ColorDrawable(0xFF07C160);
            payTb.setBackground(payBg);
            payBar.addView(payTb);
            kinda.addView(payBar);
            payDecor.addView(kinda);
            payDecor.layout(0, 0, 1200, 2670);
            kinda.layout(0, 0, 1200, 2610);
            payBar.layout(0, 134, 1200, 278);
            payTb.layout(0, 0, 1200, 144);
            payDecor.attach();
            XposedBridge.invoke(payAct, "onPostResume", new Class<?>[0]);
            Handler.drain();
            check(!(Boolean) eligible.invoke(null, payAct),
                    "NativeTopBarCards.eligible rejects Kinda/offline/collect " + payAct.getClass().getSimpleName());
            check(payTb.getBackground() == payBg && payTb.getViewTreeObserver().listeners.isEmpty(),
                    "NativeTopBarCards leaves " + payAct.getClass().getSimpleName() + " toolbar untouched");
            payDecor.detach();
        }

        Activity hostWithKinda = new Activity();
        ViewGroup hostDecor = (ViewGroup) hostWithKinda.getWindow().getDecorView();
        com.tencent.kinda.framework.app.KindaPlatformLayout embeddedKinda =
                new com.tencent.kinda.framework.app.KindaPlatformLayout(hostWithKinda);
        ActionBarContainer embeddedBar = new ActionBarContainer(hostWithKinda);
        Toolbar embeddedTb = new Toolbar(hostWithKinda);
        embeddedBar.addView(embeddedTb);
        embeddedKinda.addView(embeddedBar);
        hostDecor.addView(embeddedKinda);
        hostDecor.layout(0, 0, 1200, 2670);
        embeddedKinda.layout(0, 0, 1200, 2610);
        embeddedBar.layout(0, 134, 1200, 278);
        embeddedTb.layout(0, 0, 1200, 144);
        check(NativeTopBarCards.findTopBar(hostDecor) == null,
                "NativeTopBarCards.findTopBar ignores toolbars nested inside KindaPlatformLayout");
    }

    private static void nativeBarsTopAnchoringAndGuards() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_PROGRESSIVE, true);
        SystemBarsCoordinator.forcedTop = 134;
        try {
            // 1. ListView at top=0 (MMPreference-style subpage) re-anchors item 0 below padded bar height.
            Activity lvAct = new Activity();
            lvAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup lvDecor = (ViewGroup) lvAct.getWindow().getDecorView();
            ActionBarOverlayLayout lvOverlay = new ActionBarOverlayLayout(lvAct);
            android.widget.FrameLayout lvContent = new android.widget.FrameLayout(lvAct);
            android.widget.ListView listView = new android.widget.ListView(lvAct);
            View firstRow = new View(lvAct);
            listView.addView(firstRow);
            lvContent.addView(listView);
            ActionBarContainer lvBar = new ActionBarContainer(lvAct);
            Toolbar lvToolbar = new Toolbar(lvAct);
            lvBar.setBackground(new ColorDrawable(0xFFEDEDED));
            lvToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup lvBack = new ViewGroup(lvAct); lvBack.setId(700); lvBack.setClickable(true);
            ImageView lvLeft = new ImageView(lvAct); lvLeft.setImageDrawable(new ColorDrawable(-1));
            lvBack.addView(lvLeft);
            lvToolbar.addView(lvBack);
            lvBar.addView(lvToolbar);
            lvOverlay.addView(lvContent);
            lvOverlay.addView(lvBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            lvDecor.addView(lvOverlay);
            lvDecor.layout(0, 0, 1200, 2670);
            lvOverlay.layout(0, 0, 1200, 2670);
            lvContent.layout(0, 144, 1200, 2670);
            listView.layout(0, 0, 1200, 2526);
            firstRow.layout(0, 0, 1200, 160);
            lvBar.layout(0, 0, 1200, 144);
            lvToolbar.layout(0, 0, 1200, 144);
            lvBack.layout(0, 0, 168, 144);
            lvLeft.layout(36, 36, 108, 108);
            lvOverlay.setOverlayMode(false);
            lvDecor.attach();

            NativeTopBarCards.init();
            XposedBridge.invoke(lvAct, "onPostResume", new Class<?>[0]);
            lvContent.layout(0, 0, 1200, 2670);
            listView.layout(0, 0, 1200, 2670);
            firstRow.layout(0, 0, 1200, 160);
            lvBar.layout(0, 134, 1200, 278);
            lvToolbar.layout(0, 0, 1200, 144);
            lvBack.layout(0, 0, 168, 144);
            lvLeft.layout(36, 36, 108, 108);
            android.view.ViewTreeObserver.OnPreDrawListener lvListener =
                    lvToolbar.getViewTreeObserver().listeners.get(0);
            check(!lvListener.onPreDraw(), "frame 2 pads ListView and defers selection until post-measure");
            check(listView.getPaddingTop() == 278 && listView.selectionFromTopCalls == 0
                            && firstRow.getTop() == 0,
                    "frame 2 does not call setSelectionFromTop while mListPadding.top is still stale 0");

            // Measure/layout pass updates ListView mListPadding.top = 278 before frame 3 draws.
            listView.layout(0, 0, 1200, 2670);
            firstRow.layout(0, 0, 1200, 160);
            check(listView.listPaddingTop == 278, "layout pass updates ListView listPaddingTop");
            check(!lvListener.onPreDraw(), "frame 3 runs post-measure setSelectionFromTop and skips unanchored frame");
            check(listView.selectionFromTopCalls == 1 && firstRow.getTop() == 278,
                    "ListView subpage re-anchors row 0 to y=278 after mListPadding.top updates (got top="
                            + firstRow.getTop() + ")");
            check(lvListener.onPreDraw(), "frame 4 settles after row 0 clears top bar");

            // Host setPadding writeback (e.g. bottom inset update with top=0) preserves 278 added clearance.
            XposedBridge.invoke(listView, "setPadding",
                    new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 0, 0, 72);
            check(listView.getPaddingTop() == 278 && listView.getPaddingBottom() == 72,
                    "scroller padding guard preserves added 278 top clearance across host bottom-inset writebacks");

            // Host rewriting container background to transparent while promoted must not drop promoted state.
            lvBar.setBackground(new ColorDrawable(0));
            lvListener.onPreDraw();
            NativeTopBarCards.Dressing lvDressing = (NativeTopBarCards.Dressing) lvToolbar.getBackground();
            check(lvDressing.promoted && listView.getPaddingTop() == 278,
                    "transparent host bar redraw keeps promoted state and top clearance");

            // Already-scrolled ListView (firstVisiblePosition > 0) must not jump back to position 0.
            int beforeCalls = listView.selectionFromTopCalls;
            listView.firstVisiblePosition = 3;
            lvListener.onPreDraw();
            check(listView.selectionFromTopCalls == beforeCalls,
                    "scrolled ListView never jumps back to top");
            XposedBridge.invoke(lvAct, "onDestroy", new Class<?>[0]);
            check(listView.getPaddingTop() == 0, "destroy restores ListView top padding to 0");
            XposedBridge.invoke(listView, "setPadding",
                    new Class<?>[]{int.class, int.class, int.class, int.class}, 0, 48, 0, 0);
            check(listView.getPaddingTop() == 48, "scroller padding guard detaches cleanly on destroy");

            // 2. RecyclerView subpage with canScrollVertically(-1)==true after padding, plus non-scrollable fallback.
            Activity rvAct = new Activity();
            rvAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup rvDecor = (ViewGroup) rvAct.getWindow().getDecorView();
            ActionBarOverlayLayout rvOverlay = new ActionBarOverlayLayout(rvAct);
            android.widget.FrameLayout rvContent = new android.widget.FrameLayout(rvAct);
            androidx.recyclerview.widget.RecyclerView rv = new androidx.recyclerview.widget.RecyclerView(rvAct);
            View rvFirst = new View(rvAct);
            rv.addView(rvFirst);
            rvContent.addView(rv);
            ActionBarContainer rvBar = new ActionBarContainer(rvAct);
            Toolbar rvToolbar = new Toolbar(rvAct);
            rvBar.setBackground(new ColorDrawable(0xFFEDEDED));
            rvToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup rvBack = new ViewGroup(rvAct); rvBack.setId(700); rvBack.setClickable(true);
            ImageView rvLeft = new ImageView(rvAct); rvLeft.setImageDrawable(new ColorDrawable(-1));
            rvBack.addView(rvLeft);
            rvToolbar.addView(rvBack);
            rvBar.addView(rvToolbar);
            rvOverlay.addView(rvContent);
            rvOverlay.addView(rvBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            rvDecor.addView(rvOverlay);
            rvDecor.layout(0, 0, 1200, 2670);
            rvOverlay.layout(0, 0, 1200, 2670);
            rvContent.layout(0, 144, 1200, 2670);
            rv.layout(0, 0, 1200, 2526);
            rvFirst.layout(0, 0, 1200, 160);
            rvBar.layout(0, 0, 1200, 144);
            rvToolbar.layout(0, 0, 1200, 144);
            rvBack.layout(0, 0, 168, 144);
            rvLeft.layout(36, 36, 108, 108);
            rvOverlay.setOverlayMode(false);
            rvDecor.attach();

            XposedBridge.invoke(rvAct, "onPostResume", new Class<?>[0]);
            rvContent.layout(0, 0, 1200, 2670);
            rv.layout(0, 0, 1200, 2670);
            rvFirst.layout(0, 0, 1200, 160);
            rvBar.layout(0, 134, 1200, 278);
            rvToolbar.layout(0, 0, 1200, 144);
            rvBack.layout(0, 0, 168, 144);
            rvLeft.layout(36, 36, 108, 108);
            android.view.ViewTreeObserver.OnPreDrawListener rvListener =
                    rvToolbar.getViewTreeObserver().listeners.get(0);
            check(!rvListener.onPreDraw() && rv.getPaddingTop() == 278,
                    "frame 2 pads RecyclerView to 278");
            check(rv.canScrollVertically(-1), "padded RecyclerView now reports canScrollVertically(-1)==true");
            check(!rvListener.onPreDraw() && rv.scrollByY == -278 && rvFirst.getTop() == 278,
                    "frame 3 scrolls RecyclerView item 0 down to y=278 despite canScrollVertically(-1) (got top="
                            + rvFirst.getTop() + ")");
            check(rvListener.onPreDraw(), "frame 4 RecyclerView settles");
            XposedBridge.invoke(rvAct, "onDestroy", new Class<?>[0]);

            // Short/non-scrollable RecyclerView where scrollBy does not shift falls back to scrollToPosition(0).
            Activity shortRvAct = new Activity();
            shortRvAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup shortDecor = (ViewGroup) shortRvAct.getWindow().getDecorView();
            ActionBarOverlayLayout shortOv = new ActionBarOverlayLayout(shortRvAct);
            android.widget.FrameLayout shortContent = new android.widget.FrameLayout(shortRvAct);
            androidx.recyclerview.widget.RecyclerView shortRv = new androidx.recyclerview.widget.RecyclerView(shortRvAct);
            shortRv.blockScrollBy = true;
            View shortFirst = new View(shortRvAct);
            shortRv.addView(shortFirst);
            shortContent.addView(shortRv);
            ActionBarContainer shortBar = new ActionBarContainer(shortRvAct);
            Toolbar shortToolbar = new Toolbar(shortRvAct);
            shortBar.setBackground(new ColorDrawable(0xFFEDEDED));
            shortToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup shortBack = new ViewGroup(shortRvAct); shortBack.setId(700); shortBack.setClickable(true);
            ImageView shortLeft = new ImageView(shortRvAct); shortLeft.setImageDrawable(new ColorDrawable(-1));
            shortBack.addView(shortLeft);
            shortToolbar.addView(shortBack);
            shortBar.addView(shortToolbar);
            shortOv.addView(shortContent);
            shortOv.addView(shortBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            shortDecor.addView(shortOv);
            shortDecor.layout(0, 0, 1200, 2670);
            shortOv.layout(0, 0, 1200, 2670);
            shortContent.layout(0, 144, 1200, 2670);
            shortRv.layout(0, 0, 1200, 2526);
            shortFirst.layout(0, 0, 1200, 160);
            shortBar.layout(0, 0, 1200, 144);
            shortToolbar.layout(0, 0, 1200, 144);
            shortBack.layout(0, 0, 168, 144);
            shortLeft.layout(36, 36, 108, 108);
            shortOv.setOverlayMode(false);
            shortDecor.attach();

            XposedBridge.invoke(shortRvAct, "onPostResume", new Class<?>[0]);
            shortContent.layout(0, 0, 1200, 2670);
            shortRv.layout(0, 0, 1200, 2670);
            shortFirst.layout(0, 0, 1200, 160);
            shortBar.layout(0, 134, 1200, 278);
            shortToolbar.layout(0, 0, 1200, 144);
            shortBack.layout(0, 0, 168, 144);
            shortLeft.layout(36, 36, 108, 108);
            android.view.ViewTreeObserver.OnPreDrawListener shortListener =
                    shortToolbar.getViewTreeObserver().listeners.get(0);
            shortListener.onPreDraw();
            shortListener.onPreDraw();
            check(shortRv.scrollToPositionCalls >= 1 && shortFirst.getTop() == 278,
                    "blocked scrollBy RecyclerView falls back to scrollToPosition(0) (got top="
                            + shortFirst.getTop() + ")");
            XposedBridge.invoke(shortRvAct, "onDestroy", new Class<?>[0]);

            // 3. ListView inside MMPullDownView + already-edge-to-edge subpage + status-padded toolbar.
            Activity pullAct = new Activity();
            pullAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup pullDecor = (ViewGroup) pullAct.getWindow().getDecorView();
            ActionBarOverlayLayout pullOverlay = new ActionBarOverlayLayout(pullAct);
            android.widget.FrameLayout pullContent = new android.widget.FrameLayout(pullAct);
            com.tencent.mm.ui.base.MMPullDownView pullView = new com.tencent.mm.ui.base.MMPullDownView(pullAct);
            android.widget.ListView pullList = new android.widget.ListView(pullAct);
            View pullRow = new View(pullAct);
            pullList.addView(pullRow);
            pullView.addView(pullList);
            pullContent.addView(pullView);
            ActionBarContainer pullBar = new ActionBarContainer(pullAct);
            Toolbar pullToolbar = new Toolbar(pullAct);
            pullBar.setBackground(new ColorDrawable(0xFFEDEDED));
            pullToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup pullBack = new ViewGroup(pullAct); pullBack.setId(700); pullBack.setClickable(true);
            ImageView pullLeft = new ImageView(pullAct); pullLeft.setImageDrawable(new ColorDrawable(-1));
            pullBack.addView(pullLeft);
            pullToolbar.addView(pullBack);
            pullBar.addView(pullToolbar);
            pullOverlay.addView(pullContent);
            pullOverlay.addView(pullBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            pullDecor.addView(pullOverlay);
            pullDecor.layout(0, 0, 1200, 2670);
            pullOverlay.layout(0, 0, 1200, 2670);
            pullContent.layout(0, 144, 1200, 2670);
            pullView.layout(0, 0, 1200, 2526);
            pullList.layout(0, 120, 1200, 2646);
            pullView.scrollY = 120;
            pullRow.layout(0, 0, 1200, 160);
            pullBar.layout(0, 0, 1200, 144);
            pullToolbar.layout(0, 0, 1200, 144);
            pullBack.layout(0, 0, 168, 144);
            pullLeft.layout(36, 36, 108, 108);
            pullOverlay.setOverlayMode(false);
            pullDecor.attach();

            XposedBridge.invoke(pullAct, "onPostResume", new Class<?>[0]);
            pullContent.layout(0, 0, 1200, 2670);
            pullView.layout(0, 0, 1200, 2670);
            pullList.layout(0, 120, 1200, 2790);
            pullRow.layout(0, 0, 1200, 160);
            pullBar.layout(0, 134, 1200, 278);
            pullToolbar.layout(0, 0, 1200, 144);
            pullBack.layout(0, 0, 168, 144);
            pullLeft.layout(36, 36, 108, 108);
            pullToolbar.getViewTreeObserver().listeners.get(0).onPreDraw();
            check(pullList.getPaddingTop() == 278,
                    "MMPullDownView-wrapped ListView receives full 278px top padding (got " + pullList.getPaddingTop() + ")");
            XposedBridge.invoke(pullAct, "onDestroy", new Class<?>[0]);

            // Toolbar carrying internal status paddingTop=134 (height=278) does NOT double-count strip to 412.
            Activity e2eAct = new Activity();
            e2eAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup e2eDecor = (ViewGroup) e2eAct.getWindow().getDecorView();
            ActionBarOverlayLayout e2eOv = new ActionBarOverlayLayout(e2eAct);
            android.widget.FrameLayout e2eContent = new android.widget.FrameLayout(e2eAct);
            android.widget.ListView e2eList = new android.widget.ListView(e2eAct);
            e2eContent.addView(e2eList);
            ActionBarContainer e2eBar = new ActionBarContainer(e2eAct);
            Toolbar e2eToolbar = new Toolbar(e2eAct);
            e2eBar.setBackground(new ColorDrawable(0xFFEDEDED));
            e2eToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup e2eBack = new ViewGroup(e2eAct); e2eBack.setId(700); e2eBack.setClickable(true);
            ImageView e2eLeft = new ImageView(e2eAct); e2eLeft.setImageDrawable(new ColorDrawable(-1));
            e2eBack.addView(e2eLeft);
            e2eToolbar.addView(e2eBack);
            e2eBar.addView(e2eToolbar);
            e2eOv.addView(e2eContent);
            e2eOv.addView(e2eBar, new android.widget.FrameLayout.LayoutParams(1200, 278));
            e2eDecor.addView(e2eOv);
            e2eDecor.layout(0, 0, 1200, 2670);
            e2eOv.layout(0, 0, 1200, 2670);
            e2eContent.layout(0, 0, 1200, 2670);
            e2eList.layout(0, 0, 1200, 2670);
            e2eBar.layout(0, 0, 1200, 278);
            e2eToolbar.layout(0, 0, 1200, 278);
            e2eToolbar.setPadding(0, 134, 0, 0);
            e2eBack.layout(0, 134, 168, 278);
            e2eLeft.layout(36, 36, 108, 108);
            e2eOv.setOverlayMode(false);
            e2eDecor.attach();

            XposedBridge.invoke(e2eAct, "onPostResume", new Class<?>[0]);
            e2eToolbar.getViewTreeObserver().listeners.get(0).onPreDraw();
            check(e2eList.getPaddingTop() == 278,
                    "edge-to-edge subpage with toolbar paddingTop=134 pads exactly 278 without double-counting (got "
                            + e2eList.getPaddingTop() + ")");
            XposedBridge.invoke(e2eAct, "onDestroy", new Class<?>[0]);

            // 4. Fixed top search/tab sibling in FrameLayout blocks promotion, while offscreen ViewPager tabs switch cleanly.
            Activity fixedAct = new Activity();
            fixedAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup fixedDecor = (ViewGroup) fixedAct.getWindow().getDecorView();
            ActionBarOverlayLayout fixedOv = new ActionBarOverlayLayout(fixedAct);
            android.widget.FrameLayout fixedContent = new android.widget.FrameLayout(fixedAct);
            android.widget.ListView fixedList = new android.widget.ListView(fixedAct);
            android.widget.TextView fixedHeader = new android.widget.TextView(fixedAct);
            fixedHeader.setText("Search");
            fixedContent.addView(fixedList);
            fixedContent.addView(fixedHeader);
            ActionBarContainer fixedBar = new ActionBarContainer(fixedAct);
            Toolbar fixedToolbar = new Toolbar(fixedAct);
            fixedBar.setBackground(new ColorDrawable(0xFFEDEDED));
            fixedToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup fixedBack = new ViewGroup(fixedAct); fixedBack.setId(700); fixedBack.setClickable(true);
            ImageView fixedLeft = new ImageView(fixedAct); fixedLeft.setImageDrawable(new ColorDrawable(-1));
            fixedBack.addView(fixedLeft);
            fixedToolbar.addView(fixedBack);
            fixedBar.addView(fixedToolbar);
            fixedOv.addView(fixedContent);
            fixedOv.addView(fixedBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            fixedDecor.addView(fixedOv);
            fixedDecor.layout(0, 0, 1200, 2670);
            fixedOv.layout(0, 0, 1200, 2670);
            fixedContent.layout(0, 278, 1200, 2670);
            fixedList.layout(0, 0, 1200, 2392);
            fixedHeader.layout(0, 0, 1200, 120);
            fixedBar.layout(0, 134, 1200, 278);
            fixedToolbar.layout(0, 0, 1200, 144);
            fixedBack.layout(0, 0, 168, 144);
            fixedLeft.layout(36, 36, 108, 108);
            fixedOv.setOverlayMode(false);
            fixedDecor.attach();

            XposedBridge.invoke(fixedAct, "onPostResume", new Class<?>[0]);
            NativeTopBarCards.Dressing fixedDressing = (NativeTopBarCards.Dressing) fixedToolbar.getBackground();
            check(fixedDressing != null && !fixedDressing.promoted && !fixedOv.isInOverlayMode()
                            && fixedList.getPaddingTop() == 0,
                    "fixed top header sibling overlaid on FrameLayout scroller blocks unsafe promotion");
            XposedBridge.invoke(fixedAct, "onDestroy", new Class<?>[0]);

            Activity pagerAct = new Activity();
            pagerAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup pagerDecor = (ViewGroup) pagerAct.getWindow().getDecorView();
            ActionBarOverlayLayout pagerOv = new ActionBarOverlayLayout(pagerAct);
            android.widget.FrameLayout pagerContent = new android.widget.FrameLayout(pagerAct);
            CustomViewPager pager = new CustomViewPager(pagerAct);
            android.widget.ListView tab0 = new android.widget.ListView(pagerAct);
            android.widget.ListView tab1 = new android.widget.ListView(pagerAct);
            pager.addView(tab0);
            pager.addView(tab1);
            pagerContent.addView(pager);
            ActionBarContainer pagerBar = new ActionBarContainer(pagerAct);
            Toolbar pagerToolbar = new Toolbar(pagerAct);
            pagerBar.setBackground(new ColorDrawable(0xFFEDEDED));
            pagerToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup pagerBack = new ViewGroup(pagerAct); pagerBack.setId(700); pagerBack.setClickable(true);
            ImageView pagerLeft = new ImageView(pagerAct); pagerLeft.setImageDrawable(new ColorDrawable(-1));
            pagerBack.addView(pagerLeft);
            pagerToolbar.addView(pagerBack);
            pagerBar.addView(pagerToolbar);
            pagerOv.addView(pagerContent);
            pagerOv.addView(pagerBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            pagerDecor.addView(pagerOv);
            pagerDecor.layout(0, 0, 1200, 2670);
            pagerOv.layout(0, 0, 1200, 2670);
            pagerContent.layout(0, 144, 1200, 2670);
            pager.layout(0, 0, 1200, 2526);
            tab0.layout(0, 0, 1200, 2526);
            tab1.layout(1200, 0, 2400, 2526);
            pagerBar.layout(0, 0, 1200, 144);
            pagerToolbar.layout(0, 0, 1200, 144);
            pagerBack.layout(0, 0, 168, 144);
            pagerLeft.layout(36, 36, 108, 108);
            pagerOv.setOverlayMode(false);
            pager.setCurrentItem(0);
            pagerDecor.attach();

            XposedBridge.invoke(pagerAct, "onPostResume", new Class<?>[0]);
            pagerContent.layout(0, 0, 1200, 2670);
            pager.layout(0, 0, 1200, 2670);
            tab0.layout(0, 0, 1200, 2670);
            tab1.layout(1200, 0, 2400, 2670);
            pagerBar.layout(0, 134, 1200, 278);
            pagerToolbar.layout(0, 0, 1200, 144);
            pagerBack.layout(0, 0, 168, 144);
            pagerLeft.layout(36, 36, 108, 108);
            android.view.ViewTreeObserver.OnPreDrawListener pagerListener =
                    pagerToolbar.getViewTreeObserver().listeners.get(0);
            pagerListener.onPreDraw();
            check(tab0.getPaddingTop() == 278 && tab1.getPaddingTop() == 0,
                    "ViewPager subpage pads active tab0 without touching offscreen tab1");
            pager.setCurrentItem(1);
            pagerListener.onPreDraw();
            check(tab1.getPaddingTop() == 278 && tab0.getPaddingTop() == 0,
                    "switching ViewPager tab moves 278px clearance from tab0 to tab1");
            XposedBridge.invoke(pagerAct, "onDestroy", new Class<?>[0]);
            Handler.drain();

            // 5. Real WeChat 8.0.76 MMWeUIBounceView subpage hierarchies (MainSettingsUI, MallIndexUIv2, static).
            // A) MainSettingsUI: FrostedContentView -> MMWeUIBounceView -> [dummy NestedScrollView(0px child), FrameLayout -> RelativeLayout -> RecyclerView]
            Activity setAct = new Activity();
            setAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup setDecor = (ViewGroup) setAct.getWindow().getDecorView();
            ActionBarOverlayLayout setOv = new ActionBarOverlayLayout(setAct);
            android.widget.FrameLayout setContent = new android.widget.FrameLayout(setAct);
            FrostedContentView setFrosted = new FrostedContentView(setAct);
            com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView setBounce =
                    new com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView(setAct);
            androidx.core.widget.NestedScrollView setDummyScroll =
                    new androidx.core.widget.NestedScrollView(setAct);
            android.widget.LinearLayout setDummyChild = new android.widget.LinearLayout(setAct);
            setDummyScroll.addView(setDummyChild);
            android.widget.FrameLayout setInnerFrame = new android.widget.FrameLayout(setAct);
            android.widget.RelativeLayout setInnerRel = new android.widget.RelativeLayout(setAct);
            androidx.recyclerview.widget.RecyclerView setRv = new androidx.recyclerview.widget.RecyclerView(setAct);
            View setRow = new View(setAct);
            setRv.addView(setRow);
            setInnerRel.addView(setRv);
            setInnerFrame.addView(setInnerRel);
            setBounce.addView(setDummyScroll);
            setBounce.addView(setInnerFrame);
            setFrosted.addView(setBounce);
            setContent.addView(setFrosted);
            ActionBarContainer setBar = new ActionBarContainer(setAct);
            Toolbar setToolbar = new Toolbar(setAct);
            setBar.setBackground(new ColorDrawable(0xFFEDEDED));
            setToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup setBack = new ViewGroup(setAct); setBack.setId(700); setBack.setClickable(true);
            ImageView setLeft = new ImageView(setAct); setLeft.setImageDrawable(new ColorDrawable(-1));
            setBack.addView(setLeft);
            setToolbar.addView(setBack);
            setBar.addView(setToolbar);
            setOv.addView(setContent);
            setOv.addView(setBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            setDecor.addView(setOv);

            setDecor.layout(0, 0, 1200, 2670);
            setOv.layout(0, 0, 1200, 2670);
            setContent.layout(0, 278, 1200, 2670);
            setFrosted.layout(0, 0, 1200, 2392);
            setBounce.layout(0, 0, 1200, 2392);
            setDummyScroll.layout(0, 0, 1200, 2392);
            setDummyChild.layout(0, 0, 1200, 0);
            setInnerFrame.layout(0, 0, 1200, 2392);
            setInnerRel.layout(0, 0, 1200, 2392);
            setRv.layout(0, 0, 1200, 2392);
            setRow.layout(0, 0, 1200, 160);
            setBar.layout(0, 134, 1200, 278);
            setToolbar.layout(0, 0, 1200, 144);
            setBack.layout(0, 0, 168, 144);
            setLeft.layout(36, 36, 108, 108);
            setOv.setOverlayMode(false);
            setDecor.attach();

            XposedBridge.invoke(setAct, "onPostResume", new Class<?>[0]);
            setContent.layout(0, 0, 1200, 2670);
            setFrosted.layout(0, 0, 1200, 2670);
            setBounce.layout(0, 0, 1200, 2670);
            setDummyScroll.layout(0, 0, 1200, 2670);
            setDummyChild.layout(0, 0, 1200, 0);
            setInnerFrame.layout(0, 0, 1200, 2670);
            setInnerRel.layout(0, 0, 1200, 2670);
            setRv.layout(0, 0, 1200, 2670);
            setRow.layout(0, 0, 1200, 160);
            setBar.layout(0, 134, 1200, 278);
            setToolbar.layout(0, 0, 1200, 144);
            setBack.layout(0, 0, 168, 144);
            setLeft.layout(36, 36, 108, 108);
            android.view.ViewTreeObserver.OnPreDrawListener setListener =
                    setToolbar.getViewTreeObserver().listeners.get(0);
            check(!setListener.onPreDraw(), "MainSettingsUI frame 2 pads RecyclerView, skipping dummy NestedScrollView");
            check(setDummyScroll.getPaddingTop() == 0 && setRv.getPaddingTop() == 278 && !setRv.getClipToPadding(),
                    "MainSettingsUI skips MMWeUIBounceView NestedScrollView backdrop and pads RecyclerView by 278");
            check(!setListener.onPreDraw() && setRow.getTop() == 278,
                    "MainSettingsUI frame 3 anchors row 0 to y=278 below top bar (got top=" + setRow.getTop() + ")");
            check(setListener.onPreDraw(), "MainSettingsUI frame 4 settles");
            XposedBridge.invoke(setAct, "onDestroy", new Class<?>[0]);

            // B) MallIndexUIv2: MMWeUIBounceView -> [dummy NestedScrollView, FrameLayout -> RelativeLayout -> ListView]
            Activity mallAct = new com.tencent.mm.plugin.mall.ui.MallIndexUIv2();
            mallAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup mallDecor = (ViewGroup) mallAct.getWindow().getDecorView();
            ActionBarOverlayLayout mallOv = new ActionBarOverlayLayout(mallAct);
            android.widget.FrameLayout mallContent = new android.widget.FrameLayout(mallAct);
            FrostedContentView mallFrosted = new FrostedContentView(mallAct);
            com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView mallBounce =
                    new com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView(mallAct);
            androidx.core.widget.NestedScrollView mallDummyScroll =
                    new androidx.core.widget.NestedScrollView(mallAct);
            android.widget.LinearLayout mallDummyChild = new android.widget.LinearLayout(mallAct);
            mallDummyScroll.addView(mallDummyChild);
            android.widget.FrameLayout mallInnerFrame = new android.widget.FrameLayout(mallAct);
            android.widget.RelativeLayout mallInnerRel = new android.widget.RelativeLayout(mallAct);
            android.widget.ListView mallLv = new android.widget.ListView(mallAct);
            View mallRow = new View(mallAct);
            mallLv.addView(mallRow);
            mallInnerRel.addView(mallLv);
            mallInnerFrame.addView(mallInnerRel);
            mallBounce.addView(mallDummyScroll);
            mallBounce.addView(mallInnerFrame);
            mallFrosted.addView(mallBounce);
            mallContent.addView(mallFrosted);
            ActionBarContainer mallBar = new ActionBarContainer(mallAct);
            Toolbar mallToolbar = new Toolbar(mallAct);
            mallBar.setBackground(new ColorDrawable(0xFFEDEDED));
            mallToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            Drawable nativeMallBar = mallBar.getBackground(), nativeMallToolbar = mallToolbar.getBackground();
            ViewGroup mallBack = new ViewGroup(mallAct); mallBack.setId(700); mallBack.setClickable(true);
            ImageView mallLeft = new ImageView(mallAct); mallLeft.setImageDrawable(new ColorDrawable(-1));
            mallBack.addView(mallLeft);
            mallToolbar.addView(mallBack);
            mallBar.addView(mallToolbar);
            mallOv.addView(mallContent);
            mallOv.addView(mallBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            mallDecor.addView(mallOv);

            mallDecor.layout(0, 0, 1200, 2670);
            mallOv.layout(0, 0, 1200, 2670);
            mallContent.layout(0, 278, 1200, 2670);
            mallFrosted.layout(0, 0, 1200, 2392);
            mallBounce.layout(0, 0, 1200, 2392);
            mallDummyScroll.layout(0, 0, 1200, 2392);
            mallDummyChild.layout(0, 0, 1200, 0);
            mallInnerFrame.layout(0, 0, 1200, 2392);
            mallInnerRel.layout(0, 0, 1200, 2392);
            mallLv.layout(0, 0, 1200, 2392);
            mallRow.layout(0, 0, 1200, 160);
            mallBar.layout(0, 134, 1200, 278);
            mallToolbar.layout(0, 0, 1200, 144);
            mallBack.layout(0, 0, 168, 144);
            mallLeft.layout(36, 36, 108, 108);
            mallOv.setOverlayMode(false);
            mallDecor.attach();

            FeedCards.image = new ImageView(mallAct);
            XposedBridge.invoke(mallAct, "onPostResume", new Class<?>[0]);
            NativeTopBarCards.Dressing services = (NativeTopBarCards.Dressing) mallToolbar.getBackground();
            check(services.overlay && !services.promoted && mallBar.getBackground() == null
                            && mallLv.getPaddingTop() == 0,
                    "services clears native chrome on the first wallpaper frame without shifting the list");
            FeedCards.image = null;
            XposedBridge.invoke(mallAct, "onPostResume", new Class<?>[0]);
            mallContent.layout(0, 0, 1200, 2670);
            mallFrosted.layout(0, 0, 1200, 2670);
            mallBounce.layout(0, 0, 1200, 2670);
            mallDummyScroll.layout(0, 0, 1200, 2670);
            mallDummyChild.layout(0, 0, 1200, 0);
            mallInnerFrame.layout(0, 0, 1200, 2670);
            mallInnerRel.layout(0, 0, 1200, 2670);
            mallLv.layout(0, 0, 1200, 2670);
            mallRow.layout(0, 0, 1200, 160);
            mallBar.layout(0, 134, 1200, 278);
            mallToolbar.layout(0, 0, 1200, 144);
            mallBack.layout(0, 0, 168, 144);
            mallLeft.layout(36, 36, 108, 108);
            android.view.ViewTreeObserver.OnPreDrawListener mallListener =
                    mallToolbar.getViewTreeObserver().listeners.get(0);
            check(mallListener.onPreDraw() && mallToolbar.getBackground() == nativeMallToolbar
                            && mallBar.getBackground() == nativeMallBar,
                    "services restores both native header fills when wallpaper is removed");
            check(mallDummyScroll.getPaddingTop() == 0 && mallLv.getPaddingTop() == 0 && mallRow.getTop() == 0,
                    "services preserves both scroll insets and row positions without wallpaper");
            XposedBridge.invoke(mallAct, "onDestroy", new Class<?>[0]);

            // C) Static page inside MMWeUIBounceView (only dummy NestedScrollView + static FrameLayout): not promoted.
            Activity statAct = new Activity();
            statAct.getResources().getDisplayMetrics().density = 3f;
            ViewGroup statDecor = (ViewGroup) statAct.getWindow().getDecorView();
            ActionBarOverlayLayout statOv = new ActionBarOverlayLayout(statAct);
            android.widget.FrameLayout statContent = new android.widget.FrameLayout(statAct);
            com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView statBounce =
                    new com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView(statAct);
            androidx.core.widget.NestedScrollView statDummyScroll =
                    new androidx.core.widget.NestedScrollView(statAct);
            android.widget.LinearLayout statDummyChild = new android.widget.LinearLayout(statAct);
            statDummyScroll.addView(statDummyChild);
            android.widget.FrameLayout statBody = new android.widget.FrameLayout(statAct);
            android.widget.TextView statText = new android.widget.TextView(statAct);
            statText.setText("Static");
            statBody.addView(statText);
            statBounce.addView(statDummyScroll);
            statBounce.addView(statBody);
            statContent.addView(statBounce);
            ActionBarContainer statBar = new ActionBarContainer(statAct);
            Toolbar statToolbar = new Toolbar(statAct);
            statBar.setBackground(new ColorDrawable(0xFFEDEDED));
            statToolbar.setBackground(new ColorDrawable(0xFFEDEDED));
            ViewGroup statBack = new ViewGroup(statAct); statBack.setId(700); statBack.setClickable(true);
            ImageView statLeft = new ImageView(statAct); statLeft.setImageDrawable(new ColorDrawable(-1));
            statBack.addView(statLeft);
            statToolbar.addView(statBack);
            statBar.addView(statToolbar);
            statOv.addView(statContent);
            statOv.addView(statBar, new android.widget.FrameLayout.LayoutParams(1200, 144));
            statDecor.addView(statOv);

            statDecor.layout(0, 0, 1200, 2670);
            statOv.layout(0, 0, 1200, 2670);
            statContent.layout(0, 278, 1200, 2670);
            statBounce.layout(0, 0, 1200, 2392);
            statDummyScroll.layout(0, 0, 1200, 2392);
            statDummyChild.layout(0, 0, 1200, 0);
            statBody.layout(0, 0, 1200, 2392);
            statText.layout(0, 0, 1200, 160);
            statBar.layout(0, 134, 1200, 278);
            statToolbar.layout(0, 0, 1200, 144);
            statBack.layout(0, 0, 168, 144);
            statLeft.layout(36, 36, 108, 108);
            statOv.setOverlayMode(false);
            statDecor.attach();

            XposedBridge.invoke(statAct, "onPostResume", new Class<?>[0]);
            NativeTopBarCards.Dressing statDressing = (NativeTopBarCards.Dressing) statToolbar.getBackground();
            check(statDressing != null && !statDressing.promoted && !statOv.isInOverlayMode()
                            && statDummyScroll.getPaddingTop() == 0,
                    "static MMWeUIBounceView page without real scroller does not promote");
            XposedBridge.invoke(statAct, "onDestroy", new Class<?>[0]);

            // 6. NativeTopBarCards.eligible rejects any *Chatting* subclass activity.
            java.lang.reflect.Method eligible = NativeTopBarCards.class.getDeclaredMethod("eligible", Activity.class);
            eligible.setAccessible(true);
            check(!(Boolean) eligible.invoke(null, new BizChattingUI()),
                    "NativeTopBarCards.eligible rejects *Chatting* activity classes");
        } finally {
            SystemBarsCoordinator.forcedTop = 0;
        }
    }

    private static void homeTopBarTitleNoFlash() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_ENABLED, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_HIDE_TITLE, true);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, true);

        LauncherUI activity = new LauncherUI();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ActionBarOverlayLayout overlay = new ActionBarOverlayLayout(activity);
        ViewGroup content = new ViewGroup(activity); content.setId(android.R.id.content);
        CustomViewPager pager = new CustomViewPager(activity);
        ActionBarContainer bar = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);

        TextView text1 = new TextView(activity);
        text1.setId(android.R.id.text1);
        text1.setText("微信");
        TextView directTitle = new TextView(activity);
        directTitle.setText("微信");
        ViewGroup profile = new ViewGroup(activity);
        profile.setTag("w\u0435\u0445_top_profile");
        TextView profileName = new TextView(activity);
        profileName.setText("Nick");
        profile.addView(profileName);

        ViewGroup plusAction = new ViewGroup(activity); plusAction.setClickable(true);
        WeImageView plusIcon = new WeImageView(activity); plusIcon.setImageDrawable(new ColorDrawable(-1));
        plusAction.addView(plusIcon);

        FrostedContentView convFrosted = new FrostedContentView(activity);
        ConversationListView convList = new ConversationListView(activity);
        android.widget.RelativeLayout replicaBar = new android.widget.RelativeLayout(activity);
        View upIndicator = new View(activity);
        upIndicator.setId(700);
        replicaBar.addView(upIndicator);
        convList.addView(replicaBar);
        convFrosted.addView(convList);

        FrostedContentView contactsFrosted = new FrostedContentView(activity);
        android.widget.ListView contactsList = new android.widget.ListView(activity);
        contactsFrosted.addView(contactsList);

        FrostedContentView discoverFrosted = new FrostedContentView(activity);
        android.widget.ListView discoverList = new android.widget.ListView(activity);
        discoverFrosted.addView(discoverList);

        pager.addView(convFrosted);
        pager.addView(contactsFrosted);
        pager.addView(discoverFrosted);
        content.addView(pager);
        toolbar.addView(text1);
        toolbar.addView(directTitle);
        ViewGroup homeRow = new ViewGroup(activity);
        homeRow.setId(0x7f090155);
        View searchAction = new View(activity);
        searchAction.setClickable(true);
        homeRow.addView(profile);
        homeRow.addView(searchAction);
        homeRow.addView(plusAction);
        toolbar.addView(homeRow);
        bar.addView(toolbar);
        overlay.addView(content);
        overlay.addView(bar);
        decor.addView(overlay);

        decor.layout(0, 0, 1200, 2670);
        overlay.layout(0, 0, 1200, 2670);
        content.layout(0, 0, 1200, 2670);
        pager.layout(0, 0, 1200, 2670);
        bar.layout(0, 0, 1200, 278);
        toolbar.layout(0, 134, 1200, 278);
        text1.layout(200, 36, 400, 108);
        directTitle.layout(200, 36, 400, 108);
        View homeMask = new View(activity);
        content.addView(homeMask);
        homeMask.setBackground(new ColorDrawable(-1));
        homeMask.layout(0, 0, 1200, 134);
        homeRow.layout(0, 0, 1200, 144);
        searchAction.layout(912, 0, 1056, 144);
        profile.layout(0, 12, 300, 132);
        plusAction.layout(1056, 0, 1200, 144);
        plusIcon.layout(24, 36, 96, 108);
        convFrosted.layout(0, 0, 1200, 2670);
        convFrosted.setPadding(0, 278, 0, 0);
        convList.layout(0, 0, 1200, 2670);
        replicaBar.layout(0, 134, 1200, 278);
        upIndicator.layout(0, 0, 138, 144);
        contactsFrosted.layout(1200, 0, 2400, 2670);
        discoverFrosted.layout(2400, 0, 3600, 2670);
        pager.setCurrentItem(0);
        decor.attach();

        HomeTopBarCards.init();
        XposedBridge.invoke(activity, "onResume", new Class<?>[0]);
        Handler.drain();

        android.view.ViewTreeObserver.OnPreDrawListener listener =
                toolbar.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(text1.getVisibility() == View.INVISIBLE && directTitle.getVisibility() == View.INVISIBLE
                        && profileName.getVisibility() == View.VISIBLE && replicaBar.getAlpha() == 0f,
                "initial home attach hides all title views and pull-down replica while leaving profile visible");

        // 1. Returning from chat while ChatWindowInsetsCoordinator.topOwned is still true:
        //    both synchronous host writebacks and direct pre-draw drift are suppressed without flashing "微信".
        ChatWindowInsetsCoordinator.topOwned = true;
        try {
            SystemBarsCoordinator.foreground = true;
            activity.getWindow().setStatusBarColor(0xff102030);
            bar.setBackground(new ColorDrawable(-1));
            homeMask.setBackground(new ColorDrawable(-1));
            listener.onPreDraw();
            check(bar.getBackground() == null && homeMask.getBackground() == null
                            && activity.getWindow().getStatusBarColor() == 0xff102030,
                    "home container stays clear while active chat controls the shared status bar");
            SystemBarsCoordinator.foreground = false;
            activity.getWindow().setStatusBarColor(-1);
            XposedBridge.invoke(bar, "setBackgroundDrawable", new Class<?>[]{Drawable.class}, new ColorDrawable(-1));
            XposedBridge.invoke(toolbar, "setBackgroundDrawable", new Class<?>[]{Drawable.class}, new ColorDrawable(-1));
            check(bar.getBackground() == null && toolbar.getBackground() instanceof HomeTopBarCards.Cards,
                    "late home toolbar and container repaints cannot cover the returning list");
            listener.onPreDraw();
            check(activity.getWindow().getStatusBarColor() == 0, "verified home takes over before chat inset release");
            SystemBarsCoordinator.foreground = null;
            XposedBridge.invoke(text1, "setVisibility", new Class<?>[]{int.class}, View.VISIBLE);
            XposedBridge.invoke(directTitle, "setVisibility", new Class<?>[]{int.class}, View.VISIBLE);
            XposedBridge.invoke(replicaBar, "setAlpha", new Class<?>[]{float.class}, 1f);
            check(text1.getVisibility() == View.INVISIBLE && directTitle.getVisibility() == View.INVISIBLE
                            && replicaBar.getAlpha() == 0f,
                    "title and replica guards synchronously block visibility/alpha flash when returning from chat");

            text1.setVisibility(View.VISIBLE);
            replicaBar.setAlpha(0.9f);
            check(listener.onPreDraw(), "chat-owned pre-draw still yields true to embedded chat");
            check(text1.getVisibility() == View.INVISIBLE && replicaBar.getAlpha() == 0f,
                    "onPreDraw re-hides drifted title and replica even while chatOwnsTop is true");
        } finally {
            ChatWindowInsetsCoordinator.topOwned = false;
        }

        View me = new View(activity);
        pager.addView(me);
        me.layout(3600, 0, 4800, 2670);
        pager.setCurrentItem(3);
        listener.onPreDraw();
        check(toolbar.getTransitionAlpha() == 0f, "Me owns its header");
        pager.offset = -600;
        listener.onPreDraw();
        check(toolbar.getTransitionAlpha() == 1f && toolbar.getTranslationX() == -600f,
                "Discover toolbar follows content halfway through swipe");
        check(homeRow.getTransitionAlpha() == 0f, "preview excludes the animated native row during swipe");
        pager.offset = 0;
        listener.onPreDraw();
        check(toolbar.getTransitionAlpha() == 0f && toolbar.getTranslationX() == 0f,
                "cancelled swipe restores Me without a displaced toolbar");
        check(homeRow.getTransitionAlpha() == 1f, "cancelled swipe releases native row");
        searchAction.setVisibility(View.GONE);
        pager.setCurrentItem(2);
        listener.onPreDraw();
        check(homeRow.getTransitionAlpha() == 0f, "partial menu cannot draw over the preview on landing");
        searchAction.setVisibility(View.VISIBLE);
        listener.onPreDraw();
        check(homeRow.getTransitionAlpha() == 1f, "complete menu takes over on its first ready frame");
        check(toolbar.getTransitionAlpha() == 1f && toolbar.getTranslationX() == 0f,
                "direct switch shows Discover toolbar without a delayed fade");

        // 2. Entering Discover ("发现"): host setText("发现") + setVisibility(VISIBLE) on existing and new title views
        //    must stay INVISIBLE from the very first call (zero 1-frame flash).
        pager.setCurrentItem(2);
        XposedBridge.invoke(text1, "setText", new Class<?>[]{CharSequence.class}, "发现");
        XposedBridge.invoke(text1, "setVisibility", new Class<?>[]{int.class}, View.VISIBLE);
        check(text1.getVisibility() == View.INVISIBLE && "发现".equals(String.valueOf(text1.getText())),
                "switching to Discover keeps guarded title INVISIBLE synchronously across setText and setVisibility");

        TextView lateDiscoverTitle = new TextView(activity);
        lateDiscoverTitle.setId(android.R.id.text1);
        toolbar.addView(lateDiscoverTitle);
        lateDiscoverTitle.layout(450, 36, 750, 108);
        XposedBridge.invoke(lateDiscoverTitle, "setText", new Class<?>[]{CharSequence.class}, "发现");
        XposedBridge.invoke(lateDiscoverTitle, "setVisibility", new Class<?>[]{int.class}, View.VISIBLE);
        check(lateDiscoverTitle.getVisibility() == View.INVISIBLE,
                "newly added Discover title TextView is hidden synchronously before first draw");

        // 3. Returning from Moments to Discover: onResume hides drifted titles synchronously before Handler.drain().
        text1.setVisibility(View.VISIBLE);
        XposedBridge.invoke(activity, "onResume", new Class<?>[0]);
        check(text1.getVisibility() == View.INVISIBLE,
                "returning from Moments via onResume hides drifted Discover title synchronously before next frame");
        Handler.drain();

        // 4. Disabling hideTitle & overlay restores latest host visibility/alpha and detaches guards cleanly.
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_HIDE_TITLE, false);
        dev.weliquid.WexStore.INSTANCE.flags.put(HomeTopBarCards.KEY_OVERLAY, false);
        HomeTopBarCards.refresh();
        Handler.drain();
        check(text1.getVisibility() == View.VISIBLE && lateDiscoverTitle.getVisibility() == View.VISIBLE
                        && Math.abs(replicaBar.getAlpha() - 0.9f) < 0.01f,
                "disabling hideTitle and overlay restores latest host title visibility and replica alpha");

        XposedBridge.invoke(activity, "onDestroy", new Class<?>[0]);
        text1.setVisibility(View.INVISIBLE);
        XposedBridge.invoke(text1, "setVisibility", new Class<?>[]{int.class}, View.VISIBLE);
        check(text1.getVisibility() == View.VISIBLE, "title visibility guard detaches cleanly on destroy");
    }

    private static void homeTopBarStableOnSidebarScaleAndPullDown() {
        Activity activity = new Activity();
        activity.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup contentHost = new ViewGroup(activity);
        ActionBarContainer bar = new ActionBarContainer(activity);
        Toolbar toolbar = new Toolbar(activity);
        ViewGroup profile = new ViewGroup(activity);
        profile.setTag("w\u0435\u0445_top_profile");
        ViewGroup menuView = new ViewGroup(activity);
        ViewGroup searchAction = new ViewGroup(activity); searchAction.setClickable(true);
        WeImageView searchIcon = new WeImageView(activity); searchIcon.setImageDrawable(new ColorDrawable(-1));
        ViewGroup plusAction = new ViewGroup(activity); plusAction.setClickable(true);
        WeImageView plusIcon = new WeImageView(activity); plusIcon.setImageDrawable(new ColorDrawable(-1));
        decor.addView(contentHost);
        contentHost.addView(bar);
        bar.addView(toolbar);
        toolbar.addView(profile);
        toolbar.addView(menuView);
        menuView.addView(searchAction); searchAction.addView(searchIcon);
        menuView.addView(plusAction); plusAction.addView(plusIcon);

        decor.layout(0, 0, 1200, 2670);
        contentHost.layout(0, 0, 1200, 2670);
        bar.layout(0, 134, 1200, 278);
        toolbar.layout(0, 0, 1200, 144);
        profile.layout(0, 12, 300, 132);
        menuView.layout(912, 0, 1200, 144);
        searchAction.layout(0, 0, 144, 144); searchIcon.layout(48, 36, 120, 108);
        plusAction.layout(144, 0, 288, 144); plusIcon.layout(24, 36, 96, 108);
        decor.attach();

        HomeTopBarCards.Cards cards = new HomeTopBarCards.Cards(toolbar);
        check(cards.layout(toolbar) && cards.rightButtons.size() == 2,
                "baseline home top bar shows search and plus circular cards");
        float restSearchLeft = cards.rightButtons.get(0).left;
        float restPlusRight = cards.rightButtons.get(1).right;
        float restMenuTx = menuView.getTranslationX();
        float restSearchIconTx = searchIcon.getTranslationX();
        float restPlusIconTx = plusIcon.getTranslationX();

        // 1. Swiping into the home sidebar scales the entire content tree (scale=0.95) and translates it:
        //    cards and icon shifts must stay in local toolbar space with zero drift from getLocationInWindow().
        contentHost.setScaleX(0.95f);
        contentHost.setScaleY(0.95f);
        contentHost.setTranslationX(21f);
        contentHost.setTranslationY(24f);
        check(!cards.layout(toolbar),
                "sidebar 0.95x scaling triggers zero false card geometry change or drift");
        check(cards.rightButtons.size() == 2
                        && Math.abs(cards.rightButtons.get(0).left - restSearchLeft) < 0.1f
                        && Math.abs(cards.rightButtons.get(1).right - restPlusRight) < 0.1f,
                "sidebar scaling keeps search/plus card positions identical in local toolbar coordinates");
        check(Math.abs(menuView.getTranslationX() - restMenuTx) < 0.1f
                        && Math.abs(searchIcon.getTranslationX() - restSearchIconTx) < 0.1f
                        && Math.abs(plusIcon.getTranslationX() - restPlusIconTx) < 0.1f,
                "sidebar scaling keeps search/plus icons centered inside their cards without offset");
        contentHost.setScaleX(1f);
        contentHost.setScaleY(1f);
        contentHost.setTranslationX(0f);
        contentHost.setTranslationY(0f);

        // 2. Pulling down to the Recent page translates the bar down and may clear clickable flags:
        //    both search and plus circles must remain visible and icons stay centered.
        bar.setTranslationY(240f);
        searchAction.setClickable(false);
        plusAction.setClickable(false);
        cards.layout(toolbar);
        check(cards.rightButtons.size() == 2
                        && Math.abs(cards.rightButtons.get(0).left - restSearchLeft) < 0.1f
                        && Math.abs(cards.rightButtons.get(1).right - restPlusRight) < 0.1f,
                "pull-down non-clickable actions preserve search and plus card backgrounds");
        check(Math.abs(menuView.getTranslationX() - restMenuTx) < 0.1f
                        && Math.abs(searchIcon.getTranslationX() - restSearchIconTx) < 0.1f
                        && Math.abs(plusIcon.getTranslationX() - restPlusIconTx) < 0.1f,
                "pull-down non-clickable actions keep icons aligned with their cards");

        // 3. Fresh Cards instance encountering already non-clickable icons still falls back cleanly.
        cards.stop();
        menuView.setTranslationX(0f);
        searchIcon.setTranslationX(0f);
        plusIcon.setTranslationX(0f);
        HomeTopBarCards.Cards coldCards = new HomeTopBarCards.Cards(toolbar);
        check(coldCards.layout(toolbar) && coldCards.rightButtons.size() == 2
                        && Math.abs(coldCards.rightButtons.get(1).right - restPlusRight) < 0.1f,
                "cold icon fallback preserves right circles even before clickable state returns");

        // 4. Hiding an action via GONE or alpha=0 still removes its circle properly.
        searchAction.setAlpha(0f);
        check(coldCards.layout(toolbar) && coldCards.rightButtons.size() == 1,
                "transparent action removes its circle instead of drawing an empty card");
        coldCards.stop();
    }

    private static void unifiedPressFeedbackAcrossTopBars() throws Throwable {
        // 1. Home top bar circular action buttons get HeaderButtonRipple + press scale + clean restore.
        LauncherUI home = new LauncherUI();
        home.getResources().getDisplayMetrics().density = 3f;
        ViewGroup decor = (ViewGroup) home.getWindow().getDecorView();
        Toolbar toolbar = new Toolbar(home);
        ViewGroup menuView = new ViewGroup(home);
        ViewGroup searchAction = new ViewGroup(home);
        searchAction.setClickable(true);
        android.graphics.drawable.RippleDrawable searchRipple =
                new android.graphics.drawable.RippleDrawable();
        searchAction.setBackground(searchRipple);
        ImageView searchIcon = new ImageView(home);
        searchIcon.setImageDrawable(new ColorDrawable(-1));
        searchAction.addView(searchIcon);
        menuView.addView(searchAction);
        toolbar.addView(menuView);
        decor.addView(toolbar);
        decor.layout(0, 0, 1200, 2670);
        toolbar.layout(0, 134, 1200, 278);
        menuView.layout(912, 0, 1200, 144);
        searchAction.layout(144, 0, 288, 144);
        searchIcon.layout(36, 36, 108, 108);
        decor.attach();

        HomeTopBarCards.Cards cards = new HomeTopBarCards.Cards(toolbar);
        check(cards.layout(toolbar) && searchAction.getForeground() instanceof HeaderButtonRipple
                        && searchAction.getBackground() == null,
                "Home top bar binds HeaderButtonRipple and suppresses native RippleDrawable");
        searchAction.getForeground().setState(new int[]{android.R.attr.state_pressed});
        check(Math.abs(searchAction.getScaleX() - HeaderButtonRipple.PRESSED_SCALE) < 0.005f
                        && Math.abs(cards.press.scaleFor(searchAction) - HeaderButtonRipple.PRESSED_SCALE) < 0.005f,
                "Home top bar circular button scales to " + HeaderButtonRipple.PRESSED_SCALE + " on press");
        searchAction.getForeground().setState(new int[0]);
        check(Math.abs(searchAction.getScaleX() - 1f) < 0.005f,
                "Home top bar circular button returns to 1f on release");
        cards.stop();
        check(searchAction.getForeground() == null && searchAction.getBackground() == searchRipple
                        && searchAction.getScaleX() == 1f,
                "Home top bar stop() restores foreground, native ripple background, and scale");

        // 2. Native subpage top bar circular buttons get HeaderButtonRipple + clean restore.
        Activity sub = new Activity();
        sub.getResources().getDisplayMetrics().density = 3f;
        ViewGroup subDecor = (ViewGroup) sub.getWindow().getDecorView();
        ViewGroup subContent = new ViewGroup(sub); subContent.setId(android.R.id.content);
        ActionBarContainer subBar = new ActionBarContainer(sub);
        Toolbar subToolbar = new Toolbar(sub);
        ViewGroup subBack = new ViewGroup(sub); subBack.setId(700); subBack.setClickable(true);
        android.graphics.drawable.StateListDrawable backNativeBg =
                new android.graphics.drawable.StateListDrawable();
        subBack.setBackground(backNativeBg);
        ImageView subLeft = new ImageView(sub); subLeft.setImageDrawable(new ColorDrawable(-1));
        ImageView subMore = new ImageView(sub); subMore.setImageDrawable(new ColorDrawable(-1));
        subMore.setClickable(true);
        subBack.addView(subLeft);
        subToolbar.addView(subBack);
        subToolbar.addView(subMore);
        subBar.addView(subToolbar);
        subDecor.addView(subContent);
        subDecor.addView(subBar);
        subDecor.layout(0, 0, 1200, 2670);
        subContent.layout(0, 278, 1200, 2670);
        subBar.layout(0, 0, 1200, 278);
        subToolbar.layout(0, 134, 1200, 278);
        subBack.layout(0, 0, 144, 144);
        subLeft.layout(24, 36, 96, 108);
        subMore.layout(1056, 0, 1200, 144);
        subDecor.attach();

        NativeTopBarCards.Dressing dressing = new NativeTopBarCards.Dressing(sub, subToolbar, subContent);
        dressing.update(java.util.List.of(subLeft, subMore));
        check(subBack.getForeground() instanceof HeaderButtonRipple && subBack.getBackground() == null
                        && subMore.getForeground() instanceof HeaderButtonRipple,
                "Native subpage top bar binds HeaderButtonRipple across back and menu circles");
        subMore.getForeground().setState(new int[]{android.R.attr.state_pressed});
        check(Math.abs(subMore.getScaleX() - HeaderButtonRipple.PRESSED_SCALE) < 0.005f,
                "Native subpage circular button scales cleanly on press");
        subMore.getForeground().setState(new int[0]);
        dressing.dispose();
        check(subBack.getForeground() == null && subBack.getBackground() == backNativeBg
                        && subMore.getForeground() == null && subMore.getScaleX() == 1f,
                "Native subpage dispose() restores foreground, state-list background, and scale");

        // 3. Moments top bar back + camera circles get unified press scale and preserve long-click.
        ImproveSnsTimelineUI sns = new ImproveSnsTimelineUI();
        sns.getResources().getDisplayMetrics().density = 3f;
        ViewGroup snsDecor = (ViewGroup) sns.getWindow().getDecorView();
        ViewGroup snsContent = new ViewGroup(sns); snsContent.setId(android.R.id.content);
        ActionBarContainer snsBar = new ActionBarContainer(sns);
        Toolbar snsToolbar = new Toolbar(sns);
        ViewGroup snsBack = new ViewGroup(sns); snsBack.setId(700); snsBack.setClickable(true);
        WeImageView snsArrow = new WeImageView(sns); snsArrow.setImageDrawable(new ColorDrawable(-1));
        WeImageView snsCam = new WeImageView(sns); snsCam.setImageDrawable(new ColorDrawable(-1));
        snsCam.setClickable(true);
        snsBack.addView(snsArrow);
        snsToolbar.addView(snsBack);
        snsToolbar.addView(snsCam);
        snsBar.addView(snsToolbar);
        snsDecor.addView(snsContent);
        snsDecor.addView(snsBar);
        snsDecor.layout(0, 0, 1200, 2670);
        snsContent.layout(0, 0, 1200, 2670);
        snsBar.layout(0, 0, 1200, 278);
        snsToolbar.layout(0, 134, 1200, 278);
        snsBack.layout(0, 0, 120, 144); snsArrow.layout(24, 0, 96, 144);
        snsCam.layout(1032, 0, 1200, 144);
        snsDecor.attach();

        MomentsTopBarCards.Session snsSession = new MomentsTopBarCards.Session(sns, snsToolbar);
        snsSession.sync();
        check(snsBack.getForeground() instanceof HeaderButtonRipple
                        && snsCam.getForeground() instanceof HeaderButtonRipple,
                "Moments top bar binds unified HeaderButtonRipple on back and camera circles");
        snsCam.getForeground().setState(new int[]{android.R.attr.state_pressed});
        check(Math.abs(snsCam.getScaleX() - HeaderButtonRipple.PRESSED_SCALE) < 0.005f,
                "Moments camera button scales cleanly on press");
        snsCam.getForeground().setState(new int[0]);
        snsSession.dispose();
        check(snsBack.getForeground() == null && snsCam.getForeground() == null && snsCam.getScaleX() == 1f,
                "Moments top bar dispose() restores foregrounds and scale");
    }

    private static final class BizChattingUI extends Activity {
        @Override public String getPackageName() { return "com.tencent.mm"; }
    }
}
