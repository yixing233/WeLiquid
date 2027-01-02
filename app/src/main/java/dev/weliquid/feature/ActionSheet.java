package dev.weliquid.feature;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;

/** Native menus and confirmation dialogs. */
final class ActionSheet {
    private static final int HOST_ACTION_PANEL = 0x7f090a60;
    private final FrameLayout content;
    private TextView cancel, positive, prompt, service, scope, pin, forward, share;
    private TextView sendToFriend, mediaAction;
    private TextView riskTitle, riskMessage, receive;
    private TextView pasteTitle, pasteSummary, send;
    private ViewGroup openWithList;
    private int labels;
    private boolean shortPrompt;
    private final java.util.ArrayList<TextView> rows = new java.util.ArrayList<>();

    private ActionSheet(FrameLayout content) { this.content = content; }

    static void prepare(Window window, View decor) {
        ActionSheet sheet = match(decor);
        if (sheet != null && (sheet.openWithList != null || sheet.pasteTitle != null)) {
            InteractionGlass.prepareWindow(window, decor, false);
            return;
        }
        if (sheet != null && sheet.forward == null && ((sheet.prompt != null && !sheet.shortPrompt) || sheet.service != null || sheet.scope != null))
            InteractionGlass.prepareWindow(window, decor);
    }

