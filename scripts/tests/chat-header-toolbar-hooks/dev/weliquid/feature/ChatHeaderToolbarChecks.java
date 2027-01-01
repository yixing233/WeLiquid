package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.appcompat.widget.ActionBarContainer;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.ui.chatting.ChattingUI;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.callbacks.XC_LoadPackage;
import dev.weliquid.WexStore;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Actual feature init/callbacks and real ChatToolbarLifecycle/ChatToolbarViews. */
public final class ChatHeaderToolbarChecks {
    private static int checks;
    private static final String TOOLBAR = "wex_chat_toolbar";

    public static void main(String[] args) throws Throwable {
        String variant = args[0];
        if ("present".equals(variant)) loadingIndicators();
        if ("separated-geometry".equals(variant)) {
            check(FloatingChatHeaderFeature.enabled() && FloatingChatHeaderFeature.separatedStyle(),
                    "chat uses the split header when no preference is saved");
            separatedGeometry(); return;
        }
        // The lifecycle fixtures below exercise an explicitly selected integrated header.
        WexStore.INSTANCE.strings.put("floating_chat_header_layout_style", "INTEGRATED");
        toolSettingsRoundtrip();
        flags(true, true);
        if ("pre-fix-header".equals(variant)) {
            try {
                FloatingChatHeaderFeature.init(ChatHeaderToolbarChecks.class.getClassLoader());
                throw new AssertionError("original missing optional fit must throw");
            } catch (NoSuchMethodException expected) {
                check(XposedBridge.constructors.containsKey(ChattingUILayout.class), "original constructors registered before failure");
                check(XposedBridge.hooks.keySet().stream().noneMatch(m -> "onResume".equals(m.getName())), "original optional failure prevented lifecycle registration");
                System.out.println("RED confirmed: original Header init missing fitSystemWindows aborts after constructors/onLayout, no resume hook");
                return;
            }
        }
        XposedBridge.failGrid = !"present".equals(variant);
        if ("pre-fix-toolbar".equals(variant)) {
            init(); Handler.drain();
            existingTagRecovery(true);
            System.out.println("RED confirmed: original Toolbar existing lifecycle tag returns from real attach callback; late input remains unmounted");
            return;
        }
        if ("pre-fix-entry".equals(variant)) {
            init(); Handler.drain();
            notificationEntry(false);
            System.out.println("RED confirmed: without onNewIntent/onStart hooks a notification-launched chat page stays undecorated");
            return;
        }
        if ("pre-fix-scan".equals(variant)) {
            init(); Handler.drain();
            try {
                toolbarNoisyPanels();
                throw new IllegalStateException("old full-footer scan unexpectedly passed");
            } catch (AssertionError expected) {
                check(expected.getMessage().equals("visible input survives a huge hidden native panel"),
                        "RED replay failed at the intended finder assertion");
                System.out.println("RED confirmed: candidate-009 full-footer scan rejects a valid input beside a hidden native panel");
                return;
            }
        }
        if ("pre-fix-padding".equals(variant)) {
            init(); Handler.drain();
            try {
                pinnedCardGeometry();
                throw new IllegalStateException("old padding ownership unexpectedly passed");
            } catch (AssertionError expected) {
                check(expected.getMessage().equals("native padding overwrite gets our full inset reapplied"),
                        "RED replay failed at the intended native overwrite assertion");
                System.out.println("RED confirmed: candidate-009 blindly subtracts our inset after a native padding overwrite");
                return;
            }
        }

        if ("pre-fix-history".equals(variant)) {
            init(); Handler.drain();
            try {
                historyPreloadAnchor();
                throw new IllegalStateException("uncorrected history anchor unexpectedly passed");
            } catch (AssertionError expected) {
                check(expected.getMessage().equals("history prepend preserves the same row's screen top and gesture delta"),
                        "RED replay failed at the intended history anchor assertion");
                System.out.println("RED confirmed: history prepend counts the floating header inset twice");
                return;
            }
        }

        LauncherUI callActivity = new LauncherUI();
        ViewGroup callFooter = root(callActivity);
        callFooter.attach();
        var calls = new java.util.HashMap<String, Runnable>();
        int[] launches = {0};
        calls.put("视频通话", () -> launches[0]++);
        for (String kind : new String[]{"语音通话", "视频通话"}) {
            ChatToolbarFeature.resolveTool(calls, kind, callFooter).run();
            check(ChatToolbarFeature.claimCall(new LauncherUI()) == null, "ignore unrelated window");
            var choice = ChatToolbarFeature.claimCall(callActivity);
            check(choice != null && kind.equals(choice.label()), "shared panel retains call type");
            check(ChatToolbarFeature.claimCall(callActivity) == null, "call selection consumed once");
        }
        check(launches[0] == 2, "one launch per tap");
        calls.put("语音通话", () -> launches[0] += 10);
        ChatToolbarFeature.resolveTool(calls, "语音通话", callFooter).run();
        check(launches[0] == 12 && ChatToolbarFeature.claimCall(callActivity) == null, "dedicated voice action");
        calls.remove("视频通话");
        check(ChatToolbarFeature.resolveTool(calls, "视频通话", callFooter) == null, "never substitute voice for video");
        Handler.drain();

        // Trees already attached before feature init: neither constructor nor attach
        // callback observed them. Embedded Launcher has a separate home actionbar.
        LauncherUI lateActivity = new LauncherUI();
        Tree late = tree(lateActivity, true, false);
        ActionBarContainer home = new ActionBarContainer(lateActivity); home.setElevation(1f);
        root(lateActivity).addView(home, margin(1,2,3,4)); root(lateActivity).attach();
        init();
        if (!"present".equals(variant)) {
            check(XposedBridge.logs.stream().anyMatch(s -> s.contains("stage=fitSystemWindows unavailable=NoSuchMethodException")), "missing optional fit is isolated");
        }
        int callbacks = callbackCount();
        init();
        check(callbackCount() == callbacks, "repeated init deduplicates inherited hooks");
        check(XposedBridge.constructors.get(ChattingUILayout.class).size() == 1, "header constructor callback once");
        resume(lateActivity);
        check(late.layout.attachListeners.isEmpty() && late.footer.attachListeners.isEmpty(), "resume is after plus queued, no early tree mutation");
        Handler.drain();
        check(late.layout.attachListeners.size() == 1, "late existing layout discovered");
        check(late.footer.attachListeners.size() == 1, "late existing footer discovered");
        check(late.layout.getViewTreeObserver().listeners.size() == 1, "one header pre-draw watcher");
        check(late.footer.getViewTreeObserver().globals.size() == 1, "one footer limited layout watcher");
        check(late.title.getElevation() == 4f && ((ViewGroup.MarginLayoutParams)late.title.getLayoutParams()).leftMargin == 12, "embedded unique sibling title receives real feature margins");
        check(home.getElevation() == 1f && ((ViewGroup.MarginLayoutParams)home.getLayoutParams()).leftMargin == 1, "home actionbar outside chat island untouched");
        check(countToolbar(late.footer) == 1 && late.input.getChildCount() == 2, "real toolbar shell inserted above native input row");
        check(chipCount(late.footer) == 15, "real toolbar builds existing 15 tool chips without redesign");
        toolbarGlassTracksHorizontalScroll(late.footer);
        Rect statusRefit = new Rect();
        statusRefit.left = 11; statusRefit.top = 134; statusRefit.right = 17; statusRefit.bottom = 23;
        if ("present".equals(variant)) {
            for (int i = 0; i < 2; i++) {
                XposedBridge.invoke(late.layout, "fitSystemWindows", new Class<?>[]{Rect.class}, statusRefit);
                check(late.layout.getPaddingTop() == 0,
                        "the late status-bar refit is corrected before the next message-list layout");
                check(late.layout.getPaddingLeft() == 11 && late.layout.getPaddingRight() == 17
                                && late.layout.getPaddingBottom() == 23 && statusRefit.top == 134,
                        "chat top ownership preserves the other native insets and the input rect");
            }
        }
        if (!"present".equals(variant)) {
            check(XposedBridge.logs.stream().anyMatch(s -> s.contains("stage=init-grid unavailable=LinkageError")), "posted optional grid hook Throwable is caught");
            check(countToolbar(late.footer) == 1, "grid hook failure cannot block baseline toolbar");
        }
        for (int i=0;i<5;i++) { resume(lateActivity); FloatingChatHeaderFeature.refresh(); ChatToolbarFeature.refresh(); }
        Handler.drain();
        check(countToolbar(late.footer) == 1 && late.footer.attachListeners.size() == 1 && late.layout.attachListeners.size() == 1, "repeat resume/refresh no duplicate observers or insertion");
        int glassStops = ChatGlassSurface.stops;
        stop(lateActivity);
        if ("present".equals(variant)) {
            XposedBridge.invoke(late.layout, "fitSystemWindows", new Class<?>[]{Rect.class}, statusRefit);
            check(late.layout.getPaddingTop() == 134, "a released chat layout receives the native top inset");
        }
        check(ChatGlassSurface.stops > glassStops, "detaching the toolbar stops its backdrop sampler");
        check(late.title.getElevation() == 0f && ((ViewGroup.MarginLayoutParams)late.title.getLayoutParams()).leftMargin == 2, "disable restores header margins and drawing ownership");
        check(countToolbar(late.footer) == 0 && late.footer.getViewTreeObserver().globals.isEmpty(), "disable removes toolbar and global watcher");

        existingTagRecovery(false);
        lateInputAfterExhaustion();
        delayedTreesAndCancellation();
        preciseHeaderFallback();
        headerReparentAndDetach();
        discoveryBoundaries();
        notificationEntry(true);
        toolbarNoisyPanels();
        pinnedCardGeometry();
        historyPreloadAnchor();
        if ("present".equals(variant)) panelSnapshotEntry();
        check(Handler.pending() == 0, "no leaked discovery/mount/load tasks");
        check(XposedBridge.logs.stream().anyMatch(s -> s.contains("stage=mount-child")),
                "failed input search emits bounded element geometry");
        check(XposedBridge.logs.stream().noneMatch(s -> s.contains("secret-chat-body")), "diagnostics never expose chat body");
        System.out.println("GREEN " + variant + ": " + checks + " assertions (real Header/Toolbar init, inherited lifecycle, bounded discovery, margins, toolbar mount, late input, cleanup)");
    }

    /** Split-header geometry: real FloatingHeaderStyle draws three pills around the
     *  synthetic title text; the title pill must cover the full title view bounds
     *  (long Thai titles are reserved only by *visible* menu actions).
     *  White-bar regression: the host card visuals must stay neutralized on every
     *  re-apply (frame N+1) so no full-width white card paints behind the pills,
     *  and the decoration must reserve outdented shadow padding like WeKit. */
    private static void separatedGeometry() throws Throwable {
        java.lang.reflect.Method apply = FloatingHeaderStyle.class.getDeclaredMethod("applySeparated", View.class, FloatingHeaderStyle.SeparatedState.class, int.class, int.class, int.class);
        apply.setAccessible(true);
        java.lang.reflect.Method restore = FloatingHeaderStyle.class.getDeclaredMethod("restoreSeparated", FloatingHeaderStyle.SeparatedState.class);
        restore.setAccessible(true);
        int corner = 24, gap = 8, elevation = 4;
        int[] cases = {0, 1, 2}; // invisible slot, no actions, visible content-empty native slot
        for (int mode : cases) {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
            // Header (ActionBarContainer) -> Toolbar -> parts-root RelativeLayout, width 600, height 60.
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            island.addView(header, margin(12, 3, 12, 0));
            // Left: back host 100px wide whose icon content is 44px (expressed as paddingRight),
            // matching WeChat where the visible icon center sits left of the host center.
            ViewGroup left = new ViewGroup(activity);
            ImageView back = new ImageView(activity);
            back.setPadding(0, 0, 56, 0); // icon content spans 0..44
            left.addView(back, new ViewGroup.LayoutParams(100, 60));
            // Title: centered synthetic long Thai placeholder (no user chat content).
            TextView title = new TextView(activity); title.setText("ทดสอบเรื่องยาวมาก");
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60); titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
            // Right: menu host [0,200] empty slot + [200,244] visible action — as kept by the
            // host across style switches: the empty slot must not widen the title reserve.
            ViewGroup right = new ViewGroup(activity);
            // Menu host mirrors WeChat's WXActionMenuView (LinearLayout): children laid out in order.
            LinearLayout menuHost = new LinearLayout(activity);
            if (mode != 1) {
                ViewGroup hidden = mode == 2 ? new com.tencent.mm.ui.widget.WXActionMenuView(activity) : new ViewGroup(activity);
                if (mode == 0) hidden.setVisibility(View.INVISIBLE);
                if (mode == 2) {
                    hidden.addView(new ImageView(activity), new ViewGroup.LayoutParams(200, 60));
                    TextView empty = new TextView(activity); empty.setText("");
                    hidden.addView(empty, new ViewGroup.LayoutParams(200, 60));
                }
                menuHost.addView(hidden, new ViewGroup.LayoutParams(200, 60));
                ViewGroup action = new ViewGroup(activity);
                menuHost.addView(action, new ViewGroup.LayoutParams(44, 60));
            }
            right.addView(menuHost, new ViewGroup.LayoutParams(244, 60));
            RelativeLayout.LayoutParams leftRule = new RelativeLayout.LayoutParams(100, 60); leftRule.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            parts.addView(left, 0, leftRule);
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(244, 60); rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);
            // Measure top-down first so the doubles' container onLayout (which re-layouts
            // children from measured sizes) reproduces the intended geometry:
            // left 0..100, title 100..300, right 356..600, action window 556..600.
            header.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
            header.layout(0, 0, 600, 60);
            // Rule-blind double containers misplace anchored children; pin the leaves last.
            right.layout(356, 0, 600, 60);
            title.layout(100, 0, 300, 60);
            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            check(state != null, "separated header state built for mode " + mode);
            int titleWidth=titleRule.width;
            check(titleWidth>200&&title.getMaxWidth()==titleWidth,"native title max width follows available pill width");
            title.measure(View.MeasureSpec.makeMeasureSpec(titleWidth,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(60,View.MeasureSpec.EXACTLY));
            title.layout((600-titleWidth)/2,0,(600+titleWidth)/2,60);
            // SeparatedState fields are package-private in the real style and absent in
            // the compiled double; resolve the decorator reflectively in both builds.
            View decoration = decorationOf(state);
            check(decoration.getLayerType() == View.LAYER_TYPE_NONE, "no extra offscreen layer around filtered pills in mode " + mode);
            // Draw once: shadow pass then fill pass record the round-rect pills.
            ViewGroup layer = (ViewGroup) decoration.getParent();
            ViewGroup.MarginLayoutParams layerParams = (ViewGroup.MarginLayoutParams) layer.getLayoutParams();
            check(layerParams.leftMargin <= -10 && layerParams.leftMargin + layerParams.width >= (mode != 1 ? 618 : 610),
                    "software canvas includes the actual pill union plus shadow, not only root bounds");
            layer.layout(layerParams.leftMargin, layerParams.topMargin,
                    layerParams.leftMargin + layerParams.width, layerParams.topMargin + layerParams.height);
            decoration.layout(0, 0, layerParams.width, layerParams.height);
            android.graphics.Canvas canvas = new android.graphics.Canvas();
            Method draw = decoration.getClass().getDeclaredMethod("onDraw", android.graphics.Canvas.class);
            draw.setAccessible(true);
            draw.invoke(decoration, canvas);
            java.util.List<android.graphics.RectF> pills = new ArrayList<>();
            for (int i = 0; i < canvas.roundRects.size(); i++) {
                if (!canvas.roundPaints.get(i)[0]) {
                    android.graphics.RectF rect = new android.graphics.RectF();
                    rect.set(canvas.roundRects.get(i));
                    int[] origin = new int[2], rootOrigin = new int[2];
                    decoration.getLocationInWindow(origin); parts.getLocationInWindow(rootOrigin);
                    rect.offset(origin[0] - rootOrigin[0], origin[1] - rootOrigin[1]);
                    pills.add(rect);
                }
            }
            int expected = mode != 1 ? 3 : 2;
            check(pills.size() == expected, "expected " + expected + " pills mode " + mode + " got " + pills.size());
            android.graphics.RectF leftPill = pills.get(0), titlePill = pills.get(1);
            android.graphics.RectF rightPill = pills.size() > 2 ? pills.get(2) : new android.graphics.RectF();
            check(Math.abs(leftPill.left) < 0.6f && Math.abs(leftPill.right - 60f) < 0.6f
                    && left.getTranslationX() == 8f, "left pill aligns with the card margin and its native hit host moves with it");
            check(leftPill.height() == 60f, "left pill spans full header height mode " + mode);
            // Title pill spans between the reserves; hidden empty slot must not shrink it.
            check(titlePill.left <= (600-titleWidth)/2f && titlePill.right >= (600+titleWidth)/2f,
                    "title pill covers the actual centered long title bounds mode " + mode);
            check(titlePill.height() == 60f, "title pill spans full header height mode " + mode);
            check(titlePill.top == 0f && titlePill.bottom == 60f, "outdented drawing aligns with actual title window bounds");
            check(!parts.getClipChildren() && !parts.getClipToPadding()
                    && !toolbar.getClipChildren() && !header.getClipChildren(), "shadow escapes the header ancestor clips");
            check(Math.abs(titlePill.left + titlePill.right - 600f) < 0.6f, "title pill symmetric about screen center mode " + mode + " got " + titlePill.left + ".." + titlePill.right);
            check(Math.abs((titlePill.left - leftPill.right) - gap) < 0.6f, "left side gap honors component gap mode " + mode + " got " + (titlePill.left - leftPill.right));
            if (mode != 1) {
                check(Math.abs(rightPill.left - 540f) < 0.6f && Math.abs(rightPill.right - 600f) < 0.6f,
                        "right pill aligns with the opposite card margin mode " + mode);
                check(right.getTranslationX() == -8f, "menu icon and hit host follow the aligned right pill");
                check(Math.abs(rightPill.left - titlePill.right - gap) < 0.6f, "both title gaps equal the component setting");
            } else {
                check(rightPill.isEmpty(), "no right circle without visible actions mode " + mode + " got " + rightPill.left + ".." + rightPill.right);
                check(titlePill.right >= 512f, "empty menu host reserves no right space (title pill expands) mode " + mode + " got right=" + titlePill.right);
            }
            restore.invoke(null, state);
            check(left.getTranslationX() == 0f, "disable restores native return-button position");
            check(right.getTranslationX() == 0f, "disable restores native menu position");
            check(titleRule.width==-2&&title.getMaxWidth()==Integer.MAX_VALUE,"split restore returns native title width constraints");
            check(parts.getClipChildren() && parts.getClipToPadding()
                    && toolbar.getClipChildren() && header.getClipChildren(), "split disable restores ancestor clips");
            check(header.getBackground() == null && header.getElevation() == 0f, "restore returns original header background and clears decoration elevation mode " + mode + " got bg=" + header.getBackground() + " elev=" + header.getElevation());
            decor.removeView(island); decor.detach();
        }

