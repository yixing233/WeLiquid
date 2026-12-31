package dev.weliquid.feature;

import android.content.Context;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Runs against the phone's real Android text/view implementation via app_process. */
public final class MomentsCommentCardsChecks {
    private static int checks;
    private static final class Name extends ClickableSpan {
        @Override public void onClick(View view) {}
    }
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        checks++;
    }
    private static SpannableStringBuilder comment(String value, Name name, int end) {
        SpannableStringBuilder text = new SpannableStringBuilder(value);
        text.setSpan(name, 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }
    public static void main(String[] args) throws Exception {
        runText();
        if (args.length > 0 && args[0].equals("--text-only")) {
            System.out.println("PASS: " + checks + " Android text/span checks (view lifecycle excluded)");
            return;
        }
        throw new IllegalStateException("Run view checks inside ChecksActivity, using a normal application context");
    }
    public static void runText() {
        Name name = new Name();
        CharSequence source = comment("昵称: 正文：保留冒号和😀\n第二行", name, 2);
        CharSequence output = MomentsCommentCards.format(source);
        check(output.toString().equals("昵称\n正文：保留冒号和😀\n第二行"), "header and multiline body");
        check(source.toString().startsWith("昵称: "), "native source unchanged");
        Spanned spans = (Spanned) output;
        check(spans.getSpanStart(name) == 0 && spans.getSpanEnd(name) == 2, "original click target retained");
        check(spans.getSpans(0, 2, StyleSpan.class).length == 1, "bold header");
        check(MomentsCommentCards.format(output) == output, "no duplicate newline on repeat");
        check(MomentsCommentCards.format("普通正文:保留").toString().equals("普通正文:保留"), "unknown plain text untouched");
        check(MomentsCommentCards.format(comment("昵称没有分隔符", name, 2)).toString().equals("昵称没有分隔符"), "unknown span layout untouched");
        check(MomentsCommentCards.format(comment("昵称:\n正文", name, 2)).toString().equals("昵称\n正文"), "existing newline not duplicated");
        SpannableStringBuilder reply = comment("昵称回复朋友: 正文", name, 2);
        Name target = new Name();
        reply.setSpan(target, 4, 6, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        CharSequence nested = MomentsCommentCards.format(reply);
        check(nested.toString().equals("昵称回复朋友\n正文"), "reply header retained");
        check(((Spanned)nested).getSpanStart(target) == 4, "reply target retained");
        Object emoji = new Object();
        SpannableStringBuilder rich = comment("昵称: X", name, 2);
        rich.setSpan(emoji, 4, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Spanned formatted = (Spanned)MomentsCommentCards.format(rich);
        check(formatted.getSpanStart(emoji) == 3 && formatted.getSpanEnd(emoji) == 4, "emoji span moved with text");
        CharSequence author = MomentsCommentCards.format(source, true);
        check(author.toString().startsWith("昵称 作者\n"), "author badge follows native nickname");
        check(((Spanned)author).getSpanEnd(name) == 2, "badge does not expand native nickname click target");
        check(((Spanned)author).getSpans(2, 5, android.text.style.ReplacementSpan.class).length == 1, "author uses outlined badge span");
        check(MomentsCommentCards.format(author, true) == author, "author badge idempotent");
    }
    public static void runViews(Context context) {
        Name name = new Name();
        CharSequence source = comment("昵称: 正文：保留冒号和😀\n第二行", name, 2);
        CharSequence output = MomentsCommentCards.format(source);
        LinearLayout host = new LinearLayout(context);
        TextView text = new TextView(context);
        text.setPadding(3, 4, 5, 6);
        text.setText(source);
        host.addView(text);
        MomentsCommentCards layout = new MomentsCommentCards(host, false);
        layout.sync();
        check(text.getText().toString().equals(output.toString()), "actual TextView transformed");
        for (int i = 0; i < 20; i++) layout.sync();
        check(text.getText().toString().equals(output.toString()), "repeated frame sync idempotent");
        text.setText(comment("新昵称: 新评论", new Name(), 3));
        check(text.getText().toString().equals("新昵称: 新评论"), "native setText finishes before formatting");
        layout.sync();
        check(text.getText().toString().equals("新昵称\n新评论"), "same view same count rebind updated");
        text.setText(comment("朋友: 第一条", new Name(), 2), TextView.BufferType.EDITABLE);
        layout.sync();
        android.text.Editable buffer = text.getEditableText();
        buffer.replace(0, buffer.length(), comment("朋友: 表情更新后的回复", new Name(), 2));
        layout.sync();
        check(text.getText().toString().equals("朋友\n表情更新后的回复"), "same editable rebind after formatting");
        text.setText("");
        text.setText(comment("朋友: 最新回复", new Name(), 2));
        layout.sync();
        check(text.getText().toString().equals("朋友\n最新回复"), "transient empty binding does not replace latest reply");
        text.measure(View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        check(text.getLayout() != null && text.getLayout().getText().toString().equals(text.getText().toString()),
                "layout and visible text agree after rebind");
        text.setText(comment("新昵称: 新评论", new Name(), 3));
        layout.sync();
        layout.restore();
        check(text.getText().toString().equals("新昵称: 新评论"), "restore latest native binding");
        check(text.getPaddingLeft() == 3 && text.getPaddingBottom() == 6, "padding restored");
        layout.sync();
        text.setPadding(31, text.getPaddingTop(), 27, text.getPaddingBottom());
        layout.restore();
        check(text.getPaddingLeft() == 31 && text.getPaddingTop() == 4
                && text.getPaddingRight() == 27 && text.getPaddingBottom() == 6, "restore only unchanged edges");
        layout.sync();
        text.setBackgroundColor(0xff223344);
        android.graphics.drawable.Drawable replacement = text.getBackground();
        text.setPadding(text.getPaddingLeft(), 19, text.getPaddingRight(), 21);
        host.removeView(text);
        layout.sync();
        check(text.getText().toString().equals("新昵称: 新评论"), "detached view restored");
        check(text.getBackground() == replacement && text.getPaddingLeft() == 31 && text.getPaddingTop() == 19
                && text.getPaddingRight() == 27 && text.getPaddingBottom() == 21, "detach after host replaced background and vertical padding");
        layout.restore();
        System.out.println("PASS: " + checks + " Moments comment checks on Android");
    }
    public static int count() { return checks; }
}