    static ActionSheet match(View decor) {
        if (!(decor.findViewById(android.R.id.content) instanceof FrameLayout root)) return null;
        ActionSheet sheet = new ActionSheet(root);
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int n = 0; !queue.isEmpty() && n < 360; n++) {
            View v = queue.removeFirst();
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v instanceof EditText) return null;
            if (InteractionGlass.menus && v instanceof ViewGroup list
                    && v.getClass().getName().equals("com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView")) {
                View panel = root.findViewById(HOST_ACTION_PANEL);
                View header = panel == null ? null : panel.findViewById(0x7f090a66);
                if (header != null && header.findViewById(0x7f09696c) instanceof TextView
                        && header.findViewById(0x7f093d99) != null && contains(panel.findViewById(0x7f090a59), list)) {
                    sheet.openWithList = list;
                    return sheet;
                }
            }
            if (v instanceof TextView t && t.getText() != null) {
                String s = t.getText().toString().trim();
                if (!s.isEmpty()) { sheet.labels++; sheet.rows.add(t); }
                switch (s) {
                    case "取消" -> sheet.cancel = t;
                    case "接收" -> sheet.receive = t;
                    case "发送到当前聊天" -> sheet.pasteTitle = t;
                    case "发送" -> sheet.send = t;
                    case "安全风险提示" -> sheet.riskTitle = t;
                    case "确定", "删除", "确认删除", "确定删除" -> sheet.positive = t;
                    case "确认删除？", "确认删除?" -> { sheet.prompt = t; sheet.shortPrompt = true; }
                    case "转发给" -> sheet.forward = t;
                    case "转发给朋友" -> sheet.share = t;
                    case "发送给朋友" -> sheet.sendToFriend = t;
                    case "保存图片", "保存视频", "此聊天中的图片视频", "定位到聊天位置" -> sheet.mediaAction = t;
                    case "服务管理" -> sheet.service = t;
                    case "置顶", "取消置顶" -> sheet.pin = t;
                    case "修改可见范围" -> sheet.scope = t;
                    default -> {
                        if (s.startsWith("下载及安装未知来源的应用")) sheet.riskMessage = t;
                        if (s.length() < 40 && s.contains("删除") && s.contains("消息")
                                && s.replace(" ", "").matches("(是否要?|确定要?|确认要?)?删除(该条|这条|此条|该|此|本条)消息[？?。]?")) sheet.prompt = t;
                    }
                }
            }
            if (v instanceof ViewGroup group)
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
        }
        if (sheet.cancel == null) return null;
        if (sheet.pasteTitle != null) {
            if ((!InteractionGlass.menus && !InteractionGlass.forwarding) || sheet.send == null || sheet.labels != 4)
                return null;
            for (TextView row : sheet.rows) {
                if (row != sheet.pasteTitle && row != sheet.cancel && row != sheet.send) sheet.pasteSummary = row;
            }
            return sheet.pasteSummary == null ? null : sheet;
        }
        // Never anchor a file warning to the last touch or draw menu dividers over its buttons.
        if (sheet.riskTitle != null || sheet.riskMessage != null) {
            return InteractionGlass.menus && sheet.labels == 4 && sheet.riskTitle != null
                    && sheet.riskMessage != null && sheet.receive != null ? sheet : null;
        }
        // The receiver strip may be empty or still loading when the media sheet opens.
        if (sheet.sendToFriend != null && (sheet.forward != null || sheet.mediaAction != null)) {
            sheet.share = sheet.sendToFriend;
            if (sheet.forward == null) sheet.forward = sheet.mediaAction;
        }
        // A forward sheet can also contain 删除, 置顶 and 修改可见范围.
        if (sheet.forward != null || sheet.share != null)
            return InteractionGlass.forwarding && sheet.forward != null && sheet.share != null ? sheet : null;
        if (sheet.prompt != null) return InteractionGlass.deletion && sheet.positive != null ? sheet : null;
        return InteractionGlass.menus && sheet.labels >= 2 && sheet.labels <= 16 ? sheet : null;
    }

    boolean install(Dialog dialog, Window host) {
        View source = host.getDecorView();
        if (forward == null && shortPrompt && (labels != 3 || !"删除".equals(positive.getText().toString().trim())
                || !MessageMenuCard.isChatAnchor(source))) return false;
        Window window = dialog.getWindow();
        if (window == null || source.getRootView() == content.getRootView()) return false;
        View decor = window.getDecorView();
        if (openWithList != null) return installOpenWith(window, host);
        if (pasteTitle != null) return pasteConfirmation(dialog, window, host);
        if (riskTitle != null) return fileWarning(window, host);
        if (forward != null) return installForward(window, host);
        if (prompt != null) return confirmation(dialog, window, host);
        if (service == null && (pin == null || scope == null)
                && ((window.getAttributes().gravity & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.BOTTOM
                || decor.getHeight() < source.getHeight() * .85f)) return false;
        View row = service != null ? service : scope != null ? scope : cancel;
        View body = row;
        while (body.getParent() instanceof View parent && parent != content
                && parent.getHeight() < source.getHeight() * .8f) body = parent;
        if (!(body instanceof ViewGroup panel) || !contains(panel, cancel) || panel.getHeight() == 0 || panel.getHeight() < dp(80)) return false;
        InteractionGlass.prepareWindow(window, decor);
        InteractionGlass.Card card = new InteractionGlass.Card(panel, host);
        clean(panel, card, panel.getWidth());
        dividers(panel, card.dark);
        for (View v = panel; v.getParent() instanceof View parent && parent != decor; v = parent)
            if (parent.getBackground() != null) card.save(parent).setBackground(null);
        int width = Math.min(source.getWidth() - dp(28), dp(scope != null || labels > 3 ? 264 : 204));
        new SheetMotion(dialog, source, panel, dp(14), width);
        return true;
    }

    private boolean installOpenWith(Window window, Window host) {
        View panel = content.findViewById(HOST_ACTION_PANEL);
        InteractionGlass.prepareWindow(window, window.getDecorView(), false);
        InteractionGlass.Card card = new InteractionGlass.Card(panel, host);
        if (card.surface instanceof PopupGlassSurface surface) surface.minimumOpacity(60);
        for (View v = openWithList; v != panel && v.getParent() instanceof View parent; v = parent) {
            if (v.getBackground() != null) card.save(v).setBackground(null);
        }
        for (View v = panel; v.getParent() instanceof View parent && parent != window.getDecorView(); v = parent) {
            if (parent.getBackground() != null) card.save(parent).setBackground(null);
        }

        // WeChat rebinds the app rows after resolving available handlers. Keep its icons,
        // separators, click targets and layout, replacing just the opaque row surfaces.
        IdentityHashMap<View, MessageMenuCard.Saved> rows = new IdentityHashMap<>();
        ColorStateList press = ColorStateList.valueOf(card.dark ? 0x24ffffff : 0x18000000);
        ViewTreeObserver.OnPreDrawListener refresh = () -> {
            for (int i = 0; i < openWithList.getChildCount(); i++) {
                View row = openWithList.getChildAt(i);
                if (!(row instanceof ViewGroup group) || group.getChildCount() == 0) continue;
                View body = row.getId() == 0x7f092101 ? row : group.getChildAt(0);
                if (!(body instanceof ViewGroup) || body.getWidth() < openWithList.getWidth() / 2) continue;
                MessageMenuCard.Saved state = rows.get(body);
                if (state != null && body.getBackground() == state.writtenBackground) continue;
                if (state == null) {
                    state = new MessageMenuCard.Saved(body);
                    rows.put(body, state);
                    onDetach(body, () -> rows.remove(body).restore());
                } else state.original = body.getBackground();
                GradientDrawable fill = new GradientDrawable();
                fill.setColor(card.dark ? 0x14ffffff : 0x38ffffff);
                if (body != row) fill.setCornerRadius(dp(12));
                state.setBackground(new RippleDrawable(press, fill, null));
            }
            return true;
        };
        ViewTreeObserver observer = openWithList.getViewTreeObserver();
        observer.addOnPreDrawListener(refresh);
        refresh.onPreDraw();
        panel.invalidate();
        onDetach(panel, () -> {
            if (observer.isAlive()) observer.removeOnPreDrawListener(refresh);
        });
        return true;
    }

    private boolean fileWarning(Window window, Window host) {
        // WeChat 8.0.76 MMHalfBottomDialog (byo.xml). Leave its full-screen outside-touch
        // view in place and reflow the four actual widgets, including their native listeners.
        View panel = content.findViewById(HOST_ACTION_PANEL);
        if (!(panel instanceof LinearLayout) || content.getWidth() <= dp(48)
                || !contains(panel, riskTitle) || !contains(panel, riskMessage)
                || !contains(panel, cancel) || !contains(panel, receive)
                || !(cancel.getParent() instanceof LinearLayout buttons) || receive.getParent() != buttons
                || !cancel.hasOnClickListeners() || !receive.hasOnClickListeners()) return false;

        ScrollView card = new ScrollView(content.getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = Math.min(dp(344), MeasureSpec.getSize(widthSpec));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
            }
        };
        LinearLayout column = new LinearLayout(content.getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(22), dp(22), dp(22), dp(18));
        card.addView(column, -1, -2);
        LinearLayout actions = new LinearLayout(content.getContext());
        actions.setBaselineAligned(false);
        ArrayDeque<Runnable> restore = new ArrayDeque<>();
        moveLabel(riskTitle, column, new LinearLayout.LayoutParams(-1, -2), 18, Gravity.CENTER, restore);
        LinearLayout.LayoutParams message = new LinearLayout.LayoutParams(-1, -2);
        message.topMargin = dp(12);
        moveLabel(riskMessage, column, message, 15, Gravity.START, restore);
        float spacing = riskMessage.getLineSpacingExtra(), multiplier = riskMessage.getLineSpacingMultiplier();
        riskMessage.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams footer = new LinearLayout.LayoutParams(-1, -2);
        footer.topMargin = dp(22);
        column.addView(actions, footer);
        for (TextView action : new TextView[]{cancel, receive}) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
            if (action == receive) params.leftMargin = dp(12);
            moveLabel(action, actions, params, 16, Gravity.CENTER, restore);
            int minHeight = action.getMinimumHeight();
            action.setMinimumHeight(dp(48));
            restore.push(() -> action.setMinimumHeight(minHeight));
        }

        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        android.graphics.Insets bars = SystemBarsCoordinator.bars(content);
        int side = dp(22) + Math.max(bars.left, bars.right);
        int vertical = dp(12) + Math.max(bars.top, bars.bottom);
        bounds.setMargins(side, vertical, side, vertical);
        panel.setVisibility(View.INVISIBLE);
        content.addView(card, bounds);
        onDetach(content, () -> {
            content.removeView(card);
            riskMessage.setLineSpacing(spacing, multiplier);
            while (!restore.isEmpty()) restore.pop().run();
            panel.setVisibility(View.VISIBLE);
        });
        InteractionGlass.prepareWindow(window, window.getDecorView(), false);
        InteractionGlass.Card glass = new InteractionGlass.Card(card, host);
        if (glass.surface instanceof PopupGlassSurface surface) surface.minimumOpacity(72);
        return true;
    }

    private void moveLabel(TextView label, LinearLayout target, LinearLayout.LayoutParams params,
                           int size, int gravity, ArrayDeque<Runnable> restore) {
        ViewGroup parent = (ViewGroup) label.getParent();
        int index = parent.indexOfChild(label);
        ViewGroup.LayoutParams original = label.getLayoutParams();
        float textSize = label.getTextSize();
        int alignment = label.getGravity();
        int left = label.getPaddingLeft(), top = label.getPaddingTop();
        int right = label.getPaddingRight(), bottom = label.getPaddingBottom();
        parent.removeView(label);
        label.setTextSize(size);
        label.setGravity(gravity);
        label.setPadding(0, 0, 0, 0);
        target.addView(label, params);
        // Reverse order restores the original indices when both actions share a parent.
        restore.push(() -> {
            target.removeView(label);
            label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textSize);
            label.setGravity(alignment);
            label.setPadding(left, top, right, bottom);
            parent.addView(label, index, original);
        });
    }

    private boolean installForward(Window window, Window host) {
        // Keep WeChat's horizontal lists, native bottom gravity and item click targets intact.
        View body = forward;
        while (body != content && body.getParent() instanceof View parent) {
            body = parent;
            if (contains(body, cancel) && contains(body, share)) break;
        }
        if (!(body instanceof ViewGroup panel) || !contains(panel, share) || !contains(panel, cancel)
                || panel.getHeight() < dp(120) || panel.getHeight() > host.getDecorView().getHeight() * .94f) return false;
        InteractionGlass.prepareWindow(window, window.getDecorView(), false);
        InteractionGlass.Card card = new InteractionGlass.Card(panel, host);
        if (card.surface instanceof PopupGlassSurface glass) glass.minimumOpacity(62);
        for (View v = panel; v.getParent() instanceof View p && p != window.getDecorView(); v = p)
            if (p.getBackground() != null) card.save(p).setBackground(null);
        ArrayDeque<View> pending = new ArrayDeque<>();
        pending.add(panel);
        while (!pending.isEmpty()) {
            View v = pending.removeFirst();
            if (v != panel && v.getWidth() >= panel.getWidth() * .7f && v.getHeight() > dp(3)
                    && v.getBackground() != null && !(v instanceof android.widget.ImageView)) {
                card.save(v).setBackground(v.isClickable() ? new RippleDrawable(
                        ColorStateList.valueOf(0x18000000), null, new android.graphics.drawable.ColorDrawable(-1)) : null);
            }
            if (v instanceof ViewGroup group)
                for (int i = 0; i < group.getChildCount(); i++) pending.addLast(group.getChildAt(i));
        }
        return true;
    }

    // The native bottom sheet reserves space for the gesture bar below Cancel.
    // A floating menu needs only half a normal row below the text centre.
    private void fitMenu(ViewGroup panel) {
        if (!(panel.getBackground() instanceof SheetGlassSurface glass)) return;
        int bottom = panel.getHeight();
        android.text.Layout text = cancel.getLayout();
        if (text != null && text.getLineCount() == 1 && contains(panel, cancel)) {
            android.graphics.Rect line = new android.graphics.Rect();
            cancel.getLineBounds(0, line);
            panel.offsetDescendantRectToMyCoords(cancel, line);
            int target = Math.max(line.centerY() + dp(28), line.bottom + dp(8));
            for (TextView label : rows) {
                if (label == cancel || !contains(panel, label)) continue;
                line.set(0, 0, label.getWidth(), label.getHeight());
                panel.offsetDescendantRectToMyCoords(label, line);
                target = Math.max(target, line.bottom);
            }
            if (target >= dp(80) && bottom - target <= dp(48)) bottom = Math.min(bottom, target);
        }
        glass.menuHeight(bottom);
        panel.invalidateOutline();
    }

    private void dividers(ViewGroup panel, boolean dark) {
        int[] origin = new int[2], at = new int[2];
        java.util.ArrayList<android.graphics.drawable.ColorDrawable> lines = new java.util.ArrayList<>();
        View.OnLayoutChangeListener listener = new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                for (var line : lines) panel.getOverlay().remove(line);
                lines.clear();
                fitMenu(panel);
                panel.getLocationInWindow(origin);
                java.util.TreeSet<Integer> edges = new java.util.TreeSet<>();
                for (TextView label : rows) {
                    View row = label;
                    while (!row.isClickable() && row.getParent() instanceof View parent && parent != panel) row = parent;
                    if (row.getHeight() < dp(32) || !contains(panel, row)) continue;
                    row.getLocationInWindow(at);
                    int y = at[1] - origin[1];
                    if (y > dp(28) && y < panel.getHeight() - dp(28)) edges.add(y);
                }
                for (int y : edges) {
                    var line = new android.graphics.drawable.ColorDrawable(dark ? 0x38ffffff : 0x30000000);
                    line.setBounds(dp(12), y, panel.getWidth() - dp(12), y + 1);
                    lines.add(line);
                    panel.getOverlay().add(line);
                }
            }
        };
        panel.addOnLayoutChangeListener(listener);
        onDetach(panel, () -> {
            panel.removeOnLayoutChangeListener(listener);
            for (var line : lines) panel.getOverlay().remove(line);
        });
    }

    private void clean(ViewGroup parent, InteractionGlass.Card card, int width) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View v = parent.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v instanceof ViewGroup || v.getWidth() >= width * .6f) {
                if (v.isClickable()) card.save(v).setBackground(new RippleDrawable(
                        ColorStateList.valueOf(0x18000000), null, new android.graphics.drawable.ColorDrawable(-1)));
                else if (v.getBackground() != null) card.save(v).setBackground(null);
            }
            if (v instanceof ViewGroup group) clean(group, card, width);
        }
    }

    private static boolean contains(View root, View child) {
        while (child != root && child.getParent() instanceof View p) child = p;
        return child == root;
    }

    private int dp(int value) { return Math.round(value * content.getResources().getDisplayMetrics().density); }

    static void onDetach(View view, Runnable restore) {
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) {}
            public void onViewDetachedFromWindow(View v) {
                v.removeOnAttachStateChangeListener(this);
                restore.run();
            }
        });
    }

    private boolean pasteConfirmation(Dialog dialog, Window window, Window host) {
        View panel = pasteTitle;
        while (panel.getParent() instanceof View parent && parent != content) panel = parent;
        if (!contains(panel, pasteSummary) || !contains(panel, cancel) || !contains(panel, send)) return false;
        View yes = clickable(send), no = clickable(cancel);
        if (yes == null || no == null || yes == no) return false;
        boolean dark = SettingsTheme.isDark(content.getContext());
        LinearLayout card = new LinearLayout(content.getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(21), dp(18), dp(16));
        ArrayDeque<Runnable> restore = new ArrayDeque<>();
        moveLabel(pasteTitle, card, new LinearLayout.LayoutParams(-1, -2), 18, Gravity.CENTER, restore);
        LinearLayout.LayoutParams summary = new LinearLayout.LayoutParams(-1, -2);
        summary.setMargins(0, dp(12), 0, dp(13));
        moveLabel(pasteSummary, card, summary, 15, Gravity.CENTER, restore);
        LinearLayout actions = new LinearLayout(content.getContext());
        actions.setBaselineAligned(false);
        card.addView(actions, -1, -2);
        button(actions, dialog, no, "取消", dark ? 0x42ffffff : 0x99e9eaec, dark ? 0xffffffff : 0xff151515);
        button(actions, dialog, yes, "发送", 0xff07c160, 0xffffffff);
        int width = Math.min(dp(316), host.getDecorView().getWidth() - dp(44));
        int oldWidth = window.getAttributes().width, oldHeight = window.getAttributes().height;
        int oldGravity = window.getAttributes().gravity, oldY = window.getAttributes().y;
        View nativePanel = panel;
        nativePanel.setVisibility(View.GONE);
        content.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        InteractionGlass.prepareWindow(window, window.getDecorView(), false);
        window.setGravity(Gravity.CENTER);
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        android.view.WindowManager.LayoutParams attrs = window.getAttributes();
        attrs.y = 0;
        window.setAttributes(attrs);
        InteractionGlass.Card glass = new InteractionGlass.Card(card, host);
        if (glass.surface instanceof PopupGlassSurface surface) surface.minimumOpacity(72);
        for (View v = content; v != window.getDecorView() && v.getParent() instanceof View parent; v = parent)
            if (v.getBackground() != null) glass.save(v).setBackground(null);
        onDetach(content, () -> {
            content.removeView(card);
            while (!restore.isEmpty()) restore.pop().run();
            nativePanel.setVisibility(View.VISIBLE);
            window.setGravity(oldGravity);
            window.setLayout(oldWidth, oldHeight);
            android.view.WindowManager.LayoutParams original = window.getAttributes();
            original.y = oldY;
            window.setAttributes(original);
        });
        return true;
    }

    private boolean confirmation(Dialog dialog, Window window, Window host) {
        View source = host.getDecorView();
        View nativeView = prompt;
        while (nativeView.getParent() instanceof View parent && parent != content) nativeView = parent;
        if (!contains(nativeView, positive) || !contains(nativeView, cancel)) return false;
        final View originalView = nativeView;
        View yes = clickable(positive), no = clickable(cancel);
        if (yes == null || no == null || yes == no) return false;
        boolean dark = SettingsTheme.isDark(content.getContext());
        LinearLayout card = new LinearLayout(content.getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(18), dp(14), dp(14));
        TextView title = new TextView(content.getContext());
        title.setText("是否删除该条消息？");
        title.setTextSize(16);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(dark ? 0xffffffff : 0xff191919);
        title.setPadding(0, 0, 0, dp(9));
        card.addView(title, -1, -2);
        button(card, dialog, yes, "确定", 0xfffa5151, 0xffffffff);
        button(card, dialog, no, "取消", dark ? 0x42ffffff : 0x99e9eaec, dark ? 0xffffffff : 0xff151515);
        InteractionGlass.prepareWindow(window, window.getDecorView());
        int width = Math.min(dp(240), source.getWidth() * 60 / 100);
        int oldWidth = window.getAttributes().width, oldGravity = window.getAttributes().gravity;
        window.setGravity(Gravity.CENTER);
        window.setLayout(width, window.getAttributes().height);
        nativeView.setVisibility(View.GONE);
        content.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        InteractionGlass.Card glass = new InteractionGlass.Card(card, host, "message_delete");
        for (View v = content; v != window.getDecorView() && v.getParent() instanceof View parent; v = parent)
            if (v.getBackground() != null) glass.save(v).setBackground(null);
        onDetach(content, () -> {
            content.removeView(card);
            originalView.setVisibility(View.VISIBLE);
            window.setGravity(oldGravity);
            window.setLayout(oldWidth, window.getAttributes().height);
        });
        return true;
    }

    private View clickable(View v) {
        while (v != content) {
            if (v.isClickable() && v.hasOnClickListeners()) return v;
            if (!(v.getParent() instanceof View parent)) break;
            v = parent;
        }
        return null;
    }

    private void button(LinearLayout card, Dialog dialog, View original, String label, int fill, int ink) {
        TextView button = new TextView(content.getContext());
        button.setText(label);
        button.setTextSize(16);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(ink);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(12));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x20000000), shape, null));
        button.setEnabled(original.isEnabled());
        button.setOnClickListener(v -> {
            if (dialog.isShowing() && original.isAttachedToWindow() && original.isEnabled()) original.performClick();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(44));
        if (card.getOrientation() == LinearLayout.HORIZONTAL) {
            params.width = 0;
            params.weight = 1;
            if (card.getChildCount() > 0) params.setMarginStart(dp(12));
        }
        params.topMargin = dp(8);
        card.addView(button, params);
    }
}
