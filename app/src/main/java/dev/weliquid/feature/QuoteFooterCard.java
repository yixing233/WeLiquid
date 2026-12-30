package dev.weliquid.feature;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/** Keep WeChat's quote controls, media and accessibility on the original native row. */
final class QuoteFooterCard {
    private final Rect bounds = new Rect();
    private View footer, quote, editorRow;
    private final Runnable redraw = () -> {
        if (footer != null) footer.invalidate();
        if (quote != null) quote.invalidate();
    };
    private int nativeEditorTop, nativeQuoteTop, placedEditorTop;
    private Drawable original;
    private ChatGlassSurface glass, source;
    int inputTop;

    void place(View host, View editor, View row) {
        if (row != quote) restore();
        if (row == null) return;
        // 8.0.76 lays out exactly two siblings: editor, then quote. Preserve
        // their combined measured height and the gap already reserved by WeChat.
        if (!(host instanceof ViewGroup group) || !(row.getParent() instanceof LinearLayout stack)
                || stack.getOrientation() != LinearLayout.VERTICAL || stack.getChildCount() != 2
                || stack.getChildAt(1) != row) { restore(); return; }
        View input = stack.getChildAt(0);
        View ancestor = editor;
        while (ancestor != input && ancestor.getParent() instanceof View parent) ancestor = parent;
        if (ancestor != input || !input.isShown() || input.getHeight() <= 0) { restore(); return; }
        if (editorRow != input) restore();
        if (row.getTop() >= input.getTop() + input.getHeight()) {
            nativeEditorTop = input.getTop();
            nativeQuoteTop = row.getTop();
            placedEditorTop = nativeQuoteTop + row.getHeight() - input.getHeight();
            // Moving both native bounds also moves touch targets. No reparent,
            // extra measure pass or interference with WeChat's translations.
            row.offsetTopAndBottom(nativeEditorTop - nativeQuoteTop);
            input.offsetTopAndBottom(placedEditorTop - nativeEditorTop);
        } else if (quote == null || row.getTop() != nativeEditorTop || input.getTop() != placedEditorTop) {
            restore();
            return;
        }
        footer = host;
        quote = row;
        editorRow = input;
        input.getDrawingRect(bounds);
        group.offsetDescendantRectToMyCoords(input, bounds);
        inputTop = Math.max(0, bounds.top);
    }

    void style(ChatGlassSurface owner, int cornerDp, int mode, int blur) {
        if (quote == null) return;
        if (glass == null) glass = new ChatGlassSurface(quote, footer).material("chat_footer");
        if (owner != source) {
            if (source != null) source.cardRedraw(null);
            source = owner;
            if (source != null) source.cardRedraw(redraw);
            glass.pinnedSource(source);
            quote.invalidate();
        }
        float density = quote.getResources().getDisplayMetrics().density;
        boolean dark = SettingsTheme.isDark(quote.getContext());
        float radius = Math.min(quote.getHeight() * .5f, Math.min(cornerDp, 16) * density);
        glass.configure(dark ? 0xff252825 : 0xfff7f7f7, radius, density, dark, mode, blur);
        if (quote.getBackground() != glass) {
            original = quote.getBackground();
            quote.setBackground(glass);
        }
    }

    void restore() {
        if (quote == null) return;
        if (source != null) source.cardRedraw(null);
        if (glass != null) {
            glass.stop();
            if (quote.getBackground() == glass) quote.setBackground(original);
        }
        if (editorRow.getTop() == placedEditorTop) editorRow.offsetTopAndBottom(nativeEditorTop - placedEditorTop);
        if (quote.getTop() == nativeEditorTop) quote.offsetTopAndBottom(nativeQuoteTop - nativeEditorTop);
        footer = quote = editorRow = null;
        original = null;
        source = glass = null;
        inputTop = 0;
    }
}
