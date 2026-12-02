package dev.weliquid.feature;

import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

import com.tencent.mm.feature.avatar.AvatarDrawable;
import com.tencent.mm.feature.avatar.w;
import com.tencent.mm.plugin.gif.MMAnimateDrawable;
import com.tencent.mm.plugin.sns.ui.MaskImageView;
import com.tencent.mm.pluginsdk.ui.ProfileHdHeadImg;
import com.tencent.mm.pluginsdk.ui.c;
import com.tencent.mm.pluginsdk.ui.chat.ChatPhotoDrawable;
import com.tencent.mm.pluginsdk.ui.chat.UnrelatedStaticHelper;
import com.tencent.mm.pluginsdk.ui.u;
import com.tencent.mm.ui.chatting.view.AvatarImageView;
import com.tencent.mm.ui.chatting.view.ChattingAvatarImageView;
import com.tencent.mm.ui.conversation.ConversationListView;
import com.tencent.mm.ui.conversation.MvvmConversationAdapter;
import com.tencent.mm.ui.widget.imageview.WeImageView;

import dev.weliquid.WexStore;

public final class AvatarCornerChecks {
    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAIL: " + message);
        }
    }

    private static final ViewOutlineProvider ORIGINAL_OUTLINE = new ViewOutlineProvider() {
        @Override
        public void getOutline(android.view.View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 4f);
        }
    };

    private static ViewGroup makeConversationRow(float density, int top, ImageView avatar, Drawable avatarDrawable) {
        ViewGroup row = new ViewGroup();
        row.getResources().metrics.density = density;
        row.layout(0, top, Math.round(360 * density), top + Math.round(72 * density));

        avatar.layout(Math.round(16 * density), Math.round(12 * density),
                Math.round(64 * density), Math.round(60 * density));
        if (avatarDrawable != null) {
            avatar.setImageDrawable(avatarDrawable);
        }
        row.addView(avatar);

        // Unread red badge dot (10dp) next to avatar: must never be clipped.
        ImageView badgeDot = new ImageView();
        badgeDot.layout(Math.round(58 * density), Math.round(8 * density),
                Math.round(68 * density), Math.round(18 * density));
        badgeDot.setImageDrawable(new BitmapDrawable());
        row.addView(badgeDot);

        // Mute bell icon on right side (16dp): must never be clipped.
        ImageView muteIcon = new ImageView();
        muteIcon.layout(Math.round(320 * density), Math.round(38 * density),
                Math.round(336 * density), Math.round(54 * density));
        muteIcon.setImageDrawable(new BitmapDrawable());
        row.addView(muteIcon);
        return row;
    }

    public static void main(String[] args) throws Throwable {
        // Prepare DexKit target resolution doubles before init()
        HostTargetResolver.lazyMethods.add(custom.dexkit.ResolvedLazyDrawable.class.getDeclaredMethod("marker"));
        HostTargetResolver.attach2Methods.add(com.tencent.mm.pluginsdk.ui.a.class.getDeclaredMethod(
                "b", ImageView.class, String.class));
        HostTargetResolver.attach3Methods.add(com.tencent.mm.pluginsdk.ui.a.class.getDeclaredMethod(
                "b", ImageView.class, String.class, float.class));
        HostTargetResolver.attach3Methods.add(UnrelatedStaticHelper.class.getDeclaredMethod(
                "nope", ImageView.class, String.class, float.class));
        HostTargetResolver.featureAttach2Methods.add(w.class.getDeclaredMethod(
                "aa", ImageView.class, String.class));
        HostTargetResolver.featureAttach3Methods.add(w.class.getDeclaredMethod(
                "da", ImageView.class, String.class, float.class));
        HostTargetResolver.adapterGetViewMethods.add(MvvmConversationAdapter.class.getDeclaredMethod(
                "getView", int.class, View.class, ViewGroup.class));

        // 1. Disabled no-op + passive tracking
        WexStore.INSTANCE.putBool(AvatarCornerFeature.KEY_ENABLED, false);
        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "50");
        AvatarCornerFeature.init(AvatarCornerChecks.class.getClassLoader());
        Handler.drain();

        ImageView passiveIv = new ImageView();
        passiveIv.layout(0, 0, 100, 100);
        passiveIv.setOutlineProvider(ORIGINAL_OUTLINE);
        passiveIv.setClipToOutline(false);
        c passiveRoundDrawable = new c(0.1f);
        passiveIv.setImageDrawable(passiveRoundDrawable);

        check(passiveIv.getOutlineProvider() == ORIGINAL_OUTLINE,
                "disabled feature preserves original ViewOutlineProvider");
        check(!passiveIv.getClipToOutline(),
                "disabled feature does not enable clipToOutline");
        check(Float.compare(passiveRoundDrawable.ratio, 0.1f) == 0,
                "disabled feature does not mutate RoundAvatarDrawable ratio");

        // Now turn ON in Settings and refresh() -> passively tracked avatar updates immediately!
        WexStore.INSTANCE.putBool(AvatarCornerFeature.KEY_ENABLED, true);
        AvatarCornerFeature.refresh();
        Handler.drain();
        check(passiveIv.getOutlineProvider() == AvatarCornerFeature.avatarOutline(),
                "enabling feature applies outline immediately to passively tracked avatar view");
        check(passiveIv.getClipToOutline(),
                "enabling feature enables clipToOutline on passively tracked avatar view");
        check(Float.compare(passiveRoundDrawable.ratio, 0.5f) == 0,
                "enabling feature syncs RoundAvatarDrawable ratio to 0.5f");

        // 2. Positive classification (including LayerDrawable wrapping avatar drawable)
        check(AvatarCornerFeature.isAvatarDrawable(new u()), "matches top-level pluginsdk.ui LazyBitmapDrawable u");
        check(AvatarCornerFeature.isAvatarDrawable(new c()), "matches subclass RoundAvatarDrawable c extends u");
        check(AvatarCornerFeature.isAvatarDrawable(new DrawableWrapper(new u())), "matches DrawableWrapper wrapping u");
        check(AvatarCornerFeature.isAvatarDrawable(new LayerDrawable(new Drawable[]{new ColorDrawable(), new c(0.1f)})),
                "matches LayerDrawable wrapping RoundAvatarDrawable c");
        check(AvatarCornerFeature.isAvatarDrawable(new AvatarDrawable()), "matches feature.avatar.AvatarDrawable");
        check(AvatarCornerFeature.isAvatarDrawable(new custom.dexkit.ResolvedLazyDrawable()),
                "matches DexKit-resolved LazyBitmapDrawable class");
        check(AvatarCornerFeature.isAvatarViewClass(AvatarImageView.class), "matches AvatarImageView");
        check(AvatarCornerFeature.isAvatarViewClass(ChattingAvatarImageView.class), "matches ChattingAvatarImageView");
        check(AvatarCornerFeature.isAvatarViewClass(ProfileHdHeadImg.class), "matches ProfileHdHeadImg");

        // 3. Strict non-avatar rejection
        check(!AvatarCornerFeature.isAvatarDrawable(new BitmapDrawable()), "rejects plain BitmapDrawable");
        check(!AvatarCornerFeature.isAvatarDrawable(new ColorDrawable()), "rejects ColorDrawable");
        check(!AvatarCornerFeature.isAvatarDrawable(new MMAnimateDrawable()), "rejects MMAnimateDrawable");
        check(!AvatarCornerFeature.isAvatarDrawable(new ChatPhotoDrawable()), "rejects pluginsdk.ui.chat subpackage");
        check(!AvatarCornerFeature.isAvatarViewClass(MaskImageView.class), "rejects MaskImageView");
        check(!AvatarCornerFeature.isAvatarViewClass(WeImageView.class), "rejects WeImageView");
        check(!AvatarCornerFeature.isAvatarViewClass(ImageView.class), "rejects plain ImageView");

        MaskImageView snsPhoto = new MaskImageView();
        snsPhoto.layout(0, 0, 300, 300);
        snsPhoto.setImageDrawable(new ChatPhotoDrawable());
        check(snsPhoto.getOutlineProvider() == null && !snsPhoto.getClipToOutline(),
                "non-avatar photo inside MaskImageView stays completely untouched");

        // 4. Recycling guard
        ImageView recycledIv = new ImageView();
        recycledIv.layout(0, 0, 96, 96);
        recycledIv.setOutlineProvider(ORIGINAL_OUTLINE);
        recycledIv.setClipToOutline(false);
        recycledIv.setImageDrawable(new u());
        check(recycledIv.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && recycledIv.getClipToOutline(),
                "generic ImageView receives avatar outline when bound to avatar drawable");
        recycledIv.setImageDrawable(new ChatPhotoDrawable());
        check(recycledIv.getOutlineProvider() == ORIGINAL_OUTLINE && !recycledIv.getClipToOutline(),
                "recycled generic ImageView restores original outline when bound to non-avatar drawable");
        recycledIv.setImageDrawable(new u());
        recycledIv.setImageDrawable(null);
        check(recycledIv.getOutlineProvider() == ORIGINAL_OUTLINE && !recycledIv.getClipToOutline(),
                "recycled generic ImageView restores original outline when set to null");

        AvatarImageView dedicatedIv = new AvatarImageView();
        dedicatedIv.layout(0, 0, 100, 100);
        dedicatedIv.setImageDrawable(new u());
        dedicatedIv.setImageDrawable(null);
        check(dedicatedIv.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && dedicatedIv.getClipToOutline(),
                "dedicated AvatarImageView retains outline on placeholder null drawable");

        // 5. Outline geometry (0%, 25%, 50%, padding, 0x0)
        ImageView geomIv = new ImageView();
        geomIv.layout(0, 0, 100, 100);
        geomIv.setImageDrawable(new u());
        Outline outline = new Outline();

        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "0");
        AvatarCornerFeature.refresh(); Handler.drain();
        geomIv.getOutlineProvider().getOutline(geomIv, outline);
        check(!outline.empty && outline.left == 0 && outline.top == 0 && outline.right == 100 && outline.bottom == 100
                && Math.abs(outline.radius - 0f) < 0.001f, "0% produces sharp 0px corner radius");

        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "25");
        AvatarCornerFeature.refresh(); Handler.drain();
        geomIv.getOutlineProvider().getOutline(geomIv, outline);
        check(!outline.empty && Math.abs(outline.radius - 25f) < 0.001f, "25% produces 25px radius on 100x100");

        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "50");
        AvatarCornerFeature.refresh(); Handler.drain();
        geomIv.getOutlineProvider().getOutline(geomIv, outline);
        check(!outline.empty && Math.abs(outline.radius - 50f) < 0.001f, "50% produces 50px circle radius on 100x100");

        geomIv.setPadding(10, 5, 10, 15);
        geomIv.getOutlineProvider().getOutline(geomIv, outline);
        check(!outline.empty && outline.left == 10 && outline.top == 5 && outline.right == 90 && outline.bottom == 85
                && Math.abs(outline.radius - 40f) < 0.001f, "outline respects padding and scales to content box 80x80");

        geomIv.setPadding(0, 0, 0, 0);
        geomIv.layout(0, 0, 0, 0);
        geomIv.getOutlineProvider().getOutline(geomIv, outline);
        check(outline.empty, "0x0 view produces empty outline");

        // 6. RoundAvatarDrawable ratio sync & lossless restore on disable
        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "0");
        AvatarCornerFeature.refresh(); Handler.drain();
        c roundAtZero = new c(0.1f);
        ImageView zeroIv = new ImageView();
        zeroIv.layout(0, 0, 80, 80);
        zeroIv.setImageDrawable(roundAtZero);
        check(Math.abs(roundAtZero.ratio - 0.0001f) < 0.00001f,
                "0% syncs RoundAvatarDrawable ratio to 0.0001f so native 0.1f default rounds down cleanly");

        com.tencent.mm.pluginsdk.ui.MultiFloatAvatarDrawable multiFloat =
                new com.tencent.mm.pluginsdk.ui.MultiFloatAvatarDrawable();
        ImageView multiIv = new ImageView();
        multiIv.layout(0, 0, 80, 80);
        multiIv.setImageDrawable(multiFloat);
        check(Float.compare(multiFloat.a, 0.1f) == 0 && Float.compare(multiFloat.b, 0.2f) == 0,
                "ambiguous multi-float subclass is never guessed or mutated");
        check(multiIv.getOutlineProvider() == AvatarCornerFeature.avatarOutline(),
                "multi-float avatar still gets ViewOutlineProvider clipping");

        int prevInv = roundAtZero.invalidations;
        WexStore.INSTANCE.putBool(AvatarCornerFeature.KEY_ENABLED, false);
        AvatarCornerFeature.refresh(); Handler.drain();
        check(Float.compare(roundAtZero.ratio, 0.1f) == 0 && roundAtZero.invalidations > prevInv,
                "disabling restores original 0.1f ratio and invalidates drawable");
        check(passiveIv.getOutlineProvider() == ORIGINAL_OUTLINE && !passiveIv.getClipToOutline(),
                "disabling restores original ViewOutlineProvider and clipToOutline");

        // 7. DexKit attach helpers (2-arg & 3-arg pluginsdk.ui + feature.avatar instance methods)
        check(!dev.weliquid.xposed.XposedBridge.hooks.containsKey(
                UnrelatedStaticHelper.class.getDeclaredMethod("nope", ImageView.class, String.class, float.class)),
                "subpackage static helper is excluded from attach hooks");
        WexStore.INSTANCE.putBool(AvatarCornerFeature.KEY_ENABLED, true);
        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "35");
        AvatarCornerFeature.refresh(); Handler.drain();
        ImageView attachIv = new ImageView();
        attachIv.layout(0, 0, 120, 120);
        com.tencent.mm.pluginsdk.ui.a.b(attachIv, "wxid_test", 0.1f);
        check(Math.abs(com.tencent.mm.pluginsdk.ui.a.lastDeliveredRatio - 0.35f) < 0.001f,
                "attach helper before-hook rewrites 0.1f argument to 0.35f");
        check(attachIv.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && attachIv.getClipToOutline(),
                "attach helper after-hook tracks and clips ImageView");

        ImageView attach2Iv = new ImageView();
        attach2Iv.layout(0, 0, 120, 120);
        com.tencent.mm.pluginsdk.ui.a.b(attach2Iv, "wxid_2arg");
        check(attach2Iv.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && attach2Iv.getClipToOutline(),
                "2-arg pluginsdk.ui attach helper tracks and clips ImageView");

        w featureHelper = new w();
        ImageView featureIv2 = new ImageView();
        featureIv2.layout(0, 0, 120, 120);
        featureHelper.aa(featureIv2, "wxid_feat2");
        check(featureIv2.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && featureIv2.getClipToOutline(),
                "2-arg feature.avatar instance attach helper clips ImageView");

        ImageView featureIv3 = new ImageView();
        featureIv3.layout(0, 0, 120, 120);
        featureHelper.da(featureIv3, "wxid_feat3", 0.1f);
        check(Math.abs(w.lastFeatureRatio - 0.35f) < 0.001f
                        && featureIv3.getOutlineProvider() == AvatarCornerFeature.avatarOutline(),
                "3-arg feature.avatar instance attach helper rewrites ratio to 0.35f and clips ImageView");

        // 8. Rebinding an already-clipped avatar ImageView skips redundant invalidations
        int prevOutlines = attachIv.outlineInvalidations;
        int prevViewInv = attachIv.invalidations;
        attachIv.setImageDrawable(new u());
        check(attachIv.outlineInvalidations == prevOutlines && attachIv.invalidations == prevViewInv,
                "rebinding already-clipped avatar view does not trigger redundant outline/view invalidations");

        // 9. Home ConversationListView avatars (headers/footers excluded, plain BitmapDrawable clipped,
        // non-avatar row icons untouched, LayerDrawable ratio synced, scroll fast-path & disable restore)
        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "50");
        AvatarCornerFeature.refresh(); Handler.drain();

        ConversationListView homeList = new ConversationListView();
        Handler.drain();
        homeList.headerCount = 1;
        homeList.footerCount = 1;

        ImageView headerMiniIcon = new ImageView();
        ViewGroup headerView = makeConversationRow(2f, 0, headerMiniIcon, new BitmapDrawable());
        homeList.addView(headerView);

        ImageView row1Avatar = new ImageView();
        row1Avatar.setOutlineProvider(ORIGINAL_OUTLINE);
        row1Avatar.setClipToOutline(false);
        ViewGroup row1 = makeConversationRow(2f, 144, row1Avatar, new BitmapDrawable());
        homeList.addView(row1);

        c layerRoundDrawable = new c(0.1f);
        ImageView row2Avatar = new ImageView();
        ViewGroup row2 = makeConversationRow(2f, 288, row2Avatar,
                new LayerDrawable(new Drawable[]{new ColorDrawable(), layerRoundDrawable}));
        homeList.addView(row2);

        ImageView footerIcon = new ImageView();
        ViewGroup footerView = makeConversationRow(2f, 432, footerIcon, new BitmapDrawable());
        homeList.addView(footerView);

        homeList.onLayout(true, 0, 0, 720, 1200);
        Handler.drain();

        check(headerMiniIcon.getOutlineProvider() == null && !headerMiniIcon.getClipToOutline(),
                "ConversationListView header icons are never clipped");
        check(footerIcon.getOutlineProvider() == null && !footerIcon.getClipToOutline(),
                "ConversationListView footer icons are never clipped");
        check(row1Avatar.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && row1Avatar.getClipToOutline(),
                "home conversation row avatar with plain BitmapDrawable receives custom corner outline");
        check(row2Avatar.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && row2Avatar.getClipToOutline(),
                "home conversation row avatar with LayerDrawable receives custom corner outline");
        check(Float.compare(layerRoundDrawable.ratio, 0.5f) == 0,
                "LayerDrawable-wrapped RoundAvatarDrawable inside home row syncs ratio to 0.5f");

        ImageView row1BadgeDot = (ImageView) row1.getChildAt(1);
        ImageView row1MuteIcon = (ImageView) row1.getChildAt(2);
        check(row1BadgeDot.getOutlineProvider() == null && !row1BadgeDot.getClipToOutline(),
                "conversation row unread dot icon stays unclipped");
        check(row1MuteIcon.getOutlineProvider() == null && !row1MuteIcon.getClipToOutline(),
                "conversation row right-side mute icon stays unclipped");

        // Rebinding row1Avatar to another plain BitmapDrawable retains custom outline
        row1Avatar.setImageDrawable(new BitmapDrawable());
        check(row1Avatar.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && row1Avatar.getClipToOutline(),
                "home conversation row avatar retains outline across plain BitmapDrawable recycling");

        // Scroll fast-path with unchanged firstVisible/visibleCount causes zero redundant invalidations
        homeList.onScroll(homeList, 0, 4, 4);
        Handler.drain();
        int row1Outlines = row1Avatar.outlineInvalidations;
        int row1Inv = row1Avatar.invalidations;
        homeList.onScroll(homeList, 0, 4, 4);
        Handler.drain();
        check(row1Avatar.outlineInvalidations == row1Outlines && row1Avatar.invalidations == row1Inv,
                "unchanged scroll position hits fast-path with zero redundant invalidations");

        // Adapter getView on a new recycled row clips its plain-drawable avatar immediately
        ImageView row3Avatar = new ImageView();
        ViewGroup row3 = makeConversationRow(2f, 576, row3Avatar, new BitmapDrawable());
        MvvmConversationAdapter adapter = new MvvmConversationAdapter();
        adapter.getView(2, row3, homeList);
        Handler.drain();
        check(row3Avatar.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && row3Avatar.getClipToOutline(),
                "MvvmConversationAdapter.getView clips newly bound conversation row avatar");

        // Disabling restores home row outline, clipToOutline, and LayerDrawable ratio losslessly; re-enabling re-applies
        WexStore.INSTANCE.putBool(AvatarCornerFeature.KEY_ENABLED, false);
        AvatarCornerFeature.refresh(); Handler.drain();
        check(row1Avatar.getOutlineProvider() == ORIGINAL_OUTLINE && !row1Avatar.getClipToOutline(),
                "disabling restores original ViewOutlineProvider and clipToOutline on home row avatar");
        check(Float.compare(layerRoundDrawable.ratio, 0.1f) == 0,
                "disabling restores LayerDrawable-wrapped RoundAvatarDrawable ratio to 0.1f");

        WexStore.INSTANCE.putBool(AvatarCornerFeature.KEY_ENABLED, true);
        WexStore.INSTANCE.putString(AvatarCornerFeature.KEY_PERCENT, "15");
        AvatarCornerFeature.refresh(); Handler.drain();
        check(row1Avatar.getOutlineProvider() == AvatarCornerFeature.avatarOutline() && row1Avatar.getClipToOutline(),
                "re-enabling re-applies custom outline to home conversation row avatar");
        row1Avatar.getOutlineProvider().getOutline(row1Avatar, outline);
        check(!outline.empty && Math.abs(outline.radius - (96f * 0.15f)) < 0.01f,
                "updated 15% slider applies immediately to home conversation row avatar");
        check(Math.abs(layerRoundDrawable.ratio - 0.15f) < 0.001f,
                "updated 15% slider syncs LayerDrawable-wrapped RoundAvatarDrawable to 0.15f");

        System.out.println("GREEN AvatarCornerChecks: " + checks + " assertions passed");
    }
}
