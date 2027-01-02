package dev.weliquid.feature;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.regex.Pattern;

/** File receipts have a native summary. LiteApp previews paint their own Flutter actions. */
final class AttachmentPageStyle implements ViewTreeObserver.OnGlobalLayoutListener, ViewTreeObserver.OnPreDrawListener {
    private final View scope;
    private final boolean litePreview;
    private ViewTreeObserver observer;
    private ViewGroup summary;
    private TextView styledName;
    private Drawable originalNameBackground, nameFeedback;
    private View body;
    private int originalBottom, writtenBottom;
    private final Surface surface = new Surface();
    private final PackageAction packageAction = new PackageAction();
    private final FileIcon.Binding fileIcon = new FileIcon.Binding();
    private static final int[] ACTION_IDS = {0x7f091a70, 0x7f091a74, 0x7f091a88, 0x7f091a89};
    private final GlassAction[] actions = new GlassAction[ACTION_IDS.length];

    AttachmentPageStyle(View scope, boolean litePreview) {
        this.scope = scope;
        this.litePreview = litePreview;
    }

    static boolean isLitePreview(Activity activity) {
        String name = activity.getClass().getName();
        if (!name.equals("com.tencent.mm.plugin.lite.ui.WxaLiteAppLiteUI")
                && !name.equals("com.tencent.liteapp.ui.WxaLiteAppUI")
                && !name.equals("com.tencent.mm.plugin.lite.ui.WxaLiteAppIsolateTaskUI")) return false;
        Intent intent = activity.getIntent();
        if (intent == null || !"wxalite1bb2f5d7cc00eda04a5fa173bf6643b8".equals(intent.getStringExtra("LiteAppId")))
            return false;
        String page = intent.getStringExtra("page");
        return "pages/archiveLocal".equals(page) || "pages/markdown".equals(page);
    }

    void setEnabled(boolean enabled) {
        if (!enabled) {
            if (observer != null && observer.isAlive()) {
                observer.removeOnGlobalLayoutListener(this);
                observer.removeOnPreDrawListener(this);
            }
            observer = null;
            restore();
            return;
        }
        if (observer == null || !observer.isAlive()) {
            observer = scope.getViewTreeObserver();
            observer.addOnGlobalLayoutListener(this);
            if (!litePreview) {
                observer.addOnPreDrawListener(this);
                scope.invalidate();
            }
        }
        onGlobalLayout();
    }

    @Override public boolean onPreDraw() {
        // A completed download can switch WeButton state after the last layout.
        if (observer == null || !scope.isShown()) return true;
        if (body == null || !body.isShown() || !body.isAttachedToWindow()) {
            onGlobalLayout();
            if (body != null) return true;
        }
        if (observer != null) syncActions(SettingsTheme.isDark(scope.getContext()));
        return true;
    }

    private void syncActions(boolean dark) {
        for (int i = 0; i < actions.length; i++) {
            View button = (body == null ? scope : body).findViewById(ACTION_IDS[i]);
            actions[i] = GlassAction.sync(actions[i], button instanceof TextView ? button : null, dark);
        }
    }

    @Override public void onGlobalLayout() {
        if (observer == null || !scope.isShown() || !scope.isAttachedToWindow() || scope.getWidth() <= 0) return;
        try {
            float d = scope.getResources().getDisplayMetrics().density;
            boolean dark = SettingsTheme.isDark(scope.getContext());
            if (litePreview) {
                // The LiteApp's 44dp action row is drawn into a single surface. An overlay
                // drawable leaves its glyphs, pointer routing and accessibility tree intact.
                if (body != null && !body.isAttachedToWindow()) restore();
                if (body == null) {
                    body = scope.findViewById(android.R.id.content);
                    if (body == null) body = scope;
                    body.getOverlay().add(surface);
                }
                int top = SystemBarsCoordinator.bars(scope).top
                        + NavigationBottomSpace.layoutTop(scope) - NavigationBottomSpace.layoutTop(body);
                surface.actions(body.getWidth(), Math.max(0, top), d, dark);
                return;
            }
            if (summary != null && (!summary.isShown() || !summary.isAttachedToWindow()
                    || summary.getParent() != body || summary.getChildCount() != 3)) restore();
            if (summary == null) {
                summary = findSummary(scope);
                if (summary == null) return;
                body = (View) summary.getParent();
                originalBottom = writtenBottom = body.getPaddingBottom();
                if (summary.getBackground() == null) summary.setBackground(surface);
            }
            if (!body.isShown() || body.getHeight() <= 0) return;
            TextView name = (TextView) summary.getChildAt(1);
            CharSequence filename = name.getText();
            fileIcon.syncReceipt((ImageView) summary.getChildAt(0), filename == null ? null : filename.toString());
            syncNameBackground(summary.getBackground() == surface ? name : null, d);
            packageAction.sync((ViewGroup) body, name);
            syncActions(dark);
            if (body.getPaddingBottom() != writtenBottom) originalBottom = body.getPaddingBottom();
            View root = body.getRootView();
            WindowInsets insets = root.getRootWindowInsets();
            if (insets != null) {
                int nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                int extra = NavigationBottomSpace.remaining(NavigationBottomSpace.layoutTop(root) + root.getHeight(),
                        NavigationBottomSpace.layoutTop(body) + body.getHeight(), originalBottom,
                        nav + Math.round(8f * d));
                setBottom(originalBottom + extra);
            }
            if (summary.getBackground() == surface) surface.summary(summary, d, dark);
        } catch (RuntimeException ignored) {
            setEnabled(false);
        }
    }

