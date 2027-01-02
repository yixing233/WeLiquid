package dev.weliquid.feature;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

import java.lang.ref.WeakReference;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.XposedHelpers;

final class MomentsLikes implements Application.ActivityLifecycleCallbacks {
    private static final String SNS = "com.tencent.mm.plugin.sns.ui.";
    private static final int ALBUM_PLAYED = 0x7e031032;
    private static final int LIKE_BUTTON = 0x7f09031c;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean confetti;
    private WeakReference<Activity> page = new WeakReference<>(null);
    private ValueAnimator animation;
    private boolean pendingLike;

    private MomentsLikes(boolean confetti) {
        this.confetti = confetti;
    }

    static void init(Context context, ClassLoader loader, boolean confetti) {
        if (!(context instanceof Application app)) return;
        MomentsLikes likes = new MomentsLikes(confetti);
        app.registerActivityLifecycleCallbacks(likes);
        try {
            likes.observeIncoming(loader);
        } catch (Throwable error) {
            XposedBridge.log("WeLiquid: 收赞动效不可用 " + error.getClass().getSimpleName());
        }
        XposedHelpers.findAndHookMethod("com.tencent.mm.plugin.sns.storage.SnsInfo", loader,
                "setLikeFlag", int.class, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (Looper.myLooper() != Looper.getMainLooper() || !Integer.valueOf(1).equals(param.args[0])
                        || XposedHelpers.getIntField(param.thisObject, "field_likeFlag") == 1) return;
                Activity activity = likes.page.get();
                if (activity != null) likes.play(activity, true);
            }
        });
    }

    private void observeIncoming(ClassLoader loader) {
        // Only accepted likes referring to the current user's own post count.
        Class<?> notices = XposedHelpers.findClass("com.tencent.mm.plugin.sns.model.c3", loader);
        Class<?> user = XposedHelpers.findClass("com.tencent.mm.plugin.sns.ui.widget.t2", loader);
        XposedHelpers.findAndHookMethod(notices, "O", "a65.o96", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!Boolean.TRUE.equals(param.getResult())) return;
                Object action = XposedHelpers.getObjectField(param.args[0], "f");
                Object post = XposedHelpers.getObjectField(param.args[0], "g");
                if (action == null || post == null || XposedHelpers.getIntField(action, "h") != 1) return;
                String author = (String) XposedHelpers.getObjectField(post, "d");
                if (author == null || author.equals(XposedHelpers.getObjectField(action, "d"))
                        || !Boolean.TRUE.equals(XposedHelpers.callStaticMethod(user, "l", author))) return;
                main.post(() -> {
                    pendingLike = true;
                    Activity activity = page.get();
                    if (activity != null) play(activity, false);
                });
            }
        });
    }

    @Override public void onActivityResumed(Activity activity) {
        String name = activity.getClass().getName();
        boolean album = name.equals(SNS + "SnsUserUI");
        if (!album && !name.equals(SNS + "SnsTimeLineUI") && !name.equals(SNS + "improve.ImproveSnsTimelineUI")
                && !name.equals(SNS + "SnsCommentDetailUI") && !name.equals(SNS + "SnsMsgUI")
                && !name.equals(SNS + "SnsGalleryUI")) return;
        page = new WeakReference<>(activity);
        View root = activity.getWindow().getDecorView();
        root.postDelayed(() -> {
            if (page.get() != activity) return;
            boolean firstVisit = album && root.getTag(ALBUM_PLAYED) == null && ownAlbum(activity);
            if (firstVisit || pendingLike) {
                if (play(activity, false) && firstVisit) root.setTag(ALBUM_PLAYED, true);
            }
        }, 320);
    }

    private static boolean ownAlbum(Activity activity) {
        String user = activity.getIntent().getStringExtra("sns_userName");
        if (user == null || user.isEmpty()) return false;
        if (user.equals(SelfProfile.wxid())) return true;
        try {
            return user.equals(XposedHelpers.getObjectField(activity, "i"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override public void onActivityPaused(Activity activity) {
        if (page.get() != activity) return;
        page.clear();
        if (animation != null) animation.cancel();
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
    @Override public void onActivityDestroyed(Activity activity) {}

    private boolean play(Activity activity, boolean tapped) {
        if (activity.isFinishing() || activity.isDestroyed() || !ValueAnimator.areAnimatorsEnabled()
                || !(activity.getWindow().getDecorView() instanceof ViewGroup decor)
                || !decor.isAttachedToWindow() || decor.getWidth() == 0 || decor.getHeight() == 0) return false;
        if (!tapped) pendingLike = false;
        if (animation != null) animation.cancel();
        float x = decor.getWidth() * 0.5f;
        float y = decor.getHeight() * (tapped ? 0.58f : 0.4f);
        View anchor = tapped ? decor.findViewById(LIKE_BUTTON) : null;
        Rect rect = new Rect();
        if (anchor != null && anchor.getGlobalVisibleRect(rect)) {
            x = rect.exactCenterX();
            y = rect.exactCenterY();
        }
        Burst burst = new Burst(activity, confetti);
        int half = Math.round(156 * burst.density);
        burst.layout((int) x - half, (int) y - half, (int) x + half, (int) y + half);
        decor.getOverlay().add(burst);
        animation = ValueAnimator.ofFloat(0, 1);
        animation.setDuration(960);
        animation.setInterpolator(new LinearInterpolator());
        animation.addUpdateListener(frame -> {
            burst.progress = frame.getAnimatedFraction();
            burst.invalidate();
        });
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator finished) {
                decor.getOverlay().remove(burst);
                animation = null;
            }
        });
        animation.start();
        return true;
    }

    private static final class Burst extends View {
        private static final int[] COLORS = { 0xffff5574, 0xffffbe45, 0xff6cd5a9, 0xff8ca3ff, 0xffff93bb };
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path heart = new Path();
        private final float density;
        private final boolean confetti;
        private float progress;

        Burst(Context context, boolean confetti) {
            super(context);
            density = getResources().getDisplayMetrics().density;
            this.confetti = confetti;
            heart.moveTo(0, 10);
            heart.cubicTo(-20, -3, -7, -15, 0, -6);
            heart.cubicTo(7, -15, 20, -3, 0, 10);
            heart.close();
        }

        @Override protected void onDraw(Canvas canvas) {
            canvas.translate(getWidth() / 2f, getHeight() / 2f);
            canvas.scale(density, density);
            float spread = 1 - (1 - progress) * (1 - progress);
            int alpha = Math.round(255 * Math.min(1f, (1 - progress) * 2.5f));
            paint.setColor(0xffff4269);
            paint.setAlpha(alpha);
            canvas.save();
            canvas.translate(0, -60 * spread);
            float size = Math.min(1.65f, 0.35f + progress * 10) * (1 - progress * 0.4f);
            canvas.scale(size, size);
            canvas.drawPath(heart, paint);
            canvas.restore();
            for (int i = 0; i < (confetti ? 30 : 6); i++) {
                double angle = i * 2.4;
                float radius = (i < 6 ? 68 : 85 + i % 5 * 10) * spread;
                canvas.save();
                canvas.translate((float) Math.cos(angle) * radius,
                        (float) Math.sin(angle) * radius - 46 * spread + 62 * progress * progress);
                if (i < 6) {
                    canvas.scale(0.55f, 0.55f);
                    canvas.drawPath(heart, paint);
                } else {
                    paint.setColor(COLORS[i % COLORS.length]);
                    paint.setAlpha(alpha);
                    canvas.rotate(37 * i + 380 * progress);
                    canvas.drawRoundRect(-2, -5, 2, 5, 1, 1, paint);
                }
                canvas.restore();
            }
        }
    }
}
