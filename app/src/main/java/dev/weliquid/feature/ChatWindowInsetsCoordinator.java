package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

import java.util.WeakHashMap;

/** Directional ownership for chat edge-to-edge; top and bottom features can be toggled independently. */
final class ChatWindowInsetsCoordinator {
    static final int TOP = 1, BOTTOM = 2;
    private static final int LAYOUT_FLAGS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
    private static final WeakHashMap<Window, State> STATES = new WeakHashMap<>();

    private ChatWindowInsetsCoordinator() { }

    @SuppressWarnings("deprecation")
    static synchronized Window acquire(Activity activity, int owner) {
        if (activity == null || activity.getWindow() == null) return null;
        Window window = activity.getWindow();
        State state = STATES.get(window);
        if (state == null) { state = new State(window, activity); STATES.put(window, state); }
        boolean newTop = (owner & TOP) != 0 && (state.owners & TOP) == 0;
        state.owners |= owner;
        window.setDecorFitsSystemWindows(false);
        state.lastLayout = window.getDecorView().getSystemUiVisibility() & LAYOUT_FLAGS;
        WindowInsetsController controller = window.getInsetsController();
        if ((owner & TOP) != 0) {
            View decor = window.getDecorView();
            if (newTop) {
                state.statusColor = window.getStatusBarColor();
                state.appearance = controller == null ? 0 : controller.getSystemBarsAppearance();
                state.statusLegacy = decor.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            window.setStatusBarColor(Color.TRANSPARENT);
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            int desired = SettingsTheme.isDark(activity) ? 0 : mask;
            state.lastAppearance = desired;
            state.lastStatusLegacy = desired == 0 ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            int flags = decor.getSystemUiVisibility();
            if ((flags & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != state.lastStatusLegacy) {
                decor.setSystemUiVisibility((flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) | state.lastStatusLegacy);
            }
            if (controller != null && (controller.getSystemBarsAppearance() & mask) != desired) {
                controller.setSystemBarsAppearance(desired, mask);
            }
        }
        if ((owner & BOTTOM) != 0) {
            SystemBarsCoordinator.refreshBottom(window, activity);
        }
        window.getDecorView().requestApplyInsets();
        return window;
    }

    static synchronized boolean isTopOwned(Window window) {
        State state = STATES.get(window);
        return state != null && (state.owners & TOP) != 0;
    }

    static synchronized boolean isBottomOwned(Window window) {
        State state = STATES.get(window);
        return state != null && (state.owners & BOTTOM) != 0;
    }

    /** User-requested (2026-11-15): once the floating card owns the bottom, the
     * gesture-pill area stays transparent under gesture navigation with no IME.
     * Content extension is handled separately; an uncovered strip shows the
     * window background rather than an opaque page-color bar. */
    static boolean shouldExposeBottom(Window window) {
        if (!isBottomOwned(window)) return false;
        View decor = window.getDecorView();
        WindowInsets insets = decor == null ? null : decor.getRootWindowInsets();
        if (insets == null) return false;
        if (insets.getInsets(WindowInsets.Type.ime()).bottom > 0) return false;
        return insets.getInsets(WindowInsets.Type.tappableElement()).bottom <= 0;
    }

    /** The host may re-fit its window between applies; ownership must re-assert edge-to-edge. */
    static synchronized void reassertBottom(Activity activity) {
        if (activity == null) return;
        Window window = activity.getWindow();
        if (window == null || !isBottomOwned(window)) return;
        View decor = window.getDecorView();
        State snapshot = STATES.get(window);
        if (decor.isInLayout()) {
            if (!snapshot.reassertQueued) {
                snapshot.reassertQueued = true;
                decor.post(() -> {
                    snapshot.reassertQueued = false;
                    if (STATES.get(window) == snapshot && !isTearingDown(snapshot)) reassertBottom(activity);
                });
            }
            return;
        }
        window.setDecorFitsSystemWindows(false);
        State state = STATES.get(window);
        state.lastLayout = window.getDecorView().getSystemUiVisibility() & LAYOUT_FLAGS;
        window.getDecorView().requestApplyInsets();
    }

    /** True only when the host re-fitted the window since the last bottom apply. */
    static synchronized boolean needsBottomReassert(Activity activity) {
        if (activity == null) return false;
        Window window = activity.getWindow();
        if (window == null || !isBottomOwned(window)) return false;
        State state = STATES.get(window);
        if (state == null) return false;
        return (window.getDecorView().getSystemUiVisibility() & LAYOUT_FLAGS) != state.lastLayout;
    }

    private static boolean isTearingDown(State state) {
        Activity activity = state == null ? null : state.activity.get();
        return activity != null && (activity.isFinishing() || activity.isDestroyed());
    }

    static synchronized void release(Window window, int owner) {
        release(window, owner, false);
    }

    static synchronized void release(final Window window, final int owner, boolean detaching) {
        if (window == null) return;
        final State state = STATES.get(window);
        if (state == null || (state.owners & owner) == 0) return;
        final boolean releaseTop = (owner & TOP) != 0 && (state.owners & TOP) != 0;
        final boolean releaseBottom = (owner & BOTTOM) != 0 && (state.owners & BOTTOM) != 0;
        state.owners &= ~owner;
        final boolean releaseLayout = state.owners == 0;
        if (releaseLayout) STATES.remove(window);
        View decor = window.getDecorView();
        if (isTearingDown(state) || (detaching && (decor == null || !decor.isAttachedToWindow()))) {
            if (releaseBottom) SystemBarsCoordinator.detach(window);
            return;
        }
        if (detaching || decor != null && decor.isInLayout()) {
            decor.post(() -> finishRelease(window, state, releaseTop, releaseBottom, releaseLayout));
            return;
        }
        applyRelease(window, state, releaseTop, releaseBottom, releaseLayout);
    }

    private static synchronized void finishRelease(Window window, State snapshot,
                                                   boolean releaseTop, boolean releaseBottom, boolean releaseLayout) {
        if (window == null) return;
        View decor = window.getDecorView();
        if (isTearingDown(snapshot) || decor == null || !decor.isAttachedToWindow()) {
            if (releaseBottom && !isBottomOwned(window)) SystemBarsCoordinator.detach(window);
            return;
        }
        boolean doTop = releaseTop && !isTopOwned(window);
        boolean doBottom = releaseBottom && !isBottomOwned(window);
        boolean doLayout = releaseLayout && STATES.get(window) == null;
        if (!doTop && !doBottom && !doLayout) return;
        applyRelease(window, snapshot, doTop, doBottom, doLayout);
    }

    @SuppressWarnings("deprecation")
    private static void applyRelease(Window window, State state,
                                     boolean releaseTop, boolean releaseBottom, boolean releaseLayout) {
        WindowInsetsController controller = window.getInsetsController();
        int statusMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
        int currentStatus = controller == null ? 0 : controller.getSystemBarsAppearance() & statusMask;
        int restoredStatus = currentStatus == state.lastAppearance ? state.appearance & statusMask : currentStatus;
        Activity activity = state.activity.get();
        boolean folded = HomeWallpaperFeature.isFolded(activity);
        if (releaseTop) {
            // A deferred release can run after LauncherUI has already drawn its transparent header.
            if (!(folded && (HomeWallpaperFeature.isEnabled() || GlobalBackgroundFeature.isEnabled()
                    && GlobalBackgroundFeature.transparentStatusBar()))
                    && !HomeTopBarCards.resumeStatusStrip(activity, window) && window.getStatusBarColor() == Color.TRANSPARENT)
                window.setStatusBarColor(state.statusColor);
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            int currentAppearance = controller == null ? 0 : controller.getSystemBarsAppearance() & mask;
            int restoredAppearance = currentAppearance == state.lastAppearance ? state.appearance & mask : currentAppearance;
            if ((flags & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) == state.lastStatusLegacy) {
                decor.setSystemUiVisibility((flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) | state.statusLegacy);
            }
            // A legacy write may synchronously change the controller. Decide ownership before it.
            if (controller != null && (controller.getSystemBarsAppearance() & mask) != restoredAppearance) {
                controller.setSystemBarsAppearance(restoredAppearance, mask);
            }
        }
        if (releaseBottom && !folded) SystemBarsCoordinator.restore(window);
        if (releaseLayout) {
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if ((flags & LAYOUT_FLAGS) == state.lastLayout) {
                boolean originallyFit = (state.systemUiVisibility & LAYOUT_FLAGS) == 0;
                window.setDecorFitsSystemWindows(originallyFit);
                // setDecorFits changes only layout ownership; never replay stale host glyph/other flags.
                decor.setSystemUiVisibility((flags & ~LAYOUT_FLAGS) | (state.systemUiVisibility & LAYOUT_FLAGS));
                decor.requestApplyInsets();
            }
        }
        // The final layout-only legacy call can also update the controller synchronously.
        int finalStatus = releaseTop ? restoredStatus : currentStatus;
        if (controller != null && (controller.getSystemBarsAppearance() & statusMask) != finalStatus) {
            controller.setSystemBarsAppearance(finalStatus, statusMask);
        }
        if (folded && releaseBottom) {
            // Return directly to the list's navigation styling, without replaying the pre-chat strip.
            SystemBarsCoordinator.refreshFoldedBottom(window, activity);
        }
        if (releaseTop || folded && releaseBottom) SystemBarsCoordinator.refreshHome(activity);
    }

    private static final class State {
        final int systemUiVisibility;
        final java.lang.ref.WeakReference<Activity> activity;
        int statusColor, appearance, statusLegacy, lastAppearance, lastStatusLegacy, lastLayout;
        int owners;
        boolean reassertQueued;

        @SuppressWarnings("deprecation")
        State(Window window, Activity activity) {
            this.activity = new java.lang.ref.WeakReference<>(activity);
            systemUiVisibility = window.getDecorView().getSystemUiVisibility();
        }
    }
}