    // Both download states start with the same icon/name/size column followed by status
    // and action siblings. Only the visible state participates, regardless of host IDs.
    private static ViewGroup findSummary(View view) {
        if (!(view instanceof ViewGroup) || view.getVisibility() != View.VISIBLE) return null;
        ViewGroup group = (ViewGroup) view;
        if (group instanceof LinearLayout && ((LinearLayout) group).getOrientation() == LinearLayout.VERTICAL
                && group.getChildCount() >= 2 && group.getChildAt(0) instanceof LinearLayout) {
            LinearLayout info = (LinearLayout) group.getChildAt(0);
            if (info.getVisibility() == View.VISIBLE && info.getOrientation() == LinearLayout.VERTICAL
                    && info.getChildCount() == 3 && info.getChildAt(0) instanceof ImageView
                    && info.getChildAt(1) instanceof TextView && info.getChildAt(2) instanceof TextView) return info;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            ViewGroup match = findSummary(group.getChildAt(i));
            if (match != null) return match;
        }
        return null;
    }

    // WeChat's filename selector paints an opaque page-colored rectangle even at rest.
    private void syncNameBackground(TextView name, float density) {
        if (styledName == name && (name == null || name.getBackground() == nameFeedback)) return;
        if (styledName != null && styledName.getBackground() == nameFeedback) {
            styledName.setBackground(originalNameBackground);
        }
        styledName = null;
        originalNameBackground = nameFeedback = null;
        if (name == null) return;
        Drawable background = name.getBackground();
        if (!(background instanceof StateListDrawable) && !(background instanceof ColorDrawable)) return;
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0x26808080);
        pressed.setCornerRadius(8f * density);
        StateListDrawable feedback = new StateListDrawable();
        feedback.addState(new int[]{android.R.attr.state_pressed}, pressed);
        feedback.addState(new int[0], new ColorDrawable(0));
        styledName = name;
        originalNameBackground = background;
        nameFeedback = feedback;
        name.setBackground(feedback);
    }

    private void setBottom(int bottom) {
        writtenBottom = bottom;
        if (body.getPaddingBottom() != bottom) {
            body.setPadding(body.getPaddingLeft(), body.getPaddingTop(), body.getPaddingRight(), bottom);
        }
    }

    private void restore() {
        for (int i = 0; i < actions.length; i++) {
            if (actions[i] != null) actions[i].restore();
            actions[i] = null;
        }
        fileIcon.restore();
        syncNameBackground(null, 0f);
        packageAction.restore();
        if (body != null) {
            if (litePreview) {
                body.getOverlay().remove(surface);
                surface.release();
            }
            else if (body.getPaddingBottom() == writtenBottom) setBottom(originalBottom);
        }
        if (summary != null && summary.getBackground() == surface) summary.setBackground(null);
        summary = null;
        body = null;
    }

    /** Only expose WeChat's already wired action on a completed package receipt. */
    private static final class PackageAction {
        private static final Pattern PACKAGE = Pattern.compile("(?i)\\.apk(?:\\.[0-9]+)?\\z");
        private static final String NOTICE = "安装未知来源的应用可能会造成你的个人隐私泄漏，或者影响财产安全。";
        private static final String SHORT_NOTICE = "未知来源应用";
        private TextView notice;
        private CharSequence original;
        private Button open;
        private int originalVisibility;

        void sync(ViewGroup column, TextView filename) {
            if (!receivedPackage(column, filename)) {
                restore();
                return;
            }
            TextView next = (TextView) column.getChildAt(2);
            Button action = null;
            for (int i = 3; i < column.getChildCount(); i++) {
                View child = column.getChildAt(i);
                if (child instanceof Button && "用其他应用打开".contentEquals(((Button) child).getText())) {
                    action = (Button) child;
                    break;
                }
                // Progress, unavailable-file messages and other opening options precede this button.
                if (child.getVisibility() == View.VISIBLE) break;
            }
            if (action == null || !action.isEnabled() || !action.isClickable() || !action.hasOnClickListeners()) {
                restore();
                return;
            }
            if (notice != next || open != action) {
                restore();
                notice = next;
                original = next.getText();
                open = action;
                originalVisibility = action.getVisibility();
            }
            if (!SHORT_NOTICE.contentEquals(notice.getText())) notice.setText(SHORT_NOTICE);
            if (open.getVisibility() != View.VISIBLE) open.setVisibility(View.VISIBLE);
        }

        private boolean receivedPackage(ViewGroup column, TextView filename) {
            if (column.getChildCount() < 4 || !(column.getChildAt(1) instanceof TextView)
                    || !(column.getChildAt(2) instanceof TextView)) return false;
            TextView status = (TextView) column.getChildAt(1);
            TextView warning = (TextView) column.getChildAt(2);
            if (!status.isShown() || !warning.isShown() || !"已接收".contentEquals(status.getText())) return false;
            if (!NOTICE.contentEquals(warning.getText())
                    && !(notice == warning && SHORT_NOTICE.contentEquals(warning.getText()))) return false;
            return PACKAGE.matcher(filename.getText()).find();
        }

        void restore() {
            if (notice != null && SHORT_NOTICE.contentEquals(notice.getText())) notice.setText(original);
            if (open != null && originalVisibility != View.VISIBLE && open.getVisibility() == View.VISIBLE
                    && "用其他应用打开".contentEquals(open.getText())) open.setVisibility(originalVisibility);
            notice = null;
            original = null;
            open = null;
        }
    }

    private static final class Surface extends Drawable {
        private final RectF first = new RectF(), second = new RectF();
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float radius;
        private boolean actions;
        private ProgressiveTopBlur band;
        private float density;
        private boolean night;

        Surface() { edge.setStyle(Paint.Style.STROKE); }

        void summary(ViewGroup group, float d, boolean dark) {
            View icon = group.getChildAt(0);
            View last = group.getChildAt(2).getVisibility() == View.VISIBLE ? group.getChildAt(2) : group.getChildAt(1);
            float inset = 16f * d;
            update(inset, Math.max(0, icon.getTop() - 24f * d), group.getWidth() - inset,
                    Math.min(group.getHeight(), last.getBottom() + 24f * d), 24f * d, d, dark);
        }

        void actions(int width, int top, float d, boolean dark) {
            actions = true;
            density = d;
            night = dark;
            boolean gradient = NativeTopBarCards.previewGradient();
            if (gradient && band == null) band = new ProgressiveTopBlur();
            if (!gradient) release();
            int height = Math.round((top + 44f * d) * (gradient ? ProgressiveTopBlur.HEIGHT_FACTOR : 1f));
            float r = 18f * d, y = top + 22f * d;
            float left = 22f * d, right = width - 28f * d;
            if (getBounds().right != width || getBounds().bottom != height
                    || second.left != right - r || second.top != y - r) {
                setBounds(0, 0, width, height);
                second.set(right - r, y - r, right + r, y + r);
                invalidateSelf();
            }
            update(left - r, y - r, left + r, y + r, r, d, dark);
        }

        private void update(float l, float t, float r, float b, float corner, float d, boolean dark) {
            int color = dark ? 0x15FFFFFF : 0x0B243650;
            if (first.left == l && first.top == t && first.right == r && first.bottom == b
                    && radius == corner && fill.getColor() == color) return;
            first.set(l, t, r, b);
            radius = corner;
            fill.setColor(color);
            edge.setColor(dark ? 0x22FFFFFF : 0x10243650);
            edge.setStrokeWidth(Math.max(1f, d * 0.5f));
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            // The Flutter glyphs are below this overlay. Use tint only and keep them legible.
            if (band != null) band.draw(canvas, null, getBounds().right, 0, getBounds().bottom, density, night, .35f);
            drawCard(canvas, first);
            if (actions) drawCard(canvas, second);
        }

        void release() {
            if (band != null) band.release();
            band = null;
        }

        private void drawCard(Canvas canvas, RectF rect) {
            if (rect.width() <= 0 || rect.height() <= 0) return;
            canvas.drawRoundRect(rect, radius, radius, fill);
            canvas.drawRoundRect(rect, radius, radius, edge);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