        // Two menu actions reserve more room on the right. A long title uses the space
        // between the aligned edge cards; a short title stays centred on the page.
        {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            island.addView(header, margin(12, 3, 12, 0));
            ViewGroup left = new ViewGroup(activity);
            ImageView back = new ImageView(activity);
            back.setPadding(0, 0, 56, 0);
            left.addView(back, new ViewGroup.LayoutParams(100, 60));
            TextView title = new TextView(activity);
            title.setText("12345678901234567890123456789012345678901234567890"); // 50 chars = 500px
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60); titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
            ViewGroup right = new ViewGroup(activity);
            LinearLayout menuHost = new LinearLayout(activity);
            ViewGroup action = new ViewGroup(activity);
            menuHost.addView(action, new ViewGroup.LayoutParams(44, 60));
            ViewGroup secondAction = new ViewGroup(activity);
            menuHost.addView(secondAction, new ViewGroup.LayoutParams(44, 60));
            right.addView(menuHost, new ViewGroup.LayoutParams(88, 60));
            RelativeLayout.LayoutParams leftRule = new RelativeLayout.LayoutParams(100, 60); leftRule.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            parts.addView(left, 0, leftRule);
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(88, 60); rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);
            header.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
            header.layout(0, 0, 600, 60);
            right.layout(512, 0, 600, 60); menuHost.layout(0, 0, 88, 60);
            action.layout(0, 0, 44, 60); secondAction.layout(44, 0, 88, 60);
            title.layout(100, 0, 500, 60);
            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            check(state != null, "long-title separated state built");
            // Frame N+1 with the title laid out at the width just applied: the decision must hold.
            title.layout(300 - titleRule.width / 2, 0, 300 + titleRule.width / 2, 60);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            View decoration = decorationOf(state);
            java.lang.reflect.Field pillField = decoration.getClass().getDeclaredField("title");
            pillField.setAccessible(true);
            android.graphics.RectF pill = (android.graphics.RectF) pillField.get(decoration);
            check(Math.abs(pill.left - 68f) < 0.6f && Math.abs(pill.right - 508f) < 0.6f,
                    "long title pill spans from the left circle to the right one, got " + pill.left + ".." + pill.right);
            check(titleRule.width == 424 && title.getMaxWidth() == 424, "long title host gets the whole pill minus the inner gaps, got " + titleRule.width);
            check(Math.abs(title.getTranslationX() + 12f) < 0.6f, "long title host is centred in the wider pill, got dx=" + title.getTranslationX());
            java.lang.reflect.Field buttonsField = decoration.getClass().getDeclaredField("rightButtons");
            buttonsField.setAccessible(true);
            @SuppressWarnings("unchecked") List<android.graphics.RectF> buttons =
                    (List<android.graphics.RectF>) buttonsField.get(decoration);
            check(buttons.size() == 2 && buttons.get(0).right < buttons.get(1).left
                    && buttons.get(0).width() == buttons.get(0).height()
                    && buttons.get(1).width() == buttons.get(1).height(),
                    "adjacent right-side actions get separate circular surfaces");
            // A short title goes back to the symmetric pill and the native position.
            title.setText("1234567890");
            title.layout(300 - titleRule.width / 2, 0, 300 + titleRule.width / 2, 60);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            pill = (android.graphics.RectF) pillField.get(decorationOf(state));
            check(Math.abs(pill.left - 92f) < 0.6f && Math.abs(pill.right - 508f) < 0.6f,
                    "short title keeps the centred pill, got " + pill.left + ".." + pill.right);
            check(titleRule.width == 400 && title.getTranslationX() == 0f, "short title host is centred again, got w=" + titleRule.width + " dx=" + title.getTranslationX());
            restore.invoke(null, state);
            check(titleRule.width == -2 && title.getTranslationX() == 0f && title.getMaxWidth() == Integer.MAX_VALUE,
                    "restore returns native title width, position and limit");
            decor.removeView(island); decor.detach();
        }

        // Multi-button chat header with asymmetric icon padding inside action slots:
        // icons shift cleanly to their circular pill centers, skip tiny red-dot badges,
        // keep uniform button diameter across 2+ actions, stay stable across frames, and restore cleanly.
        {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            island.addView(header, margin(12, 3, 12, 0));

            ViewGroup left = new ViewGroup(activity);
            ImageView back = new ImageView(activity);
            back.setPadding(0, 0, 56, 0);
            left.addView(back, new ViewGroup.LayoutParams(60, 60));

            TextView title = new TextView(activity); title.setText("Chat");
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60);
            titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);

            ViewGroup right = new ViewGroup(activity);
            LinearLayout menuHost = new LinearLayout(activity);
            RelativeLayout slot0 = new RelativeLayout(activity);
            ImageView icon0 = new ImageView(activity);
            icon0.setImageDrawable(new ColorDrawable(-1));
            icon0.setPadding(16, 8, 4, 8);
            ImageView dot0 = new ImageView(activity);
            dot0.setImageDrawable(new ColorDrawable(-1));
            slot0.addView(icon0, new ViewGroup.LayoutParams(50, 60));
            slot0.addView(dot0, new ViewGroup.LayoutParams(8, 8));
            menuHost.addView(slot0, new ViewGroup.LayoutParams(50, 60));

            RelativeLayout slot1 = new RelativeLayout(activity);
            ImageView icon1 = new ImageView(activity);
            icon1.setImageDrawable(new ColorDrawable(-1));
            icon1.setPadding(4, 8, 16, 8);
            slot1.addView(icon1, new ViewGroup.LayoutParams(50, 60));
            menuHost.addView(slot1, new ViewGroup.LayoutParams(50, 60));
            right.addView(menuHost, new ViewGroup.LayoutParams(100, 60));

            RelativeLayout.LayoutParams leftRule = new RelativeLayout.LayoutParams(60, 60);
            leftRule.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            parts.addView(left, 0, leftRule);
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(100, 60);
            rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);

            header.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
            header.layout(0, 0, 600, 60);
            right.layout(500, 0, 600, 60); menuHost.layout(0, 0, 100, 60);
            slot0.layout(0, 0, 50, 60); icon0.layout(0, 0, 50, 60); dot0.layout(40, 6, 48, 14);
            slot1.layout(50, 0, 100, 60); icon1.layout(0, 0, 50, 60);
            title.layout(260, 0, 340, 60);

            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            check(state != null, "multi-button asymmetric padding separated state built");
            state = apply.invoke(null, header, state, corner, gap, elevation);
            View decoration = decorationOf(state);
            java.lang.reflect.Field buttonsField = decoration.getClass().getDeclaredField("rightButtons");
            buttonsField.setAccessible(true);
            @SuppressWarnings("unchecked") List<android.graphics.RectF> buttons =
                    (List<android.graphics.RectF>) buttonsField.get(decoration);
            check(buttons.size() == 2 && Math.abs(buttons.get(0).width() - buttons.get(1).width()) < 0.1f,
                    "multi-button circular cards share uniform diameter");

            int[] rootAt = new int[2], icon0At = new int[2], icon1At = new int[2];
            parts.getLocationInWindow(rootAt);
            icon0.getLocationInWindow(icon0At);
            icon1.getLocationInWindow(icon1At);
            float vis0 = icon0At[0] - rootAt[0] + icon0.getPaddingLeft()
                    + (icon0.getWidth() - icon0.getPaddingLeft() - icon0.getPaddingRight()) / 2f;
            float vis1 = icon1At[0] - rootAt[0] + icon1.getPaddingLeft()
                    + (icon1.getWidth() - icon1.getPaddingLeft() - icon1.getPaddingRight()) / 2f;
            check(Math.abs(vis0 - buttons.get(0).centerX()) < 0.6f,
                    "button 0 asymmetric icon aligns with card 0 center: vis=" + vis0 + " card=" + buttons.get(0).centerX());
            check(Math.abs(vis1 - buttons.get(1).centerX()) < 0.6f,
                    "button 1 asymmetric icon aligns with card 1 center: vis=" + vis1 + " card=" + buttons.get(1).centerX());
            check(dot0.getTranslationX() == 0f, "tiny red-dot badge is not shifted as primary action icon");
            check(!slot0.getClipChildren() && !menuHost.getClipChildren(),
                    "action slot ancestor clipping released while icon shift is active");
            slot0.setVisibility(View.GONE);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            check(slot0.getClipChildren() && !slot1.getClipChildren() && !menuHost.getClipChildren(),
                    "hiding one action only restores its private clip");

            restore.invoke(null, state);
            check(icon0.getTranslationX() == 0f && icon1.getTranslationX() == 0f,
                    "restore resets shifted multi-button icon translations");
            check(slot0.getClipChildren() && slot1.getClipChildren() && menuHost.getClipChildren(),
                    "restore returns action slot ancestor clips");
            decor.removeView(island); decor.detach();
        }

        // Back button with unread count badge: expands left card into a smooth capsule
        // enclosing icon + badge without colliding with title pill, refines badge pill/color/position,
        // supports multi-digit badges, handles GONE transition back to circle, skips pill bg for
        // non-numeric text, and restores cleanly.
        {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            island.addView(header, margin(12, 3, 12, 0));

            LinearLayout left = new LinearLayout(activity);
            left.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout upWrap = new LinearLayout(activity);
            upWrap.setOrientation(LinearLayout.HORIZONTAL);
            ImageView backIcon = new ImageView(activity);
            backIcon.setImageDrawable(new ColorDrawable(-1));
            TextView badge = new TextView(activity);
            badge.setText("2");
            ColorDrawable badgeOrigBg = new ColorDrawable(0xFFCCCCCC);
            badge.setBackground(badgeOrigBg);
            badge.setTextColor(0xFF333333);
            upWrap.addView(backIcon, new ViewGroup.LayoutParams(40, 60));
            upWrap.addView(badge, new ViewGroup.LayoutParams(24, 24));
            left.addView(upWrap, new ViewGroup.LayoutParams(90, 60));

            TextView title = new TextView(activity);
            title.setText("Chat");
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60);
            titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);

            ViewGroup right = new ViewGroup(activity);
            LinearLayout menuHost = new LinearLayout(activity);
            ViewGroup action = new ViewGroup(activity);
            menuHost.addView(action, new ViewGroup.LayoutParams(44, 60));
            right.addView(menuHost, new ViewGroup.LayoutParams(44, 60));

            RelativeLayout.LayoutParams leftRule = new RelativeLayout.LayoutParams(90, 60);
            leftRule.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            parts.addView(left, 0, leftRule);
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(44, 60);
            rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);

            header.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
            header.layout(0, 0, 600, 60);
            left.layout(0, 0, 90, 60); upWrap.layout(0, 0, 90, 60);
            backIcon.layout(0, 0, 40, 60); badge.layout(50, 12, 74, 36);
            right.layout(556, 0, 600, 60); menuHost.layout(0, 0, 44, 60); action.layout(0, 0, 44, 60);
            title.layout(260, 0, 340, 60);

            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            View decoration = decorationOf(state);
            java.lang.reflect.Field leftField = decoration.getClass().getDeclaredField("left");
            java.lang.reflect.Field titleField = decoration.getClass().getDeclaredField("title");
            leftField.setAccessible(true); titleField.setAccessible(true);
            android.graphics.RectF leftPill = (android.graphics.RectF) leftField.get(decoration);
            android.graphics.RectF titlePill = (android.graphics.RectF) titleField.get(decoration);

            int[] rootAt = new int[2], badgeAt = new int[2];
            parts.getLocationInWindow(rootAt);
            badge.getLocationInWindow(badgeAt);
            float badgeRight = badgeAt[0] - rootAt[0] + badge.getWidth();
            float badgeCy = badgeAt[1] - rootAt[1] + badge.getHeight() / 2f;
            check(leftPill.left == 0f && leftPill.height() == 60f && leftPill.right > 60f
                            && badgeRight + 8f <= leftPill.right,
                    "left pill expands into capsule enclosing back icon + badge '2': "
                            + leftPill.left + ".." + leftPill.right + " badgeRight=" + badgeRight);
            check(Math.abs((titlePill.left - leftPill.right) - gap) < 0.6f,
                    "title pill respects capsule right reserve without overlap");
            check(badge.getBackground() instanceof android.graphics.drawable.GradientDrawable,
                    "unread badge receives refined GradientDrawable pill background");
            check(badge.getCurrentTextColor() == 0xE6000000,
                    "unread badge receives high-contrast text color");
            check(Math.abs(badgeCy - 30f) < 0.6f,
                    "unread badge centers vertically inside header capsule: cy=" + badgeCy);
            float txAfterOne = badge.getTranslationX();
            float tyAfterOne = badge.getTranslationY();
            state = apply.invoke(null, header, state, corner, gap, elevation);
            check(Math.abs(badge.getTranslationX() - txAfterOne) < 0.1f
                            && Math.abs(badge.getTranslationY() - tyAfterOne) < 0.1f,
                    "badge alignment holds steady across repeated frames without drift");

            float anchored = left.getTranslationX();
            float countWidth = leftPill.width();
            for (String count : new String[]{"", "3", "", "8", "9"}) {
                badge.setText(count);
                state = apply.invoke(null, header, state, corner, gap, elevation);
                check(left.getTranslationX() == anchored && decorationOf(state) == decoration && leftPill.width() == countWidth,
                        "unread rebind keeps the back arrow and decoration stable");
            }
            // Multi-digit badge ("99+") widens the capsule further.
            float narrowRight = leftPill.right;
            badge.setText("99+");
            badge.layout(50, 12, 92, 36);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            android.graphics.RectF wideLeft = (android.graphics.RectF) leftField.get(decoration);
            check(wideLeft.right > narrowRight && wideLeft.left == 0f,
                    "multi-digit unread badge '99+' widens left capsule smoothly");

            // Non-numeric label inside backHost gets capsule containment without pill override.
            badge.setText("返回");
            badge.layout(50, 12, 86, 36);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            check(badge.getBackground() == badgeOrigBg && badge.getCurrentTextColor() == 0xFF333333,
                    "non-numeric text keeps native background and color while enclosed in capsule");

            // Re-enable unread badge, then hide it -> returns cleanly to 60x60 circle and restores badge.
            badge.setText("2");
            badge.layout(50, 12, 74, 36);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            badge.setVisibility(View.GONE);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            android.graphics.RectF circleLeft = (android.graphics.RectF) leftField.get(decoration);
            check(Math.abs(circleLeft.width() - 60f) < 0.6f && Math.abs(circleLeft.height() - 60f) < 0.6f,
                    "hiding unread badge returns left card to 60x60 circle");
            check(badge.getBackground() == badgeOrigBg && badge.getCurrentTextColor() == 0xFF333333
                            && badge.getTranslationX() == 0f && badge.getTranslationY() == 0f,
                    "hiding unread badge restores its native background, text color, and translations");

            // Show badge again, then full restoreSeparated().
            badge.setVisibility(View.VISIBLE);
            badge.layout(50, 12, 74, 36);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            // Verify FloatingButtonPress binds unified HeaderButtonRipple, suppresses RippleDrawable,
            // scales on press without coordinate drift via unscale(), and restores cleanly.
            FloatingButtonPress.Group headerPress = new FloatingButtonPress.Group();
            android.graphics.drawable.RippleDrawable nativeBackRipple =
                    new android.graphics.drawable.RippleDrawable();
            upWrap.setBackground(nativeBackRipple);
            View boundLeft = headerPress.bind(parts, upWrap, leftPill, leftPill.height() / 2f, false,
                    () -> FloatingHeaderStyle.invalidateSeparated(parts));
            check(boundLeft == upWrap && upWrap.getForeground() instanceof HeaderButtonRipple
                            && upWrap.getBackground() == null,
                    "chat header left capsule binds unified HeaderButtonRipple and suppresses native RippleDrawable");
            upWrap.getForeground().setState(new int[]{android.R.attr.state_pressed});
            check(Math.abs(upWrap.getScaleX() - HeaderButtonRipple.PRESSED_SCALE) < 0.005f
                            && Math.abs(FloatingButtonPress.scaleOf(left) - HeaderButtonRipple.PRESSED_SCALE) < 0.005f,
                    "pressing chat header capsule scales view and scaleOf lookup to " + HeaderButtonRipple.PRESSED_SCALE);
            int[] unscaledAt = new int[]{Math.round(upWrap.getPivotX() * (1f - HeaderButtonRipple.PRESSED_SCALE)), 0};
            FloatingButtonPress.unscale(parts, upWrap, unscaledAt);
            check(Math.abs(unscaledAt[0]) <= 1, "FloatingButtonPress.unscale compensates active press scale");
            upWrap.getForeground().setState(new int[0]);
            check(Math.abs(upWrap.getScaleX() - 1f) < 0.005f, "releasing chat header capsule restores 1f");
            headerPress.clear();
            check(upWrap.getForeground() == null && upWrap.getBackground() == nativeBackRipple,
                    "headerPress.clear restores original foreground and suppressed RippleDrawable");
            restore.invoke(null, state);
            check(badge.getBackground() == badgeOrigBg && badge.getCurrentTextColor() == 0xFF333333
                            && badge.getTranslationX() == 0f && badge.getTranslationY() == 0f
                            && left.getTranslationX() == 0f && upWrap.getClipChildren(),
                    "restoreSeparated restores badge styling, translations, backHost position, and clips");
            decor.removeView(island); decor.detach();
        }

        // A fixed width WeChat gave a view inside the title host (computed for the native
        // header) must not cap the name below the pill: it wraps its content while split.
        {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            island.addView(header, margin(12, 3, 12, 0));
            ViewGroup left = new ViewGroup(activity); left.addView(new ImageView(activity), new ViewGroup.LayoutParams(44, 60));
            LinearLayout titleHost = new LinearLayout(activity);
            // WeChat pads the title host by the native side-button width on both sides.
            titleHost.setPadding(84, 0, 84, 0);
            TextView name = new TextView(activity); name.setText("12345678901234567890");
            ViewGroup.LayoutParams nameParams = new ViewGroup.LayoutParams(150, 60);
            titleHost.addView(name, nameParams);
            ImageView mute = new ImageView(activity);
            ViewGroup.LayoutParams muteParams = new ViewGroup.LayoutParams(20, 20);
            titleHost.addView(mute, muteParams);
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60); titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
            ViewGroup right = new ViewGroup(activity);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(44, 60); rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(left, 0, new RelativeLayout.LayoutParams(44, 60));
            parts.addView(titleHost, 1, titleRule);
            parts.addView(right, 2, rightRule);
            header.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
            header.layout(0, 0, 600, 60);
            titleHost.layout(150, 0, 450, 60); name.layout(0, 0, 150, 60);
            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            check(state != null, "fixed-width title state built");
            check(nameParams.width == ViewGroup.LayoutParams.WRAP_CONTENT, "fixed native name width no longer caps the title, got " + nameParams.width);
            check(muteParams.width == 20, "icons keep their own fixed size");
            // The host keeps its own side padding (WeChat re-applies it on layout); the host grows
            // by it, so the content area between the paddings is the whole pill.
            java.lang.reflect.Field pillOf = decorationOf(state).getClass().getDeclaredField("title");
            pillOf.setAccessible(true);
            int pillInner = Math.round(((android.graphics.RectF) pillOf.get(decorationOf(state))).width() - 2 * gap);
            check(titleHost.getPaddingLeft() == 84 && titleHost.getPaddingRight() == 84, "native side padding is left to the host");
            check(titleRule.width == pillInner + 168, "host widened by its padding so content spans the pill, got " + titleRule.width + " pill " + pillInner);
            restore.invoke(null, state);
            check(nameParams.width == 150, "restore returns the native fixed name width, got " + nameParams.width);
            check(titleRule.width == -2 && titleHost.getPaddingLeft() == 84, "restore returns the native width and keeps the native padding");
            decor.removeView(island); decor.detach();
        }

        // A tall ancestor can still clip an outdented shadow near its top edge.
        // Restore separated visuals before releasing the integrated owner snapshot.
        {
            LauncherUI activity=new LauncherUI();
            ViewGroup decor=root(activity);decor.attach();
            decor.setClipToOutline(true);
            ActionBarContainer header=new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar=new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts=new RelativeLayout(activity);
            toolbar.addView(parts,new ViewGroup.LayoutParams(600,60));header.addView(toolbar,new ViewGroup.LayoutParams(600,60));
            ViewGroup pane = new com.tencent.mm.ui.tools.TestTimeForChatting(activity);
            decor.addView(pane, new ViewGroup.LayoutParams(600, 1200));
            pane.layout(0, 0, 600, 1200);
            pane.setClipToOutline(true);
            ViewGroup tall=new ViewGroup(activity);tall.setClipToOutline(true);pane.addView(tall,new ViewGroup.LayoutParams(600,121));tall.addView(header,new ViewGroup.LayoutParams(600,60));
            View left=new View(activity),right=new View(activity);TextView title=new TextView(activity);
            RelativeLayout.LayoutParams titleParams=new RelativeLayout.LayoutParams(-2,60);titleParams.addRule(RelativeLayout.CENTER_IN_PARENT);
            RelativeLayout.LayoutParams rightParams=new RelativeLayout.LayoutParams(44,60);rightParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(left,new RelativeLayout.LayoutParams(44,60));parts.addView(title,titleParams);parts.addView(right,rightParams);
            tall.layout(0,0,600,121);header.layout(0,3,600,63);toolbar.layout(0,0,600,60);parts.layout(0,0,600,60);
            left.layout(0,0,44,60);right.layout(556,0,600,60);title.layout(50,0,550,60);
            FloatingHeaderStyle.CardState integrated=FloatingHeaderStyle.applyCard(header,null,24,4);
            FloatingHeaderStyle.SeparatedState state=FloatingHeaderStyle.applySeparated(header,null,24,8,4,null);
            check(state!=null&&!tall.getClipChildren()&&!tall.getClipToOutline(),"height121 ancestor does not clip shadow at top3 or to outline");
            check(pane.getClipToOutline() && pane.getClipChildren(),
                    "separated header preserves the conversation transition mask");
            check(decor.getClipToOutline() && decor.getClipChildren() && decor.getClipToPadding(),
                    "separated header preserves the window's rounded clipping");
            decor.setClipToOutline(false);
            pane.setClipToOutline(false);
            FloatingHeaderStyle.restoreSeparated(state);FloatingHeaderStyle.restore(integrated);
            check(!pane.getClipToOutline(), "header release leaves the finished transition mask alone");
            check(!decor.getClipToOutline(), "release preserves a later system window clipping change");
            check(header.getBackground()==null&&header.getOutlineProvider()==null&&tall.getClipChildren()&&tall.getClipToOutline(),
                    "integrated to separated to disable restores original visuals and tall-ancestor clip");
            decor.removeView(pane);decor.detach();
        }

        // ── Home-bar material: the integrated card swaps only its fill; the elevation
        // shadow, the outline clip and the host background ownership stay untouched.
        {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            ActionBarContainer header = new ActionBarContainer(activity);
            android.graphics.drawable.Drawable nativeBackground = new android.graphics.drawable.ColorDrawable(0xFF101010);
            header.setBackground(nativeBackground);
            decor.addView(header, new ViewGroup.LayoutParams(600, 60));
            header.layout(0, 0, 600, 60);
            ChatGlassSurface.forced = ChatGlassSurface.LIQUID;
            FloatingHeaderStyle.CardState card = FloatingHeaderStyle.applyCard(header, null, 24, 4,
                    ChatGlassSurface.LIQUID, 8);
            check(header.getBackground() instanceof ChatGlassSurface,
                    "glass header installs the home-bar material instead of a solid fill");
            ChatGlassSurface glass = (ChatGlassSurface) header.getBackground();
            check(glass.mode == ChatGlassSurface.LIQUID && glass.glassBlur == 8 && glass.radius == 24f && !glass.dark,
                    "header glass uses the shared mode/blur and the card corner");
            int constructions = ChatGlassSurface.constructions;
            for (int i = 0; i < 8; i++) FloatingHeaderStyle.applyCard(header, card, 24, 4, ChatGlassSurface.LIQUID, 8);
            check(header.getBackground() == glass && ChatGlassSurface.constructions == constructions,
                    "per-frame header card reuses one glass surface");
            check(header.getClipToOutline() && header.getElevation() == 4f,
                    "header outline clip and elevation survive the material swap");
            int stops = ChatGlassSurface.stops;
            FloatingHeaderStyle.applyCard(header, card, 24, 4, ChatGlassSurface.PLAIN, 0);
            check(header.getBackground() instanceof android.graphics.drawable.GradientDrawable
                            && ChatGlassSurface.stops == stops + 1,
                    "plain applyCard drops back to a solid fill and releases the sampler");
            FloatingHeaderStyle.restore(card);
            check(header.getBackground() == nativeBackground,
                    "restore returns the host background, never a glass surface");
            ChatGlassSurface.forced = ChatGlassSurface.PLAIN;
            decor.removeView(header); decor.detach();
        }

        // ── White-bar regression: re-applying a cached separated state must keep the
        // host card visuals neutralized (WeKit neutralizeSeparatedHeader runs per frame).
        // The old code only neutralized on first creation, so a later applyCard() re-fit
        // a full-width white GradientDrawable + elevation onto the ActionBarContainer and
        // re-apply never cleared it — that is the screenshot white bar.
        {
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            island.addView(header, margin(12, 3, 12, 0));
            ViewGroup left = new ViewGroup(activity);
            left.addView(new ImageView(activity), new ViewGroup.LayoutParams(100, 60));
            TextView title = new TextView(activity); title.setText("标题");
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60); titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
            ViewGroup right = new ViewGroup(activity);
            LinearLayout menuHost = new LinearLayout(activity);
            ViewGroup action = new ViewGroup(activity);
            menuHost.addView(action, new ViewGroup.LayoutParams(44, 60));
            right.addView(menuHost, new ViewGroup.LayoutParams(44, 60));
            parts.addView(left, 0, new RelativeLayout.LayoutParams(100, 60));
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(44, 60); rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);
            header.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
            header.layout(0, 0, 600, 60);
            // Rule-blind double containers misplace anchored children; pin the leaves.
            left.layout(0, 0, 100, 60);
            title.layout(100, 0, 300, 60);
            right.layout(556, 0, 600, 60);
            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            check(state != null, "white-bar: separated state built");
            check(header.getBackground() instanceof android.graphics.drawable.ColorDrawable
                    && ((android.graphics.drawable.ColorDrawable) header.getBackground()).getColor() == android.graphics.Color.TRANSPARENT,
                "white-bar: creation neutralizes header background");
            check(header.getStateListAnimator() == null, "white-bar: creation clears state list animator");
            // Frame 2: a late applyCard() re-fits the integrated card visuals; the next
            // cached re-apply must re-neutralize instead of leaving the white bar.
            header.setBackground(new android.graphics.drawable.GradientDrawable());
            header.setElevation(16f);
            header.setStateListAnimator(new android.animation.StateListAnimator());
            toolbar.setElevation(8f);
            state = apply.invoke(null, header, state, corner, gap, elevation);
            check(state != null && state == apply.invoke(null, header, state, corner, gap, elevation),
                "white-bar: cached re-apply reuses state");
            check(header.getBackground() instanceof android.graphics.drawable.ColorDrawable
                    && ((android.graphics.drawable.ColorDrawable) header.getBackground()).getColor() == android.graphics.Color.TRANSPARENT,
                "white-bar: re-apply re-neutralizes header background (no full-width white card) got " + header.getBackground());
            check(header.getElevation() == 0f && toolbar.getElevation() == 0f,
                "white-bar: re-apply re-clears host elevation got header=" + header.getElevation() + " toolbar=" + toolbar.getElevation());
            check(header.getStateListAnimator() == null, "white-bar: re-apply re-clears state list animator");

            // Shadow outdent: the decoration LAYER (parent of the drawing view) must be
            // larger than the whole blur footprint, otherwise the software bitmap cuts
            // the shadow into a rectangle at its own edge.
            View decoration = decorationOf(state);
            ViewGroup layer = (ViewGroup) decoration.getParent();
            ViewGroup.MarginLayoutParams decorationParams = (ViewGroup.MarginLayoutParams) layer.getLayoutParams();
            int expectedPadding = Math.max(2, Math.round(30f));
            check(decorationParams.leftMargin == -expectedPadding && decorationParams.topMargin == -expectedPadding,
                "white-bar: decoration outdented by negative shadow margins got " + decorationParams.leftMargin + "/" + decorationParams.topMargin + " expected -" + expectedPadding);
            int bandHeight = Math.round(60 * ProgressiveTopBlur.HEIGHT_FACTOR);
            check(layer.getLayoutParams().width == 600 + expectedPadding * 2
                    && layer.getLayoutParams().height == bandHeight + expectedPadding * 2,
                "white-bar: decoration contains the gradient band and shadow padding got "
                        + layer.getLayoutParams().width + "x" + layer.getLayoutParams().height);

            // Dark-mode stroke: WeKit strokes each pill 1dp 0x24FFFFFF in dark mode. The
            // stroke width is latched by refresh() under dark theme; a re-apply in dark
            // mode yields a stroke pass after the fill pass (2× non-shadow records).
            dev.weliquid.feature.SettingsTheme.dark = true;
            try {
                apply.invoke(null, header, state, corner, gap, elevation);
                android.graphics.Canvas strokeCanvas = new android.graphics.Canvas();
                Method strokeDraw = decoration.getClass().getDeclaredMethod("onDraw", android.graphics.Canvas.class);
                strokeDraw.setAccessible(true);
                strokeDraw.invoke(decoration, strokeCanvas);
                int fillRecords = 0;
                for (int i = 0; i < strokeCanvas.roundPaints.size(); i++) {
                    if (!strokeCanvas.roundPaints.get(i)[0]) fillRecords++; // non-shadow draws: fill + stroke passes
                }
                check(fillRecords == 6, // white-bar tree: 3 pills (left/title/right) × (fill + stroke)
                    "white-bar: dark mode strokes every pill (fill+stroke passes) got " + fillRecords + " expected 6");
            } finally {
                dev.weliquid.feature.SettingsTheme.dark = false;
            }
            restore.invoke(null, state);
            decor.removeView(island); decor.detach();
        }
        notificationHeaderGeometry();
        progressiveBlurFullWidthGeometry();
        halfScreenSheetHeaderGeometry();
        topEdgeAncestorPaddingAndMarginGeometry();
        LauncherUI linAct = new LauncherUI();
        android.widget.LinearLayout linParent = new android.widget.LinearLayout(linAct);
        ActionBarContainer linHeader = new ActionBarContainer(linAct);
        linParent.addView(linHeader, new ViewGroup.LayoutParams(-1, 132));
        check(apply.invoke(null, linHeader, null, 24, 8, 4) == null && linParent.getChildCount() == 1,
                "applySeparated refuses to insert FrameLayout layer into non-RelativeLayout/FrameLayout parent");
        System.out.println("GREEN separated-geometry: " + checks + " assertions (real FloatingHeaderStyle pill geometry: icon-centered circles, visible-action reserves, no title clipping, per-frame host neutralization, shadow outdent, notification parent measurement)");
    }

    private static void progressiveBlurFullWidthGeometry() throws Throwable {
        Method apply = FloatingHeaderStyle.class.getDeclaredMethod("applySeparated", View.class, FloatingHeaderStyle.SeparatedState.class, int.class, int.class, int.class);
        apply.setAccessible(true);
        Method restore = FloatingHeaderStyle.class.getDeclaredMethod("restoreSeparated", FloatingHeaderStyle.SeparatedState.class);
        restore.setAccessible(true);
        int corner = 24, gap = 8, elevation = 4;
        // 1) Standard side-margined chat header (36..1164 in 1200px host)
        // 2) Large side-margin exceeding shadowPadding (96..1104 in 1200px host)
        // 3) Swipe-back translated host container (300..1500 host, 336..1464 header)
        int[][] cases = {
                {0, 1200, 36},
                {0, 1200, 96},
                {300, 1200, 36},
        };
        for (int[] c : cases) {
            int hostX = c[0], hostW = c[1], sideMargin = c[2];
            int headerW = hostW - sideMargin * 2;
            LauncherUI activity = new LauncherUI();
            ViewGroup decor = root(activity); decor.attach();
            decor.layout(0, 0, Math.max(hostW, hostX + hostW), 2600);
            RelativeLayout island = new RelativeLayout(activity);
            decor.addView(island, new ViewGroup.LayoutParams(hostW, 2600));
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 132));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 132));
            island.addView(header, margin(sideMargin, 108, sideMargin, 0));
            ViewGroup left = new ViewGroup(activity);
            ImageView back = new ImageView(activity); back.setPadding(0, 0, 56, 0);
            left.addView(back, new ViewGroup.LayoutParams(100, 132));
            TextView title = new TextView(activity); title.setText("标题");
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 132);
            titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
            ViewGroup right = new ViewGroup(activity);
            LinearLayout menuHost = new LinearLayout(activity);
            menuHost.addView(new ViewGroup(activity), new ViewGroup.LayoutParams(44, 132));
            right.addView(menuHost, new ViewGroup.LayoutParams(44, 132));
            parts.addView(left, 0, new RelativeLayout.LayoutParams(100, 132));
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(44, 132);
            rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);
            island.layout(hostX, 0, hostX + hostW, 2600);
            header.layout(sideMargin, 108, sideMargin + headerW, 240);
            toolbar.layout(0, 0, headerW, 132);
            parts.layout(0, 0, headerW, 132);
            left.layout(0, 0, 100, 132);
            title.layout(100, 0, 300, 132);
            right.layout(headerW - 44, 0, headerW, 132);

            Object state = apply.invoke(null, header, null, corner, gap, elevation);
            check(state != null, "full-width band: separated state built sideMargin=" + sideMargin);
            View decoration = decorationOf(state);
            ViewGroup layer = (ViewGroup) decoration.getParent();
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) layer.getLayoutParams();
            layer.layout(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
            decoration.layout(0, 0, lp.width, lp.height);

            ProgressiveTopBlur.reset();
            android.graphics.Canvas canvas = new android.graphics.Canvas();
            Method draw = decoration.getClass().getDeclaredMethod("onDraw", android.graphics.Canvas.class);
            draw.setAccessible(true);
            draw.invoke(decoration, canvas);
            int[] decAt = new int[2]; decoration.getLocationInWindow(decAt);
            check(ProgressiveTopBlur.draws == 1,
                    "full-width band: ProgressiveTopBlur drawn once hostX=" + hostX + " side=" + sideMargin);
            check(decAt[0] + ProgressiveTopBlur.lastLeft == hostX,
                    "full-width band: window left matches host left got " + (decAt[0] + ProgressiveTopBlur.lastLeft) + " expected " + hostX);
            check(ProgressiveTopBlur.lastWidth == hostW,
                    "full-width band: width spans full host width got " + ProgressiveTopBlur.lastWidth + " expected " + hostW);
            check(ProgressiveTopBlur.lastLeft >= 0 && ProgressiveTopBlur.lastLeft + ProgressiveTopBlur.lastWidth <= decoration.getWidth(),
                    "full-width band: band fits cleanly inside decoration bounds got "
                            + ProgressiveTopBlur.lastLeft + ".." + (ProgressiveTopBlur.lastLeft + ProgressiveTopBlur.lastWidth)
                            + " layerW=" + decoration.getWidth());
            restore.invoke(null, state);
            decor.removeView(island); decor.detach();
        }
    }

    private static void halfScreenSheetHeaderGeometry() throws Throwable {
        Method apply = FloatingHeaderStyle.class.getDeclaredMethod("applySeparated",
                View.class, FloatingHeaderStyle.SeparatedState.class, int.class, int.class, int.class, View.class);
        apply.setAccessible(true);
        Method restore = FloatingHeaderStyle.class.getDeclaredMethod("restoreSeparated",
                FloatingHeaderStyle.SeparatedState.class);
        restore.setAccessible(true);
        int corner = 24, gap = 8, elevation = 4;

        SystemBarsCoordinator.forcedTop = 110;
        LauncherUI activity = new LauncherUI();
        try {
            ViewGroup decor = root(activity); decor.attach();
            decor.layout(0, 0, 1200, 2400);
            RelativeLayout sheet = new RelativeLayout(activity);
            sheet.setClipToOutline(true);
            sheet.setClipChildren(true);
            decor.addView(sheet, margin(0, 600, 0, 0));
            RelativeLayout chatLayout = new RelativeLayout(activity);
            sheet.addView(chatLayout, new ViewGroup.LayoutParams(1200, 1800));
            ActionBarContainer header = new ActionBarContainer(activity);
            androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
            RelativeLayout parts = new RelativeLayout(activity);
            toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
            header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
            sheet.addView(header, margin(12, 8, 12, 0));

            ViewGroup left = new ViewGroup(activity);
            ImageView back = new ImageView(activity); back.setPadding(0, 0, 20, 0);
            left.addView(back, new ViewGroup.LayoutParams(60, 60));
            TextView title = new TextView(activity); title.setText("Sheet Chat");
            RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60);
            titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
            ViewGroup right = new ViewGroup(activity);
            LinearLayout menuHost = new LinearLayout(activity);
            menuHost.addView(new ViewGroup(activity), new ViewGroup.LayoutParams(44, 60));
            right.addView(menuHost, new ViewGroup.LayoutParams(44, 60));
            parts.addView(left, 0, new RelativeLayout.LayoutParams(60, 60));
            parts.addView(title, 1, titleRule);
            RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(44, 60);
            rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            parts.addView(right, 2, rightRule);

            int headerW = 1176;
            sheet.layout(0, 600, 1200, 2400);
            chatLayout.layout(0, 0, 1200, 1800);
            header.layout(12, 8, 12 + headerW, 68);
            toolbar.layout(0, 0, headerW, 60);
            parts.layout(0, 0, headerW, 60);
            left.layout(0, 0, 60, 60);
            title.layout(100, 0, 300, 60);
            right.layout(headerW - 44, 0, headerW, 60);

            Object state = apply.invoke(null, header, null, corner, gap, elevation, chatLayout);
            check(state != null, "half-screen sheet: separated state built");
            View decoration = decorationOf(state);
            ViewGroup layer = (ViewGroup) decoration.getParent();
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) layer.getLayoutParams();
            layer.layout(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
            decoration.layout(0, 0, lp.width, lp.height);

            ProgressiveTopBlur.reset();
            android.graphics.Canvas canvas = new android.graphics.Canvas();
            Method draw = decoration.getClass().getDeclaredMethod("onDraw", android.graphics.Canvas.class);
            draw.setAccessible(true);
            draw.invoke(decoration, canvas);
            int[] decAt = new int[2]; decoration.getLocationInWindow(decAt);
            int bandTopInWindow = decAt[1] + ProgressiveTopBlur.lastTop;
            int expectedHeight = Math.round(68 * ProgressiveTopBlur.HEIGHT_FACTOR);
            check(ProgressiveTopBlur.draws == 1 && bandTopInWindow == 600,
                    "half-screen sheet: progressive blur starts flush at sheet top 600, got " + bandTopInWindow);
            check(ProgressiveTopBlur.lastBottom - ProgressiveTopBlur.lastTop == expectedHeight,
                    "half-screen sheet: blur height stays compact (" + expectedHeight + "), got "
                            + (ProgressiveTopBlur.lastBottom - ProgressiveTopBlur.lastTop));
            check(sheet.getClipToOutline() && sheet.getClipChildren(),
                    "half-screen sheet: preserves sheet rounded clipToOutline and clipChildren");
            apply.invoke(null, header, state, corner, gap, elevation, chatLayout);
            int idle = decoration.invalidations;
            for (int i = 0; i < 10; i++) apply.invoke(null, header, state, corner, gap, elevation, chatLayout);
            check(decoration.invalidations == idle, "stable header geometry does not schedule another draw");
            ViewGroup rows = new RelativeLayout(activity);
            View row = new View(activity);
            rows.addView(row, new ViewGroup.LayoutParams(100, 60));
            FloatingHeaderStyle.SeparatedState split = (FloatingHeaderStyle.SeparatedState) state;
            split.trackScroll(rows);
            int refreshes = ChatGlassSurface.refreshes;
            split.trackScroll(rows);
            row.setTranslationY(-5f);
            split.trackScroll(rows);
            split.trackScroll(rows);
            check(ChatGlassSurface.refreshes == refreshes + 1, "one refresh for one list movement");
            android.graphics.Path clip = ProgressiveTopBlur.lastClip;
            check(clip != null && canvas.activeClip == null && clip.bounds.top + decAt[1] == 600
                            && clip.bounds.left + decAt[0] == 0 && clip.bounds.width() == 1200,
                    "sheet gradient is clipped at the sheet edge and restores the canvas");
            check(java.util.Arrays.equals(clip.corners, new float[]{16,16,16,16,0,0,0,0}),
                    "sheet without an outline radius rounds only the upper corners");
            draw.invoke(decoration, canvas);
            check(ProgressiveTopBlur.lastClip == clip && clip.builds == 1,
                    "stationary sheet reuses the previous path");
            sheet.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override public void getOutline(View v, android.graphics.Outline out) {
                    out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 32f);
                }
            });
            draw.invoke(decoration, canvas);
            check(java.util.Arrays.equals(ProgressiveTopBlur.lastClip.corners, new float[]{32,32,32,32,0,0,0,0}),
                    "sheet follows the native radius when its outline arrives");
            chatLayout.layout(20, 4, 1180, 1800);
            draw.invoke(decoration, canvas);
            check(ProgressiveTopBlur.lastClip.bounds.left + decAt[0] == 20
                            && ProgressiveTopBlur.lastClip.bounds.top + decAt[1] == 604
                            && ProgressiveTopBlur.lastWidth == 1160 && canvas.activeClip == null,
                    "inset chat background without clipToOutline supplies the sheet bounds");

            // Transitioning from half-screen sheet to full-screen restores full-window progressive blur.
            sheet.layout(0, 0, 1200, 2400);
            chatLayout.layout(0, 0, 1200, 2400);
            header.layout(12, 114, 12 + headerW, 174);
            toolbar.layout(0, 0, headerW, 60);
            parts.layout(0, 0, headerW, 60);
            left.layout(0, 0, 60, 60);
            title.layout(100, 0, 300, 60);
            right.layout(headerW - 44, 0, headerW, 60);
            state = apply.invoke(null, header, state, corner, gap, elevation, chatLayout);
            lp = (ViewGroup.MarginLayoutParams) layer.getLayoutParams();
            layer.layout(lp.leftMargin, lp.topMargin, lp.leftMargin + lp.width, lp.topMargin + lp.height);
            decoration.layout(0, 0, lp.width, lp.height);
            ProgressiveTopBlur.reset();
            draw.invoke(decoration, new android.graphics.Canvas());
            decoration.getLocationInWindow(decAt);
            check(ProgressiveTopBlur.draws == 1 && decAt[1] + ProgressiveTopBlur.lastTop == Math.max(0, 114 - 128),
                    "expanded sheet: progressive blur covers full top edge to window 0, got draws="
                            + ProgressiveTopBlur.draws + " top=" + (decAt[1] + ProgressiveTopBlur.lastTop));
            check(ProgressiveTopBlur.lastClip == null, "expanded chat releases the rounded gradient clip");
            check(!sheet.getClipToOutline() && !sheet.getClipChildren(),
                    "expanded sheet: fullscreen un-clips parent for outdented shadow");

            restore.invoke(null, state);
            check(sheet.getClipChildren() && sheet.getClipToOutline(),
                    "half-screen sheet: restore preserves/returns clips");
            decor.removeView(sheet); decor.detach();
        } finally {
            SystemBarsCoordinator.forcedTop = 0;
        }
    }

    private static void topEdgeAncestorPaddingAndMarginGeometry() throws Throwable {
        Class<?> style = FloatingHeaderStyle.class;
        Class<?> topEdgeStateClass = FloatingHeaderStyle.TopEdgeState.class;
        Method applyTopEdge = style.getDeclaredMethod("applyTopEdgeToEdge", View.class, Activity.class, topEdgeStateClass);
        Method restoreTopEdge = style.getDeclaredMethod("restoreTopEdge", topEdgeStateClass);
        Method applySep = style.getDeclaredMethod("applySeparated", View.class, FloatingHeaderStyle.SeparatedState.class,
                int.class, int.class, int.class, View.class);
        Method restoreSepDeferred = style.getDeclaredMethod("restoreSeparated", FloatingHeaderStyle.SeparatedState.class, boolean.class);

        // ChattingMainUI external notification hierarchy:
        // decor -> #content -> LinearLayout -> FrostedContentView -> RelativeLayout(paddingTop=144) -> ChattingUILayout(topMargin=144)
        com.tencent.mm.ui.chatting.variants.ChattingMainUI mainUi = new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        ViewGroup decor = root(mainUi); decor.attach();
        ViewGroup content = new ViewGroup(mainUi); content.setId(android.R.id.content);
        content.setPadding(0, 10, 0, 0);
        LinearLayout outer = new LinearLayout(mainUi); outer.setPadding(0, 24, 0, 0);
        ViewGroup frosted = new ViewGroup(mainUi);
        RelativeLayout host = new RelativeLayout(mainUi); host.setPadding(0, 144, 0, 0);
        RelativeLayout chatLayout = new RelativeLayout(mainUi);
        ViewGroup.MarginLayoutParams chatMargin = margin(0, 144, 0, 0);
        decor.addView(content); content.addView(outer); outer.addView(frosted);
        frosted.addView(host); host.addView(chatLayout, chatMargin);
        decor.layout(0, 0, 1200, 2670);

        Object topState = applyTopEdge.invoke(null, chatLayout, mainUi, null);
        check(outer.getPaddingTop() == 0 && host.getPaddingTop() == 0,
                "applyTopEdgeToEdge zeroes intermediate ancestor paddingTop");
        check(chatMargin.topMargin == 0, "applyTopEdgeToEdge zeroes ChattingUILayout topMargin");
        check(content.getPaddingTop() == 10, "applyTopEdgeToEdge stops before #content");
        android.view.Window window = mainUi.getWindow();
        int statusWrites = window.statusWrites, appearanceWrites = window.insetsController.writes;
        for (int i = 0; i < 120; i++) topState = applyTopEdge.invoke(null, chatLayout, mainUi, topState);
        check(window.statusWrites == statusWrites && window.insetsController.writes == appearanceWrites,
                "stationary frames never rewrite the status bar");
        window.statusBarColor = 0xff123456;
        window.insetsController.appearance ^= 16;
        topState = applyTopEdge.invoke(null, chatLayout, mainUi, topState);
        check(window.statusWrites == statusWrites + 1 && window.insetsController.writes == appearanceWrites + 1,
                "reassert both settings once if the host overwrites them");

        // Host rewrites paddingTop & topMargin on next layout pass -> re-zeroed on re-apply.
        host.setPadding(0, 144, 0, 0);
        chatMargin.topMargin = 144;
        topState = applyTopEdge.invoke(null, chatLayout, mainUi, topState);
        check(host.getPaddingTop() == 0 && chatMargin.topMargin == 0,
                "applyTopEdgeToEdge re-zeroes rewritten ancestor paddingTop and layout topMargin");

        restoreTopEdge.invoke(null, topState);
        check(outer.getPaddingTop() == 24 && host.getPaddingTop() == 144,
                "restoreTopEdge restores intermediate ancestor paddingTop got outer="
                        + outer.getPaddingTop() + " host=" + host.getPaddingTop());
        check(chatMargin.topMargin == 144, "restoreTopEdge restores layout topMargin got " + chatMargin.topMargin);
        decor.removeView(content); decor.detach();

        // Detaching on a finishing standalone chat activity skips mutating topEdge/windowHeader/views.
        Method restoreTopEdgeDetach = style.getDeclaredMethod("restoreTopEdge", topEdgeStateClass, boolean.class);
        Method restoreWinHeaderDetach = style.getDeclaredMethod("restoreWindowHeader",
                FloatingHeaderStyle.WindowHeaderState.class, boolean.class);
        Method applyWinHeader = style.getDeclaredMethod("applyWindowHeader",
                View.class, View.class, Activity.class, FloatingHeaderStyle.WindowHeaderState.class);
        com.tencent.mm.ui.chatting.variants.ChattingMainUI finishUi =
                new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        ViewGroup finishDecor = root(finishUi); finishDecor.attach();
        ViewGroup finishContent = new ViewGroup(finishUi); finishContent.setId(android.R.id.content);
        finishContent.setPadding(0, 48, 0, 0);
        RelativeLayout finishHost = new RelativeLayout(finishUi); finishHost.setPadding(0, 144, 0, 0);
        RelativeLayout finishChat = new RelativeLayout(finishUi);
        ViewGroup.MarginLayoutParams finishMargin = margin(0, 144, 0, 0);
        ActionBarContainer finishHeader = new ActionBarContainer(finishUi);
        finishDecor.addView(finishContent);
        finishContent.addView(finishHost);
        finishHost.addView(finishChat, finishMargin);
        finishContent.addView(finishHeader);
        Object finishTopState = applyTopEdge.invoke(null, finishChat, finishUi, null);
        Object finishWinState = applyWinHeader.invoke(null, finishChat, finishHeader, finishUi, null);
        finishUi.finishing = true;
        finishUi.getWindow().setStatusBarColor(0x11223344);
        restoreTopEdgeDetach.invoke(null, finishTopState, true);
        restoreWinHeaderDetach.invoke(null, finishWinState, true);
        check(finishHost.getPaddingTop() == 0 && finishMargin.topMargin == 0,
                "finishing detach skips mutating ancestor padding and chat margin");
        check(finishContent.getPaddingTop() == 0,
                "finishing detach skips mutating #content padding");
        check(finishUi.getWindow().statusBarColor == 0x11223344,
                "finishing detach skips mutating dying window statusBarColor");
        finishDecor.removeView(finishContent); finishDecor.detach();

        // Deferred separated layer removal during AOSP dispatchDetachedFromWindow-style index loop.
        LauncherUI act = new LauncherUI();
        ViewGroup islandDecor = root(act); islandDecor.attach();
        RelativeLayout island = new RelativeLayout(act);
        RelativeLayout siblingChat = new RelativeLayout(act);
        island.addView(siblingChat, new RelativeLayout.LayoutParams(-1, -1));
        ActionBarContainer header = new ActionBarContainer(act);
        androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(act);
        RelativeLayout parts = new RelativeLayout(act);
        toolbar.addView(parts, new ViewGroup.LayoutParams(600, 60));
        header.addView(toolbar, new ViewGroup.LayoutParams(600, 60));
        island.addView(header, margin(12, 3, 12, 0));
        View left = new View(act), right = new View(act); TextView title = new TextView(act);
        RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60);
        titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
        RelativeLayout.LayoutParams rightRule = new RelativeLayout.LayoutParams(44, 60);
        rightRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        parts.addView(left, new RelativeLayout.LayoutParams(44, 60));
        parts.addView(title, titleRule);
        parts.addView(right, rightRule);
        islandDecor.addView(island, new ViewGroup.LayoutParams(600, 200));
        island.layout(0, 0, 600, 200);
        header.layout(0, 3, 600, 63); toolbar.layout(0, 0, 600, 60); parts.layout(0, 0, 600, 60);
        left.layout(0, 0, 44, 60); right.layout(556, 0, 600, 60); title.layout(50, 0, 550, 60);
        FloatingHeaderStyle.SeparatedState sepState =
                (FloatingHeaderStyle.SeparatedState) applySep.invoke(null, header, null, 24, 8, 4, null);
        View decoration = decorationOf(sepState);
        ViewGroup layer = (ViewGroup) decoration.getParent();
        check(layer.getParent() == island && island.getChildCount() == 3,
                "separated layer inserted into island alongside layout and header");
        int count = island.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = island.getChildAt(i);
            check(child != null, "AOSP detach loop never sees null slot at index " + i);
            if (child == header) restoreSepDeferred.invoke(null, sepState, true);
        }
        check(layer.getParent() == island && island.getChildCount() == 3,
                "deferred separated restore keeps layer attached until detach loop finishes");
        Handler.drain();
        check(layer.getParent() == null && island.getChildCount() == 2,
                "Handler.drain removes separated layer cleanly after detach");
        islandDecor.removeView(island); islandDecor.detach();
    }

    private static void notificationHeaderGeometry() throws Exception {
        ChattingUI activity = new ChattingUI();
        ViewGroup decor = root(activity); decor.attach();
        ActionBarContainer header = new ActionBarContainer(activity);
        // Notification ChattingMainUI uses ActionBarOverlayLayout: it measures its
        // known native children, but lays out every child using its measured size.
        ViewGroup overlay = new ViewGroup(activity) {
            @Override protected void onMeasure(int width, int height) {
                header.measure(View.MeasureSpec.makeMeasureSpec(View.MeasureSpec.getSize(width) - 24, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY));
                setMeasuredDimension(View.MeasureSpec.getSize(width), View.MeasureSpec.getSize(height));
            }
        };
        decor.addView(overlay); overlay.setPadding(7, 11, 0, 0);
        overlay.addView(header, margin(12, 45, 12, 0));
        androidx.appcompat.widget.Toolbar toolbar = new androidx.appcompat.widget.Toolbar(activity);
        RelativeLayout parts = new RelativeLayout(activity);
        header.addView(toolbar, new ViewGroup.LayoutParams(-1, 60));
        toolbar.addView(parts, new ViewGroup.LayoutParams(-1, 60));
        View back = new View(activity), menu = new View(activity);
        TextView title = new TextView(activity); title.setText("Notification chat");
        RelativeLayout.LayoutParams titleRule = new RelativeLayout.LayoutParams(-2, 60);
        titleRule.addRule(RelativeLayout.CENTER_IN_PARENT);
        RelativeLayout.LayoutParams menuRule = new RelativeLayout.LayoutParams(60, 60);
        menuRule.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
        parts.addView(back, new RelativeLayout.LayoutParams(60, 60));
        parts.addView(title, titleRule); parts.addView(menu, menuRule);
        Method apply = FloatingHeaderStyle.class.getDeclaredMethod("applySeparated", View.class, FloatingHeaderStyle.SeparatedState.class, int.class, int.class, int.class);
        apply.setAccessible(true);
        Method restore = FloatingHeaderStyle.class.getDeclaredMethod("restoreSeparated", FloatingHeaderStyle.SeparatedState.class);
        restore.setAccessible(true);
        Object state = null;
        for (int width : new int[]{600, 600, 720}) {
            overlay.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
            overlay.layout(20, 30, 20 + width, 930);
            state = apply.invoke(null, header, state, 24, 8, 4);
            check(state != null, "notification header has a separated decoration");
            View decoration = decorationOf(state);
            View layer = (View) decoration.getParent();
            check(layer.getMeasuredWidth() == layer.getLayoutParams().width
                            && layer.getMeasuredHeight() == layer.getLayoutParams().height
                            && decoration.getWidth() == layer.getLayoutParams().width
                            && decoration.getHeight() == layer.getLayoutParams().height,
                    "notification parent must not leave the glass layer at zero or stale size");
            int[] layerAt = new int[2], rootAt = new int[2], overlayAt = new int[2];
            layer.getLocationInWindow(layerAt); parts.getLocationInWindow(rootAt); overlay.getLocationInWindow(overlayAt);
            int bandTop = rootAt[1] - Math.max(0, Math.min(rootAt[1], 128));
            check(layerAt[0] == overlayAt[0] - 30
                            && layerAt[0] + layer.getMeasuredWidth() == overlayAt[0] + width + 30
                            && layerAt[1] == bandTop - 30,
                    "notification glass spans the full overlay width horizontally and reaches the window top");
            ProgressiveTopBlur.reset();
            android.graphics.Canvas canvas = new android.graphics.Canvas();
            Method draw = decoration.getClass().getDeclaredMethod("onDraw", android.graphics.Canvas.class);
            draw.setAccessible(true); draw.invoke(decoration, canvas);
            int[] decorationAt = new int[2]; decoration.getLocationInWindow(decorationAt);
            check(ProgressiveTopBlur.draws > 0
                            && decorationAt[0] + ProgressiveTopBlur.lastLeft == overlayAt[0]
                            && ProgressiveTopBlur.lastWidth == width,
                    "notification progressive blur matches full overlay width");
            check(!canvas.roundPaints.isEmpty(), "notification glass paints in the current frame");
        }
        restore.invoke(null, state);
        check(overlay.getChildCount() == 1 && overlay.getChildAt(0) == header,
                "notification decoration cleanup leaves the native title in place");
        decor.removeView(overlay); decor.detach();
    }

    private static void init() throws Exception {        FloatingChatHeaderFeature.init(ChatHeaderToolbarChecks.class.getClassLoader());
        XC_LoadPackage.LoadPackageParam param = new XC_LoadPackage.LoadPackageParam(); param.classLoader = ChatHeaderToolbarChecks.class.getClassLoader();
        ChatToolbarFeature.INSTANCE.init(param);
    }

    private static void existingTagRecovery(boolean preFix) throws Throwable {
        flags(false,true);
        LauncherUI activity = new LauncherUI(); root(activity).attach();
        ChatFooter footer = new ChatFooter(activity); root(activity).addView(footer, margin(0,0,0,0));
        XposedBridge.constructed(footer);
        for (int i=0;i<12;i++) Handler.tick();
        check(footer.attachListeners.size() == 1 && countToolbar(footer) == 0,
                "initial observation keeps waiting slowly when the input column is missing");
        LinearLayout input = input(activity); footer.addView(input);
        // No global-layout event is dispatched: specifically test the existing tag
        // after-attach path that used to return without refreshing its lifecycle.
        XposedBridge.invoke(footer,"onAttachedToWindow",new Class<?>[0]); Handler.drain();
        check(countToolbar(footer) == (preFix ? 0 : 1), "tagged after-attach refresh recovers existing lifecycle");
        check(footer.attachListeners.size() == 1, "tagged callback keeps original attach listener");
        stop(activity);
    }

    private static void toolbarNoisyPanels() throws Throwable {
        flags(false, true);
        LauncherUI activity = new LauncherUI(); root(activity).attach();
        ChatFooter footer = new ChatFooter(activity); root(activity).addView(footer);
        ViewGroup body = new ViewGroup(activity); footer.addView(body); body.addView(new View(activity));
        LinearLayout column = input(activity); body.addView(column);
        com.tencent.mm.pluginsdk.ui.chat.AppPanel huge = new com.tencent.mm.pluginsdk.ui.chat.AppPanel(activity) {
            @Override public int getChildCount() { return 10000; }
            @Override public View getChildAt(int index) { throw new AssertionError("native panel must not be traversed"); }
        };
        huge.setVisibility(View.GONE); footer.addView(huge);
        Method finder = ChatToolbarFeature.class.getDeclaredMethod("findInputContainer", ViewGroup.class);
        finder.setAccessible(true);
        check(finder.invoke(null, footer) == column, "visible input survives a huge hidden native panel");
        Object nativeTag = new Object(); footer.setTag(0x7E000102, nativeTag);
        XposedBridge.invoke(footer, "onLayout", new Class<?>[]{boolean.class,int.class,int.class,int.class,int.class},
                true, 0, 0, 400, 60);
        Handler.drain();
        check(column.findViewWithTag(TOOLBAR) != null, "layout-only entry mounts even when constructor/attach were missed");
        check(footer.getTag(0x7E000102) == nativeTag, "a foreign keyed tag is preserved and does not gate our lifecycle");
        huge.setVisibility(View.VISIBLE);
        check(finder.invoke(null, footer) == column, "known input column avoids a visible native panel too");
        footer.removeView(body);
        LinearLayout real = input(activity), decoy = input(activity); decoy.setVisibility(View.GONE);
        footer.addView(real); footer.addView(decoy);
        check(finder.invoke(null, footer) == real, "fallback rejects a hidden later editor column");
        LinearLayout voiceColumn = new LinearLayout(activity);
        voiceColumn.setOrientation(LinearLayout.VERTICAL);
        ViewGroup voiceEditor = new com.tencent.mm.pluginsdk.ui.VoiceInputScrollView(activity);
        voiceEditor.addView(new android.widget.EditText(activity));
        voiceColumn.addView(voiceEditor); footer.addView(voiceColumn);
        real.setVisibility(View.INVISIBLE);
        check(finder.invoke(null, footer) == null,
                "voice transcript never becomes the toolbar host when the normal composer is covered");
        real.setVisibility(View.VISIBLE);
        check(finder.invoke(null, footer) == real,
                "closing voice input retains the original toolbar column");
        stop(activity);
    }

    private static void loadingIndicators() {
        LauncherUI activity = new LauncherUI();
        com.tencent.mm.ui.chatting.view.MMChattingListView host =
                new com.tencent.mm.ui.chatting.view.MMChattingListView(activity);
        android.widget.LinearLayout before = new android.widget.LinearLayout(activity);
        android.widget.LinearLayout after = new android.widget.LinearLayout(activity);
        ViewGroup list = new ViewGroup(activity);
        android.widget.ProgressBar top = new android.widget.ProgressBar(activity);
        android.widget.ProgressBar bottom = new android.widget.ProgressBar(activity);
        android.widget.ProgressBar transfer = new android.widget.ProgressBar(activity);
        android.widget.ProgressBar determinate = new android.widget.ProgressBar(activity);
        determinate.spinning = false;
        host.addView(before); host.addView(list); host.addView(after);
        before.addView(top); before.addView(determinate); after.addView(bottom); list.addView(transfer);
        host.attach(); host.layout(0,0,400,800);
        before.layout(0,0,400,60); after.layout(0,860,400,920);
        top.layout(0,0,60,60); bottom.layout(0,0,60,60);
        transfer.layout(0,-60,60,0); determinate.layout(0,0,60,60);
        host.scrollY = 60;
        FloatingChatHeaderFeature.LoadingIndicators indicators = new FloatingChatHeaderFeature.LoadingIndicators();
        for (int i=0;i<120;i++) indicators.sync(list);
        check(!top.indicator.visible && !bottom.indicator.visible && top.changes==1 && bottom.changes==1,
                "parked loaders stop once without a frame loop");
        check(top.getVisibility()==View.VISIBLE && top.getHeight()==60 && transfer.changes==0 && determinate.changes==0,
                "native layout, transfer progress and determinate indicators are untouched");
        host.scrollY = 59; indicators.sync(list);
        check(top.indicator.visible && !bottom.indicator.visible, "one pixel of pull reveals and resumes top spinner");
        host.scrollY = 61; indicators.sync(list);
        check(!top.indicator.visible && bottom.indicator.visible, "bottom spinner resumes on pull up");
        top.indicator.visible=true; indicators.sync(list);
        check(!top.indicator.visible, "window resume cannot leave a parked spinner ticking");
        before.setTranslationY(2); indicators.sync(list);
        check(top.indicator.visible, "native pull translation is included");
        before.setTranslationY(0); indicators.sync(list);
        indicators.restore();
        check(top.indicator.visible && bottom.indicator.visible, "feature release restores animation ownership");
    }

    private static void pinnedCardGeometry() throws Throwable {
        flags(true, false);
        LauncherUI activity = new LauncherUI(); root(activity).attach();
        Tree chat = tree(activity, false, false);
        View scroll = chat.layout.getChildAt(0); chat.layout.removeView(scroll);
        android.widget.FrameLayout content = new android.widget.FrameLayout(activity);
        chat.layout.addView(content); content.addView(scroll); content.layout(0,40,400,800);
        content.setPadding(0,13,0,0);
        com.tencent.mm.ui.chatting.view.MMChattingListView messages =
                new com.tencent.mm.ui.chatting.view.MMChattingListView(activity);
        content.addView(messages);
        com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView list =
                new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(activity);
        messages.addView(list);
        for (int i=0;i<300;i++) list.addView(new View(activity));
        list.setPadding(2,20,3,4);
        com.tencent.mm.ui.tipsbar.ChatTipsBarGroup tips = new com.tencent.mm.ui.tipsbar.ChatTipsBarGroup(activity);
        tips.target = list;
        content.addView(tips, margin(1,2,3,4));
        android.widget.FrameLayout wrapper = new android.widget.FrameLayout(activity); tips.addView(wrapper);
        RelativeLayout panel = new RelativeLayout(activity); panel.setId(0x7f093d1f);
        ColorDrawable original = new ColorDrawable(0xFFF7F7F7); panel.setBackground(original); wrapper.addView(panel);
        // Expand scrim: a plain full-size View that stretched the group (and its glass) to the screen bottom.
        View scrim = new View(activity); ColorDrawable scrimColor = new ColorDrawable(0x80000000);
        scrim.setBackground(scrimColor);
        wrapper.addView(scrim, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ViewGroup items = new ViewGroup(activity); items.setId(0x7f095a10); panel.addView(items);
        View rear = new View(activity); rear.setId(0x7f096d78);
        ColorDrawable rearFill = new ColorDrawable(0xffffffff); rear.setBackground(rearFill); panel.addView(rear);
        // One pinned entry: a container with WeChat's own white card around a leaf that draws itself.
        ViewGroup entry = new ViewGroup(activity); ColorDrawable entryCard = new ColorDrawable(0xFFFFFFFF);
        entry.setBackground(entryCard); items.addView(entry);
        View item = new View(activity); ColorDrawable itemColor = new ColorDrawable(0xFF123456);
        item.setBackground(itemColor); entry.addView(item);
        XposedBridge.constructed(chat.layout); Handler.drain();
        check(FloatingChatFooterFeature.adopted.contains(chat.footer),
                "header pre-draw hands the page's ChatFooter to the footer feature (old GlassPatch.onFrame backstop)");
        check(((ViewGroup.MarginLayoutParams)tips.getLayoutParams()).topMargin == 19,
                "pinned card compensates both parent screen y40 and padding13");
        int y = content.getPaddingTop() + ((ViewGroup.MarginLayoutParams)tips.getLayoutParams()).topMargin;
        tips.layout(12,y,388,y+64);
        int[] position = new int[2]; tips.getLocationOnScreen(position);
        check(position[1] == 72, "pinned card screen top clears header64 and gap8");
        check(tips.getElevation() == 4f, "pinned card is found beyond a populated message subtree");
        check(panel.getBackground() == null && item.getBackground() == itemColor,
                "nested tip chrome clears without touching host item backgrounds");
        check(entry.getBackground() == null,
                "pinned entry card loses its white fill so the glass shows through (old GlassPatch.onCardApplied)");
        check(rear.getBackground() == null, "native decorative strip cleared");
        panel.layout(0,0,376,64); items.layout(8,0,368,52); rear.layout(16,34,360,50);
        chat.layout.getViewTreeObserver().draw();
        check(panel.getBackground() instanceof ChatGlassSurface && entry.getBackground() instanceof ChatGlassSurface,
                "folded deck uses two independent glass surfaces");
        android.widget.FrameLayout fold = new android.widget.FrameLayout(activity);
        fold.setId(0x7f090bea);
        panel.addView(fold, new ViewGroup.LayoutParams(40,16));
        View second = new ViewGroup(activity);
        android.animation.ValueAnimator.enabled = true;
        items.addView(second); rear.setVisibility(View.GONE);
        chat.layout.getViewTreeObserver().draw();
        check(panel.getBackground() == null && entry.getBackground() instanceof ChatGlassSurface
                && second.getBackground() instanceof ChatGlassSurface && entry.getBackground() != second.getBackground(),
                "expanded pins each have their own glass surface");
        check(((ChatGlassSurface) entry.getBackground()).insets[3] == 3
                && ((ChatGlassSurface) second.getBackground()).insets[1] == 3, "adjacent pins leave a six dp gap");
        check(fold.getLayoutParams().height == 44 && fold.getChildCount() == 1 &&
                "收起置顶".contentEquals(((android.widget.TextView)fold.getChildAt(0)).getText()), "visible collapse action");

        android.animation.ValueAnimator animation = android.animation.ValueAnimator.last;
        check(animation.duration == 240 && second.getTranslationY() < entry.getTranslationY(), "second row unfolds from behind first");
        animation.frame(1f);
        check(second.getTranslationY() == 0f && entry.getTranslationY() == 0f, "expanded entries settle at native hit positions");
        items.removeView(second); rear.setVisibility(View.VISIBLE);
        chat.layout.getViewTreeObserver().draw();
        check(fold.getChildCount() == 0 && fold.getLayoutParams().height == 16, "collapse restores host button");
        check(android.animation.ValueAnimator.last.duration == 180 && second.getBackground() == null,
                "fold returns to deck and releases removed row");
        android.animation.ValueAnimator.last.frame(1f);
        android.animation.ValueAnimator.enabled = false;
        rear.setVisibility(View.GONE);
        chat.layout.getViewTreeObserver().draw();
        check(scrim.getVisibility() == View.GONE && scrim.getAlpha() == 0f && scrim.getBackground() == null,
                "expand scrim no longer stretches the pinned card to the screen bottom");
        check(panel.getVisibility() == View.VISIBLE && item.getVisibility() == View.VISIBLE,
                "only the structural scrim is hidden, never the card body or its rows");
        check(list.getPaddingTop() == 92, "pinned card adds header64 and gap8 to native list padding20");
        View firstExtra = new View(activity), secondExtra = new View(activity);
        chat.layout.addView(firstExtra, margin(1,2,3,4));
        chat.layout.addView(secondExtra, margin(5,6,7,8));
        chat.layout.getViewTreeObserver().draw();
        int firstWrites = firstExtra.layouts, secondWrites = secondExtra.layouts;
        ViewGroup.MarginLayoutParams firstParams = (ViewGroup.MarginLayoutParams) firstExtra.getLayoutParams();
        ViewGroup.MarginLayoutParams secondParams = (ViewGroup.MarginLayoutParams) secondExtra.getLayoutParams();
        int stableTop = firstParams.topMargin;
        for(int i=0;i<4;i++) chat.layout.getViewTreeObserver().draw();
        check(firstWrites == firstExtra.layouts && secondWrites == secondExtra.layouts,
                "stable extra cards never schedule another layout");
        check(stableTop > secondParams.topMargin && secondParams.topMargin == 8,
                "stable first card still consumes header inset");
        firstParams.topMargin++;
        chat.layout.getViewTreeObserver().draw();
        check(firstExtra.layouts == firstWrites + 1 && firstParams.topMargin == stableTop
                        && secondExtra.layouts == secondWrites, "only rewritten extra margin is repaired");
        check(list.getPaddingTop() == 92, "stable frames do not accumulate our list inset");
        wrapper.layout(0,0,376,64); panel.layout(0,6,376,46);
        chat.layout.getViewTreeObserver().draw();
        // Only the style double records the clamp; the separated-geometry variant compiles the real style.
        Integer clamped = clampedForTest();
        if (clamped != null) check(clamped == 46,
                "pinned card height follows the card body bottom (wrapper 0 + panel 6 + 40), not the group");
        XposedBridge.invoke(tips,"setListViewPaddingTop",new Class<?>[]{int.class},72);
        check(tips.observedTop == 20 && list.getTag(0).equals(20),
                "native baseline capture sees its own padding without our inset");
        check(list.getPaddingTop() == 164,
                "native write equal to our previous number still receives the full inset");
        chat.layout.getViewTreeObserver().draw();
        check(list.getPaddingTop() == 164, "native writer reapply is stable on the next frame");
        list.setPadding(2,40,3,4); chat.layout.getViewTreeObserver().draw();
        check(list.getPaddingTop() == 112, "native padding overwrite gets our full inset reapplied");
        XposedBridge.invoke(tips,"setListViewPaddingTop",new Class<?>[]{int.class},60);
        chat.layout.getViewTreeObserver().draw();
        check(list.getPaddingTop() == 152, "native fold expansion keeps its own new list padding");
        tips.setVisibility(View.GONE); chat.layout.getViewTreeObserver().draw();
        check(list.getPaddingTop() == 144, "hidden tip removes only its extra gap");
        chat.layout.setVisibility(View.GONE);
        XposedBridge.invoke(tips,"setListViewPaddingTop",new Class<?>[]{int.class},60);
        check(list.getPaddingTop() == 80, "native writer on a hidden chat does not reapply header inset");
        chat.layout.setVisibility(View.VISIBLE); chat.layout.getViewTreeObserver().draw();
        check(list.getPaddingTop() == 144, "visible chat recovers its inset after hidden native writes");
        stop(activity);
        check(list.getPaddingTop() == 80 && panel.getBackground() == original,
                "disable preserves latest native padding and restores nested chrome");
        check(entry.getBackground() == entryCard && item.getBackground() == itemColor,
                "disable restores the pinned entry card");
        check(scrim.getBackground() == scrimColor && scrim.getAlpha() == 1f && scrim.getVisibility() == View.GONE,
                "disable restores the scrim fill but leaves showing it to the host's next expand");
        check(rear.getBackground() == rearFill, "original stack decoration restored");
        check(((ViewGroup.MarginLayoutParams)tips.getLayoutParams()).topMargin == 2,
                "disable restores original pinned-card margin");
    }

    private static void historyPreloadAnchor() throws Throwable {
        flags(true, false);
        LauncherUI activity = new LauncherUI(); root(activity).attach();
        Tree chat = tree(activity, false, false);
        com.tencent.mm.ui.chatting.view.MMChattingListView messages =
                new com.tencent.mm.ui.chatting.view.MMChattingListView(activity);
        com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView list =
                new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(activity);
        chat.layout.addView(messages); messages.addView(list); messages.target = list;
        XposedBridge.invoke(activity, "onResume", new Class<?>[0]); Handler.drain();
        chat.layout.getViewTreeObserver().draw();
        int inset = list.getPaddingTop();
        check(inset > 0, "history fixture owns a floating header inset");
        check(preloadTop(messages) == Integer.MIN_VALUE, "unset history anchor retains its sentinel");

        // Host prepends 48 older messages, then restores the same visible row (13 -> 61).
        // The gesture has already moved it 7px before the host snapshots its absolute top.
        messages.savedTop = 268 + 7;
        int offset = preloadTop(messages);
        XposedBridge.invoke(list, "setSelectionFromTop", new Class<?>[]{int.class,int.class}, 13 + 48, offset);
        check(list.selectedPosition == 61 && list.selectedTop == 275,
                "history prepend preserves the same row's screen top and gesture delta");
        check(preloadTop(messages) == offset && messages.savedTop == 275,
                "repeated anchor reads do not accumulate correction or rewrite the host snapshot");
        messages.savedTop = -462;
        list.setSelectionFromTop(60, preloadTop(messages));
        check(list.selectedTop == -462, "partially clipped history anchors retain negative coordinates");
        XposedBridge.invoke(list, "setSelectionFromTop", new Class<?>[]{int.class,int.class}, 17, 0);
        check(list.selectedPosition == 17 && list.selectedTop == inset,
                "initial last-message selection keeps its original padding-relative offset");
        XposedBridge.invoke(list, "setSelectionFromTop", new Class<?>[]{int.class,int.class}, 8, 35);
        check(list.selectedPosition == 8 && list.selectedTop == inset + 35,
                "explicit message navigation retains its requested offset");

        messages.savedTop = 275;
        list.setPadding(0,20,0,0);
        check(preloadTop(messages) == 275, "host padding replacement suspends inset correction");
        chat.layout.getViewTreeObserver().draw();
        check(list.getPaddingTop() == 20 + inset && preloadTop(messages) == 275 - inset,
                "history correction removes only the module inset and preserves native padding");
        messages.target = new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(activity);
        check(preloadTop(messages) == 275, "a different host list never uses another recycler's inset");
        messages.target = list;
        chat.layout.setVisibility(View.GONE);
        check(preloadTop(messages) == 275, "hidden chats do not adjust history anchors");
        chat.layout.setVisibility(View.VISIBLE);
        stop(activity);
        check(list.getPaddingTop() == 20 && preloadTop(messages) == 275,
                "disabled floating header leaves the native anchor unchanged");
    }

    private static int preloadTop(com.tencent.mm.ui.chatting.view.MMChattingListView messages) throws Throwable {
        return (Integer) XposedBridge.invoke(messages, "getPreloadFirstVisitViewTop", new Class<?>[0]);
    }

    private static Integer clampedForTest() {
        try { return FloatingHeaderStyle.class.getField("clamped").getInt(null); }
        catch (ReflectiveOperationException error) { return null; }
    }

    private static void panelSnapshotEntry() throws Throwable {
        flags(false,true);
        LauncherUI activity = new LauncherUI(); root(activity).attach();
        ChatFooter footer = new ChatFooter(activity); root(activity).addView(footer);
        footer.addView(input(activity));
        com.tencent.mm.pluginsdk.ui.chat.AppPanel panel = new com.tencent.mm.pluginsdk.ui.chat.AppPanel(activity);
        footer.addView(panel);
        android.widget.AbsListView grid = new android.widget.AbsListView(activity) {
            @Override public android.widget.ListAdapter getAdapter() {
                return new android.widget.ListAdapter() {
                    public int getCount(){return 13;}
                    public View getView(int pos,View old,ViewGroup parent){
                        TextView label = new TextView(activity); label.setText("tool-" + pos); return label;
                    }
                };
            }
        };
        java.lang.reflect.Field listener = android.widget.AdapterView.class.getDeclaredField("mOnItemClickListener");
        listener.setAccessible(true);
        listener.set(grid, (android.widget.AdapterView.OnItemClickListener)(parent,view,pos,id) -> {});
        panel.addView(grid);
        check(footer.attachListeners.isEmpty(), "native panel test has missed constructor and attach callbacks");
        XposedBridge.invoke(panel,"initGrid",new Class<?>[]{com.tencent.mm.pluginsdk.ui.chat.AppPanel.class},panel);
        Handler.drain();
        check(countToolbar(footer)==1, "native 13-tool snapshot callback independently observes and mounts its footer");
        check(XposedBridge.logs.stream().anyMatch(s -> s.contains("after 快照，工具数=13")),
                "native adapter snapshot preserves all 13 actions");
        check(XposedBridge.logs.stream().anyMatch(s -> s.contains("stage=panel-owner found=true")),
                "native snapshot records its footer owner without message content");
        stop(activity);
    }

    private static void lateInputAfterExhaustion() throws Throwable {
        flags(false,true);
        ChattingUI activity = new ChattingUI(); root(activity).attach();
        ChatFooter footer = new ChatFooter(activity); root(activity).addView(footer); XposedBridge.constructed(footer);
        for (int i=0;i<14;i++) {
            XposedBridge.constructed(footer);
            footer.getViewTreeObserver().global();
            Handler.tick();
        }
        check(countToolbar(footer) == 0 && Handler.pending() == 1,
                "slow retry keeps exactly one pending attempt while the input column is missing");
        check(XposedBridge.logs.stream().anyMatch(s -> s.contains("转为慢速重试")),
                "repeated observation does not reset the backoff counter");
        LinearLayout first = input(activity); ColorDrawable original = new ColorDrawable(0xFFF0F0F0); first.setBackground(original); footer.addView(first);
        Handler.tick();
        check(countToolbar(footer) == 1 && first.findViewWithTag(TOOLBAR) != null,
                "slow retry mounts when the late input column finally appears");
        int additions = first.additions;
        for (int i=0;i<20;i++) {
            footer.getViewTreeObserver().global();
            XposedBridge.constructed(footer);
            check(Handler.pending() == 1, "stable footer schedules no verification work alongside the initial panel load");
            Handler.drain();
        }
        check(first.additions == additions && countToolbar(footer) == 1, "stable layout events do not restart or add duplicate toolbar");
        Handler.tick();
        check(Handler.pending() == 0, "stable layouts retain no periodic settle probe after the initial panel load");
        View lostShell = first.findViewWithTag(TOOLBAR);
        first.removeView(lostShell);
        footer.getViewTreeObserver().global(); Handler.tick(); Handler.drain();
        check(countToolbar(footer) == 1 && first.findViewWithTag(TOOLBAR) != lostShell,
                "same input column recovers a toolbar removed by native child reinflation");
        first.findViewWithTag(TOOLBAR).setVisibility(View.GONE);
        footer.getViewTreeObserver().global(); Handler.tick(); Handler.drain();
        check(first.findViewWithTag(TOOLBAR).getVisibility() == View.VISIBLE,
                "same input column restores a shell hidden by native layout");
        footer.detach();
        check(Handler.pending() == 0 && footer.getViewTreeObserver().globals.isEmpty() && countToolbar(footer) == 0, "detach removes watcher, mount and load tasks");
        check(first.getBackground() == original, "detach restores toolbar-owned host background");
        footer.attach(); Handler.drain();
        check(countToolbar(footer) == 1 && footer.attachListeners.size() == 1 && footer.getViewTreeObserver().globals.size() == 1, "reattach reuses lifecycle and inserts once");
        footer.removeView(first);
        LinearLayout second = input(activity); footer.addView(second); footer.getViewTreeObserver().global(); Handler.tick(); Handler.drain();
        check(countToolbar(footer) == 1 && second.findViewWithTag(TOOLBAR) != null, "newly inflated replacement input host mounts once");
        stop(activity);
        check(Handler.pending() == 0 && second.findViewWithTag(TOOLBAR) == null, "disable cancels replacement load and removes shell");
    }

    private static void delayedTreesAndCancellation() throws Throwable {
        flags(true,true);
        LauncherUI activity = new LauncherUI(); root(activity).attach(); resume(activity); Handler.drain();
        check(Handler.pending() == 2, "no chat tree schedules one bounded discovery per feature");
        Tree late = tree(activity,true,false); Handler.tick();
        check(late.layout.attachListeners.size() == 1 && countToolbar(late.footer) == 1, "delayed chat subtree discovered in current Activity");
        stop(activity);
        flags(true,true);
        LauncherUI detached = new LauncherUI(); root(detached).attach(); resume(detached); Handler.drain();
        root(detached).detach(); check(Handler.pending() == 0, "decor detach cancels both feature discoveries"); stop(detached);
        flags(true,true);
        LauncherUI paused = new LauncherUI(); root(paused).attach(); resume(paused); Handler.drain();
        XposedBridge.invoke(paused,"onPause",new Class<?>[0]); check(Handler.pending() == 0, "inherited pause cancels both discovery tasks"); stop(paused);
        flags(true,true);
        ChattingUI exhausted = new ChattingUI(); root(exhausted).attach(); resume(exhausted); discoveryRounds();
        check(Handler.pending() > 0, "missing chat tree keeps one slow discovery attempt pending");
        stop(exhausted);
        check(Handler.pending() == 0, "leaving an absent chat tree cancels slow discovery");
    }

    private static void preciseHeaderFallback() throws Throwable {
        flags(true,false);
        LauncherUI activity = new LauncherUI(); Tree embedded = tree(activity,false,false);
        ActionBarContainer home = new ActionBarContainer(activity); root(activity).addView(home); root(activity).attach();
        check(findHeader(embedded.layout,activity) == embedded.title, "embedded fallback only unique chat-island sibling");
        ActionBarContainer duplicate = new ActionBarContainer(activity); embedded.island.addView(duplicate);
        check(findHeader(embedded.layout,activity) == null, "ambiguous embedded sibling titles rejected");
        embedded.island.removeView(duplicate);
        embedded.island.setId(android.R.id.content);
        check(findHeader(embedded.layout,activity) == null, "never use activity content/home root as embedded fallback");
        embedded.island.setId(View.NO_ID);
        ActionBarContainer localOne = new ActionBarContainer(activity), localTwo = new ActionBarContainer(activity);
        embedded.layout.addView(localOne); embedded.layout.addView(localTwo);
        check(findHeader(embedded.layout,activity) == null, "ambiguous local titles cannot fall through to sibling");
        embedded.layout.removeView(localOne); embedded.layout.removeView(localTwo);
        stop(activity);

        flags(true,false);
        ChattingUI standalone = new ChattingUI(); ViewGroup content = new ViewGroup(standalone); content.setId(android.R.id.content); root(standalone).addView(content);
        ChattingUILayout layout = new ChattingUILayout(standalone); content.addView(layout);
        ActionBarContainer title = new ActionBarContainer(standalone); root(standalone).addView(title); root(standalone).attach();
        check(findHeader(layout,standalone) == title, "standalone exact ChattingUI unique decor title retained");
        content.addView(new ChattingUILayout(standalone));
        check(findHeader(layout,standalone) == null, "standalone fallback rejects multiple chat layouts"); stop(standalone);

        flags(true,false);
        LauncherUI noMargins = new LauncherUI(); Tree tree = tree(noMargins,false,true); root(noMargins).attach();
        XposedBridge.constructed(tree.layout); Handler.drain();
        check(tree.title.getElevation() == 4f, "non-margin title params no longer abort basic header apply"); stop(noMargins);
    }

    private static void headerReparentAndDetach() throws Throwable {
        flags(true,false);
        LauncherUI activity = new LauncherUI(); ViewGroup decor = root(activity); decor.attach();
        RelativeLayout island = new RelativeLayout(activity); decor.addView(island);
        ChattingUILayout layout = new ChattingUILayout(activity); island.addView(layout);
        ChattingScrollLayout content = new ChattingScrollLayout(activity); layout.addView(content);
        XposedBridge.constructed(layout);
        check(layout.getViewTreeObserver().listeners.size() == 1, "header waits on existing layout for late title");
        ActionBarContainer title = new ActionBarContainer(activity); layout.addView(title,margin(2,3,4,5));
        layout.getViewTreeObserver().draw();
        check(Handler.pending() == 1, "late local title schedules one guarded reparent");
        layout.detach();
        check(Handler.pending() == 0 && title.getParent() == layout && layout.getViewTreeObserver().listeners.isEmpty(), "detach cancels queued reparent and restores without moving title");
        layout.attach(); Handler.drain();
        check(title.getParent() == island && title.getElevation() == 4f, "reattach can reparent local chat title after host inflation");
        int additions = island.additions;
        for(int i=0;i<10;i++) layout.getViewTreeObserver().draw(); Handler.drain();
        check(island.additions == additions && layout.attachListeners.size() == 1, "moved header reused, no repeated reparent or listener");
        stop(activity);
        check(title.getParent() == layout && ((ViewGroup.MarginLayoutParams)title.getLayoutParams()).leftMargin == 2, "disable restores original title parent and params");
    }

    private static void discoveryBoundaries() throws Throwable {
        flags(true,true);
        LauncherUI current = new LauncherUI(), foreign = new LauncherUI();
        Tree wrong = tree(foreign,true,false); ViewGroup foreignIsland = wrong.island;
        root(foreign).removeView(foreignIsland); root(current).addView(foreignIsland); root(current).attach();
        resume(current); discoveryRounds();
        check(wrong.layout.attachListeners.isEmpty() && wrong.footer.attachListeners.isEmpty(), "foreign-context trees not rediscovered"); stop(current);
        flags(true,true);
        LauncherUI ambiguous = new LauncherUI(); Tree one = tree(ambiguous,true,false), two = tree(ambiguous,true,false); root(ambiguous).attach();
        resume(ambiguous); discoveryRounds();
        check(one.layout.attachListeners.isEmpty() && two.layout.attachListeners.isEmpty() && countToolbar(one.footer)==0 && countToolbar(two.footer)==0, "multiple active exact chat trees rejected"); stop(ambiguous);
        flags(true,true);
        LauncherUI hidden = new LauncherUI(); Tree invisible = tree(hidden,true,false); invisible.island.setVisibility(View.GONE); root(hidden).attach(); resume(hidden); discoveryRounds();
        check(invisible.layout.attachListeners.isEmpty() && invisible.footer.attachListeners.isEmpty(), "hidden chat tree excluded"); stop(hidden);
        flags(true,true);
        LauncherUI huge = new LauncherUI(); root(huge).attach(); root(huge).addView(new ViewGroup(huge) {
            @Override public int getChildCount(){return 10000;}
            @Override public View getChildAt(int i){throw new AssertionError("admitted-node scan cap exceeded");}
        });
        resume(huge); discoveryRounds(); check(Handler.pending()>0, "discovery bounds enqueue bounded work as well as visits"); stop(huge);
        flags(false,true);
        LauncherUI noisy = new LauncherUI(); Tree valid = tree(noisy,true,false);
        ViewGroup noise = new ViewGroup(noisy) {
            @Override public int getChildCount(){return 10000;}
            @Override public View getChildAt(int i){throw new AssertionError("hidden sibling must not be traversed");}
        };
        noise.setVisibility(View.GONE); root(noisy).addView(noise); root(noisy).attach();
        resume(noisy); Handler.drain();
        check(countToolbar(valid.footer)==1, "hidden oversized siblings do not veto an otherwise unique footer");
        stop(noisy);
    }

    /** A notification tap reuses the running task: the chat page can arrive through
     *  onNewIntent or onStart with no further onResume for that Activity. Nothing else
     *  re-runs discovery, so the entry hook is the only recovery path. */
    private static void notificationEntry(boolean entryHooked) throws Throwable {
        resetEntryLogs();
        flags(true, true);
        Handler.finish(); // settle the bounded start-up enable probe before counting work
        LauncherUI background = new LauncherUI(); root(background).attach(); resume(background);
        XposedBridge.invoke(background, "onPause", new Class<?>[0]); Handler.drain();
        check(Handler.pending() == 0, "a backgrounded task keeps no discovery running");
        // The chat page is already inflated inside the reused task when the notification
        // is delivered; only the entry callback can restart decoration.
        LauncherUI notified = new LauncherUI();
        Tree chat = tree(notified, true, false); root(notified).attach();
        XposedBridge.invoke(notified, "onNewIntent",
                new Class<?>[]{android.content.Intent.class}, new android.content.Intent());
        Handler.drain();
        if (!entryHooked) {
            check(chat.layout.attachListeners.isEmpty() && chat.footer.attachListeners.isEmpty(),
                    "without the entry hook the notification chat page stays undecorated");
            check(countToolbar(chat.footer) == 0, "without the entry hook no input toolbar is mounted");
            check(chat.title.getElevation() == 0f, "without the entry hook the floating header is not applied");
            return;
        }
        check(hookCount(android.app.Activity.class, "onNewIntent", android.content.Intent.class) == 2,
                "both features hook Activity.onNewIntent for notification entry");
        check(hookCount(android.app.Activity.class, "onStart") == 2,
                "both features hook Activity.onStart for notification entry");
        check(XposedBridge.logs.stream().anyMatch(s -> s.contains("stage=entry trigger=onNewIntent")),
                "entry diagnostics report the notification trigger");
        check(chat.layout.attachListeners.size() == 1, "notification entry discovers the floating header tree");
        check(chat.footer.attachListeners.size() == 1 && countToolbar(chat.footer) == 1,
                "notification entry mounts the input toolbar");
        check(chat.title.getElevation() == 4f, "notification entry applies the floating header");
        stop(notified);
        check(Handler.pending() == 0, "notification entry leaves no pending discovery");

        // Same task brought forward through onStart only: still no onResume of its own.
        resetEntryLogs();
        flags(true, true);
        LauncherUI started = new LauncherUI();
        Tree again = tree(started, true, false); root(started).attach();
        XposedBridge.invoke(started, "onStart", new Class<?>[0]); Handler.drain();
        check(XposedBridge.logs.stream().anyMatch(s -> s.contains("stage=entry trigger=onStart")),
                "entry diagnostics report the start trigger");
        check(again.footer.attachListeners.size() == 1 && countToolbar(again.footer) == 1,
                "onStart entry alone mounts the input toolbar");
        check(again.title.getElevation() == 4f, "onStart entry alone applies the floating header");
        stop(started);
        check(Handler.pending() == 0, "onStart entry leaves no pending discovery");
        notificationChatAndDetachGuards();
    }

    private static class DerivedChattingUI extends ChattingUI {}

    private static ViewGroup wrapInContent(Activity a, Tree t, int w, int h) {
        ViewGroup decor = root(a);
        decor.removeView(t.island);
        ViewGroup content = new ViewGroup(a);
        content.setId(android.R.id.content);
        decor.addView(content, new ViewGroup.LayoutParams(-1, -1));
        content.addView(t.island, new ViewGroup.LayoutParams(-1, -1));
        decor.layout(0, 0, w, h);
        content.layout(0, 0, w, h);
        t.island.layout(0, 0, w, h);
        t.layout.layout(0, 0, w, h);
        t.title.layout(0, 0, w, 60);
        return content;
    }

    private static void notificationChatAndDetachGuards() throws Throwable {
        // 1. Standalone ChattingMainUI (*.ChattingMainUI) and ChattingUI subclass recognition + onStart/onNewIntent.
        Method isStandalone = FloatingChatHeaderFeature.class.getDeclaredMethod("isStandaloneChatActivity", Activity.class);
        isStandalone.setAccessible(true);
        com.tencent.mm.ui.chatting.variants.ChattingMainUI mainUi = new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        DerivedChattingUI subUi = new DerivedChattingUI();
        check((Boolean) isStandalone.invoke(null, mainUi), "isStandaloneChatActivity recognizes *.ChattingMainUI");
        check((Boolean) isStandalone.invoke(null, subUi), "isStandaloneChatActivity recognizes ChattingUI subclasses");
        check(!(Boolean) isStandalone.invoke(null, new LauncherUI()), "isStandaloneChatActivity rejects LauncherUI");

        resetEntryLogs();
        flags(true, true);
        Tree mainTree = tree(mainUi, true, false); wrapInContent(mainUi, mainTree, 400, 800); root(mainUi).attach();
        XposedBridge.invoke(mainUi, "onStart", new Class<?>[0]); Handler.drain();
        check(mainTree.footer.attachListeners.size() == 1 && countToolbar(mainTree.footer) == 1,
                "ChattingMainUI discovered on onStart mounts input toolbar");
        check(mainTree.title.getElevation() == 4f, "ChattingMainUI discovered on onStart applies floating header");
        stop(mainUi);
        check(Handler.pending() == 0, "ChattingMainUI onStart leaves no pending discovery");

        flags(true, true);
        Tree subTree = tree(subUi, true, false); wrapInContent(subUi, subTree, 400, 800); root(subUi).attach();
        XposedBridge.invoke(subUi, "onNewIntent", new Class<?>[]{android.content.Intent.class}, new android.content.Intent());
        Handler.drain();
        check(subTree.footer.attachListeners.size() == 1 && countToolbar(subTree.footer) == 1,
                "ChattingUI subclass discovered on onNewIntent mounts input toolbar");
        check(subTree.title.getElevation() == 4f, "ChattingUI subclass discovered on onNewIntent applies floating header");
        stop(subUi);
        check(Handler.pending() == 0, "ChattingUI subclass leaves no pending discovery");

        // 2. ChatEntrySupport.headerFallback must never hijack LauncherUI home ActionBarContainer.
        flags(true, false);
        LauncherUI homeOnly = new LauncherUI();
        ViewGroup homeDecor = root(homeOnly);
        ActionBarContainer homeHeader = new ActionBarContainer(homeOnly);
        androidx.appcompat.widget.Toolbar homeToolbar = new androidx.appcompat.widget.Toolbar(homeOnly);
        TextView homeTitle = new TextView(homeOnly); homeTitle.setText("WeChat");
        homeToolbar.addView(homeTitle); homeHeader.addView(homeToolbar);
        homeDecor.addView(homeHeader); homeDecor.attach();
        XposedBridge.invoke(homeOnly, "onResume", new Class<?>[0]); Handler.drain();
        check(homeHeader.getElevation() == 0f,
                "LauncherUI home ActionBarContainer without chat tree is never treated as chat header");
        stop(homeOnly);

        // 3. HeaderParent.restore() must not re-add an unmoved header, and island detach defers reparenting.
        Class<?> headerParentCls = Class.forName("dev.weliquid.feature.FloatingChatHeaderFeature$HeaderParent");
        Method hpCapture = headerParentCls.getDeclaredMethod("capture", View.class);
        hpCapture.setAccessible(true);
        java.lang.reflect.Field hpMoved = headerParentCls.getDeclaredField("moved");
        hpMoved.setAccessible(true);
        Method hpRestore = null;
        for (Method m : headerParentCls.getDeclaredMethods()) {
            if ("restore".equals(m.getName())) {
                m.setAccessible(true);
                hpRestore = m;
                if (m.getParameterCount() == 2) break;
            }
        }
        check(hpRestore != null, "HeaderParent.restore method present");
        LauncherUI hpAct = new LauncherUI();
        RelativeLayout hpChatLayout = new RelativeLayout(hpAct);
        ActionBarContainer hpHeader = new ActionBarContainer(hpAct);
        hpChatLayout.addView(hpHeader, margin(0, 0, 0, 0));
        Object unmovedHp = hpCapture.invoke(null, hpHeader);
        check(!(Boolean) hpMoved.get(unmovedHp), "newly captured HeaderParent starts unmoved");
        hpRestore.invoke(unmovedHp, hpRestore.getParameterCount() == 2
                ? new Object[]{hpHeader, false} : new Object[]{hpHeader});
        check(hpHeader.getParent() == hpChatLayout && hpChatLayout.getChildCount() == 1,
                "HeaderParent.restore on unmoved header is a safe no-op");

        // Separated island detach: attach ChattingMainUI with separated header inside a RelativeLayout island
        // holding [ChattingUILayout, layer, reparentedHeader] and simulate AOSP dispatchDetachedFromWindow().
        WexStore.INSTANCE.putString("floating_chat_header_layout_style", "SEPARATED");
        flags(true, false);
        com.tencent.mm.ui.chatting.variants.ChattingMainUI sepAct =
                new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        Tree sepTree = tree(sepAct, true, false);
        ViewGroup sepDecor = root(sepAct);
        sepTree.island.removeView(sepTree.title);
        sepTree.layout.addView(sepTree.title, margin(2, 3, 4, 5));
        wrapInContent(sepAct, sepTree, 400, 800);
        sepDecor.attach();
        XposedBridge.invoke(sepAct, "onResume", new Class<?>[0]); Handler.drain();
        sepTree.title.getViewTreeObserver().draw();
        Handler.drain();
        check(sepTree.title.getParent() == sepTree.island,
                "separated scheduleReparent moves title from ChattingUILayout to island");
        View fakeLayer = new View(sepAct);
        sepTree.island.addView(fakeLayer, 1, new RelativeLayout.LayoutParams(-1, 132));
        int count = sepTree.island.getChildCount();
        check(count == 3 && sepTree.island.getChildAt(0) == sepTree.layout
                        && sepTree.island.getChildAt(1) == fakeLayer
                        && sepTree.island.getChildAt(2) == sepTree.title,
                "separated island holds [ChattingUILayout, layer, reparentedHeader]");
        for (int i = 0; i < count; i++) {
            View child = sepTree.island.getChildAt(i);
            check(child != null, "AOSP detach index loop sees non-null child at " + i);
            for (View.OnAttachStateChangeListener l : new java.util.ArrayList<>(child.attachListeners)) {
                l.onViewDetachedFromWindow(child);
            }
        }
        check(sepTree.title.getParent() == sepTree.island && sepTree.island.getChildCount() == count,
                "detach defers HeaderParent.restore so AOSP child array is not mutated mid-loop");
        Handler.drain();
        check(sepTree.title.getParent() == sepTree.layout,
                "Handler.drain restores reparentedHeader back to ChattingUILayout");
        WexStore.INSTANCE.putString("floating_chat_header_layout_style", "");
        stop(sepAct);
        check(Handler.pending() == 0, "separated island detach leaves no pending tasks");

        // 4. ChatTipsBarGroup + list padding must not double-count when ChattingUILayout starts at y=144 below window root.
        flags(true, false);
        SystemBarsCoordinator.forcedTop = 144;
        com.tencent.mm.ui.chatting.variants.ChattingMainUI y144Act =
                new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        try {
            Tree chat = tree(y144Act, false, false);
            ViewGroup y144Content = wrapInContent(y144Act, chat, 400, 944);
            chat.island.layout(0, 144, 400, 944);
            chat.layout.layout(0, 0, 400, 800);
            chat.title.layout(0, 0, 400, 60);
            root(y144Act).attach();
            View scroll = chat.layout.getChildAt(0);
            chat.layout.removeView(scroll);
            android.widget.FrameLayout content = new android.widget.FrameLayout(y144Act);
            chat.layout.addView(content);
            content.addView(scroll);
            content.layout(0, 0, 400, 800);
            content.setPadding(0, 0, 0, 0);
            com.tencent.mm.ui.chatting.view.MMChattingListView messages =
                    new com.tencent.mm.ui.chatting.view.MMChattingListView(y144Act);
            content.addView(messages);
            com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView list =
                    new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(y144Act);
            messages.addView(list);
            list.setPadding(2, 20, 3, 4);
            com.tencent.mm.ui.tipsbar.ChatTipsBarGroup tips =
                    new com.tencent.mm.ui.tipsbar.ChatTipsBarGroup(y144Act);
            tips.target = list;
            content.addView(tips, margin(1, 2, 3, 4));
            XposedBridge.constructed(chat.layout);
            Handler.drain();
            int[] lo = new int[2];
            chat.layout.getLocationOnScreen(lo);
            check(lo[1] == 144, "y144 ChattingUILayout starts 144px below window root");
            check(((ViewGroup.MarginLayoutParams) tips.getLayoutParams()).topMargin == 72,
                    "ChatTipsBarGroup avoids double-counting y=144 offset, got topMargin="
                            + ((ViewGroup.MarginLayoutParams) tips.getLayoutParams()).topMargin);
            check(list.getPaddingTop() == 92,
                    "applyListPadding avoids double-counting y=144 offset, got paddingTop="
                            + list.getPaddingTop());
        } finally {
            SystemBarsCoordinator.forcedTop = 0;
            stop(y144Act);
        }

        // 5. Notification-entry attach hooks defer layout/header mutations so parent child list stays intact mid-attach.
        flags(true, false);
        LauncherUI deferAct = new LauncherUI();
        Tree deferTree = tree(deferAct, true, false);
        root(deferAct).attach();
        int beforeIslandChildren = deferTree.island.getChildCount();
        XposedBridge.invoke(deferTree.layout, "onAttachedToWindow", new Class<?>[0]);
        XposedBridge.invoke(deferTree.footer, "onAttachedToWindow", new Class<?>[0]);
        check(deferTree.island.getChildCount() == beforeIslandChildren,
                "onAttachedToWindow defers state apply so parent child array is not mutated mid-attach");
        Handler.drain();
        check(deferTree.title.getElevation() == 4f,
                "deferred apply styles header cleanly after Handler.drain");

        // Detaching / hiding during onPreDraw defers separated layer removal instead of mutating parent synchronously.
        deferTree.layout.setVisibility(View.GONE);
        int countBeforePreDraw = deferTree.island.getChildCount();
        deferTree.layout.getViewTreeObserver().draw();
        check(deferTree.island.getChildCount() == countBeforePreDraw,
                "hidden layout preDraw defers layer removal instead of mutating parent synchronously");
        Handler.drain();
        stop(deferAct);

        // 6. Half-screen notification sheet: no extra status-bar topMargin, list padding clears header, no topEdge take-over.
        flags(true, false);
        SystemBarsCoordinator.forcedTop = 110;
        com.tencent.mm.ui.chatting.variants.ChattingMainUI sheetAct =
                new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        try {
            Tree sheetChat = tree(sheetAct, false, false);
            wrapInContent(sheetAct, sheetChat, 400, 1800);
            sheetChat.island.layout(0, 600, 400, 1800);
            sheetChat.layout.layout(0, 0, 400, 1200);
            sheetChat.title.layout(0, 8, 400, 68);
            root(sheetAct).attach();
            com.tencent.mm.ui.chatting.view.MMChattingListView messages =
                    new com.tencent.mm.ui.chatting.view.MMChattingListView(sheetAct);
            com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView list =
                    new com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView(sheetAct);
            list.setPadding(0, 10, 0, 0);
            messages.addView(list);
            sheetChat.layout.addView(messages);
            java.lang.reflect.Field edgesField = FloatingHeaderStyle.class.getDeclaredField("edges");
            int edgesBefore = edgesField.getInt(null);
            XposedBridge.constructed(sheetChat.layout);
            Handler.drain();
            check(edgesField.getInt(null) == edgesBefore,
                    "half-screen sheet skips window topEdge take-over");
            check(((ViewGroup.MarginLayoutParams) sheetChat.title.getLayoutParams()).topMargin == 8,
                    "half-screen sheet uses sheet-relative top margin without status bar height, got "
                            + ((ViewGroup.MarginLayoutParams) sheetChat.title.getLayoutParams()).topMargin);
            check(list.getPaddingTop() == 10 + 8 + 60,
                    "half-screen sheet list padding clears sheet header cleanly (10 + 8 + 60 = 78), got "
                            + list.getPaddingTop());
        } finally {
            SystemBarsCoordinator.forcedTop = 0;
            stop(sheetAct);
        }
    }

    /** Log budget is shared across the whole JVM run; reset it so this scenario can
     *  still observe its own entry diagnostics. */
    private static void resetEntryLogs() throws Exception {
        for (Class<?> type : new Class<?>[]{FloatingChatHeaderFeature.class, ChatToolbarFeature.class}) {
            java.lang.reflect.Field field = type.getDeclaredField("entryLogs");
            field.setAccessible(true);
            field.setInt(null, 0);
        }
    }

    private static void toolSettingsRoundtrip() {
        String[] initial = ChatToolbarFeature.toolNames();
        ChatToolbarFeature.moveTool(initial[1], -1);
        check(ChatToolbarFeature.toolNames()[0].equals(initial[1]), "settings reader follows saved tool order");
        ChatToolbarFeature.moveTool(initial[1], 1);
        check(ChatToolbarFeature.toolNames()[0].equals(initial[0]), "consecutive reorder is reflected immediately");
        for (String name : initial) ChatToolbarFeature.setToolEnabled(name, false);
        for (String name : initial) check(!ChatToolbarFeature.isToolEnabled(name), "last disabled tool stays disabled");
        ChatToolbarFeature.setToolEnabled(initial[0], true);
        check(ChatToolbarFeature.isToolEnabled(initial[0]) && !ChatToolbarFeature.isToolEnabled(initial[1]), "explicit empty selection can re-enable one tool");
        WexStore.INSTANCE.putString("chat_toolbar_order", "");
        WexStore.INSTANCE.putString("chat_toolbar_enabled_items", "");
        Handler.drain();
    }

    private static int hookCount(Class<?> owner, String name, Class<?>... types) {
        java.lang.reflect.Method method = null;
        for (Class<?> type = owner; type != null && method == null; type = type.getSuperclass()) {
            try { method = type.getDeclaredMethod(name, types); } catch (NoSuchMethodException ignored) { }
        }
        List<?> callbacks = method == null ? null : XposedBridge.hooks.get(method);
        return callbacks == null ? 0 : callbacks.size();
    }

    private static final class Tree {
        RelativeLayout island; ChattingUILayout layout; ChatFooter footer; LinearLayout input; ActionBarContainer title;
    }
    private static Tree tree(Activity activity,boolean withInput,boolean plainTitleParams) {
        Tree t=new Tree(); t.island=new RelativeLayout(activity);root(activity).addView(t.island);
        t.layout=new ChattingUILayout(activity);t.island.addView(t.layout);
        ChattingScrollLayout scroll=new ChattingScrollLayout(activity);t.layout.addView(scroll);
        t.footer=new ChatFooter(activity);scroll.addView(t.footer,margin(0,0,0,0));
        if(withInput){t.input=input(activity);t.footer.addView(t.input);}
        t.title=new ActionBarContainer(activity);t.island.addView(t.title,plainTitleParams?new ViewGroup.LayoutParams(-1,60):margin(2,3,4,5));
        return t;
    }
    private static LinearLayout input(Context activity) {LinearLayout host=new LinearLayout(activity);host.setOrientation(LinearLayout.VERTICAL);EditText editable=new EditText(activity);editable.setText("secret-chat-body");host.addView(editable);return host;}
    private static View findHeader(View layout,Activity activity)throws Exception {Method m=FloatingChatHeaderFeature.class.getDeclaredMethod("findHeader",View.class,Activity.class);m.setAccessible(true);return (View)m.invoke(null,layout,activity);}
    /** The separated decorator is the only child of SeparatedState.layer. */
    private static View decorationOf(Object state) throws Exception {
        java.lang.reflect.Field layerField = state.getClass().getDeclaredField("layer");
        layerField.setAccessible(true);
        Object layerValue = layerField.get(state);
        if (!(layerValue instanceof ViewGroup)) throw new AssertionError("state.layer missing");
        ViewGroup layer = (ViewGroup) layerValue;
        if (layer.getChildCount() != 1)
            throw new AssertionError("separated layer child count=" + layer.getChildCount());
        View decoration = layer.getChildAt(0);
        if (decoration.getLayerType() != View.LAYER_TYPE_NONE)
            throw new AssertionError("separated decoration must draw directly into the window canvas");
        return decoration;
    }
    private static int countToolbar(View root){int count=TOOLBAR.equals(root.getTag())?1:0;if(root instanceof ViewGroup)for(View v:((ViewGroup)root).children)count+=countToolbar(v);return count;}
    private static int chipCount(View footer){ViewGroup shell=(ViewGroup)footer.findViewWithTag(TOOLBAR);ViewGroup scroll=(ViewGroup)shell.getChildAt(0);return ((ViewGroup)scroll.getChildAt(0)).getChildCount();}

    private static void toolbarGlassTracksHorizontalScroll(View footer) throws Exception {
        ViewGroup shell = (ViewGroup) footer.findViewWithTag(TOOLBAR);
        android.widget.HorizontalScrollView scroll = (android.widget.HorizontalScrollView) shell.getChildAt(0);
        ViewGroup row = (ViewGroup) scroll.getChildAt(0);
        shell.layout(0, 0, 116, 42);
        scroll.layout(4, 0, 112, 38);
        row.layout(0, 0, row.getChildCount() * 56, 38);
        for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).layout(i * 56, 3, i * 56 + 50, 35);

        java.lang.reflect.Method draw = shell.getClass().getDeclaredMethod("dispatchDraw", android.graphics.Canvas.class);
        draw.setAccessible(true);
        android.graphics.Canvas initial = new android.graphics.Canvas();
        draw.invoke(shell, initial);
        check(initial.roundRects.size() == 2 && initial.roundRects.get(0).left == 4
                        && initial.roundRects.get(1).left == 60,
                "each visible shortcut draws one rounded surface at its button bounds");
        shell.setTranslationX(shell.getRootView().getWidth() - 50);
        android.graphics.Canvas entering = new android.graphics.Canvas();
        draw.invoke(shell, entering);
        check(entering.roundRects.size() == 2 && entering.roundRects.get(0).left == 4
                        && entering.roundRects.get(1).left == 60,
                "entry translation records the complete local toolbar for later display-list replay");
        shell.setTranslationX(0);
        int before = shell.invalidations;
        scroll.scrollTo(60, 0);
        android.graphics.Canvas shifted = new android.graphics.Canvas();
        draw.invoke(shell, shifted);
        check(shell.invalidations > before && shifted.roundRects.size() == 2
                        && shifted.roundRects.get(0).left == 0 && shifted.roundRects.get(1).left == 56,
                "scrolling redraws the visible chips at their new positions and skips offscreen chips");
        scroll.scrollTo(0, 0);
    }
    private static int callbackCount(){int count=0;for(List<?> list:XposedBridge.hooks.values())count+=list.size();return count;}
    private static ViewGroup root(Activity a){return (ViewGroup)a.getWindow().getDecorView();}
    private static ViewGroup.MarginLayoutParams margin(int l,int t,int r,int b){ViewGroup.MarginLayoutParams p=new ViewGroup.MarginLayoutParams(-1,-2);p.setMargins(l,t,r,b);return p;}
    private static void flags(boolean header,boolean toolbar){WexStore.INSTANCE.flags.put("floating_chat_header_enabled",header);WexStore.INSTANCE.flags.put("chat_toolbar_enabled",toolbar);FloatingChatHeaderFeature.refresh();ChatToolbarFeature.refresh();Handler.drain();}
    private static void discoveryRounds(){Handler.drain();for(int i=0;i<10;i++)Handler.tick();}
    private static void resume(Activity a)throws Throwable{XposedBridge.invoke(a,"onResume",new Class<?>[0]);}
    private static void stop(Activity a)throws Throwable{flags(false,false);XposedBridge.invoke(a,"onPause",new Class<?>[0]);root(a).detach();Handler.finish();}
    private static void check(boolean valid,String message){checks++;if(!valid)throw new AssertionError(message);}
}

