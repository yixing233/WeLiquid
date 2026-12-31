package dev.weliquid.feature;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.tencent.mm.plugin.sns.ui.improve.view.ImproveCommentView;
import com.tencent.mm.plugin.sns.ui.improve.view.ImproveInteractionLayout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;

public final class ChecksActivity extends Activity {
    private static void require(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
    private ImproveCommentView comment(LinearLayout host, String user, int id, int parent, String value, int nameEnd) {
        ImproveCommentView row = new ImproveCommentView(this);
        row.s.d = user; row.s.m = id; row.s.n = parent;
        SpannableStringBuilder text = new SpannableStringBuilder(value);
        text.setSpan(new ClickableSpan() { public void onClick(View v) {} }, 0, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.text.setText(text);
        host.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(1); screen.setPadding(28, 140, 28, 24); screen.setBackgroundColor(Color.WHITE);
        setContentView(screen);
        TextView report = new TextView(this); screen.addView(report);
        try {
            MomentsCommentCardsChecks.runText();
            MomentsCommentCardsChecks.runViews(this);
            // Exercise the production plain-post material, not the glass test double.
            android.graphics.Bitmap material = android.graphics.Bitmap.createBitmap(160, 100, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas materialCanvas = new android.graphics.Canvas(material);
            android.graphics.RectF materialRect = new android.graphics.RectF(10, 10, 150, 90);
            MomentsCommentMaterial plain = new MomentsCommentMaterial();
            material.eraseColor(Color.WHITE);
            plain.draw(materialCanvas, materialRect, 1, false);
            int lightPixel = material.getPixel(80, 50);
            require(Color.red(lightPixel) < 248 && Color.alpha(lightPixel) == 255, "plain light card remains visible on white");
            require(material.getPixel(0, 0) == Color.WHITE, "material preserves outside pixels");
            int edgePixel = material.getPixel(80, 10);
            require(edgePixel != lightPixel, "plain card has a distinct rim");
            plain.draw(materialCanvas, materialRect, 1, true);
            require(Color.red(material.getPixel(80, 50)) > 40 && Color.red(material.getPixel(80, 50)) < 70, "dark card remains distinct");
            plain.draw(materialCanvas, materialRect, 1, false);
            require(material.getPixel(80, 50) == lightPixel, "theme changes rebuild the cached fill");
            material.recycle();
            MomentsCommentCards.init(getClassLoader());
            ImproveInteractionLayout interaction = new ImproveInteractionLayout(this);
            screen.addView(interaction);
            LinearLayout host = new LinearLayout(this); host.setOrientation(1); interaction.addView(host);
            ImproveCommentView root = comment(host, "owner-id", 1, 0, "发布者: 感觉自己看的不多，但至少好看的我才看……😀", 3);
            ImproveCommentView reply = comment(host, "friend-id", 2, 1, "朋友回复发布者: 这条回复保留原生操作和表情 ✨", 2);
            SpannableStringBuilder replyText = new SpannableStringBuilder(reply.text.getText());
            replyText.setSpan(new ClickableSpan() { public void onClick(View v) {} }, 4, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            reply.text.setText(replyText);
            ImproveCommentView other = comment(host, "other-id", 3, 0, "发布者: 同昵称但不是发布者，不应出现作者标记", 3);
            int[] actions = {0, 0};
            root.setOnClickListener(v -> actions[0]++);
            root.setOnLongClickListener(v -> { actions[1]++; return true; });
            MomentsCommentCards cards = new MomentsCommentCards(host, false); cards.sync();
            android.view.ViewGroup.MarginLayoutParams margins = (android.view.ViewGroup.MarginLayoutParams) host.getLayoutParams();
            int originalLeft = margins.leftMargin;
            boolean originalClip = interaction.getClipChildren();
            cards.shiftLeftWithin(screen);
            int shiftedLeft = margins.leftMargin;
            for (int i = 0; i < 20; i++) cards.shiftLeftWithin(screen);
            require(shiftedLeft < originalLeft && margins.leftMargin == shiftedLeft, "comment shift is stable across frames");
            require(!interaction.getClipChildren(), "left card edge is not clipped");
            require(root.text.getText().toString().startsWith("发布者 作者\n"), "stable author identity");
            require(!other.text.getText().toString().contains(" 作者"), "duplicate nickname not author");
            require(reply.getPaddingLeft() > root.getPaddingLeft(), "reply ID indentation");
            SpannableStringBuilder rebound = new SpannableStringBuilder("发布者: 预览返回后的原生回复");
            rebound.setSpan(new ClickableSpan() { public void onClick(View v) {} }, 0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            root.text.bind(rebound);
            require(root.text.getText().toString().equals("发布者 作者\n预览返回后的原生回复"), "native bind formatted before measure");
            CharSequence stable = root.text.getText();
            for (int i=0;i<20;i++) cards.sync();
            require(root.text.getText() == stable, "native bind does not trigger per-frame text rewrites");
            host.measure(View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1800, View.MeasureSpec.AT_MOST));
            host.layout(0, 0, 900, host.getMeasuredHeight());
            android.graphics.Bitmap frame = android.graphics.Bitmap.createBitmap(900,
                    Math.max(1, host.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
            MomentsCommentGlass.draws = 0;
            host.draw(new android.graphics.Canvas(frame));
            require(MomentsCommentGlass.draws == 2, "one glass pass per group, not per reply row");
            int releases = MomentsCommentGlass.releases;
            other.s.n = 1;
            cards.sync();
            cards.sync();
            require(MomentsCommentGlass.releases == releases + 1, "joining releases the former standalone glass once");
            other.s.n = 0;
            cards.sync();
            host.draw(new android.graphics.Canvas(frame));
            require(MomentsCommentGlass.draws == 4, "split restores independent glass");
            frame.recycle();
            int pad = root.getPaddingLeft();
            for (int i = 0; i < 30; i++) cards.sync();
            require(root.getPaddingLeft() == pad, "padding does not accumulate");
            root.performClick(); root.performLongClick();
            require(actions[0] == 1 && actions[1] == 1, "native actions retained");
            root.setBackgroundColor(Color.RED); root.setPadding(2, 3, 4, 5); cards.sync();
            require(root.getPaddingLeft() == pad + 2, "native background rebind reapplied");
            int right = root.getPaddingRight();
            for (int i = 0; i < 10; i++) {
                root.setBackgroundColor(Color.RED);
                root.setPadding(2, 3, root.getPaddingRight(), 5);
                cards.sync();
            }
            require(root.getPaddingRight() == right, "partially reset native padding does not accumulate");
            android.text.Editable body = root.text.getEditableText();
            body.append("更新");
            cards.sync();
            require(root.text.getText() == body, "body edit keeps the native editable");
            interaction.info.user = "other-id"; cards.sync();
            require(!root.text.getText().toString().contains(" 作者") && other.text.getText().toString().contains(" 作者"), "same-view post author rebind");
            root.text.getEditableText().append("后");
            interaction.info.user = "owner-id"; cards.sync();
            require(root.text.getText().toString().equals("发布者 作者\n预览返回后的原生回复更新后"), "body edit survives author change");
            root.text.getEditableText().append("缀");
            cards.restore();
            require(margins.leftMargin == originalLeft && interaction.getClipChildren() == originalClip, "comment position and clipping restored");
            require(root.getPaddingLeft() == 2 && root.getPaddingTop() == 3, "latest native padding restored");
            require(root.text.getText().toString().equals("发布者: 预览返回后的原生回复更新后缀"), "restore pending edit without author badge");
            cards.sync();
            report.setText("PASS: " + MomentsCommentCardsChecks.count() + " text/view checks + 17 identity/rebind/action/render-count checks + 5 production material pixel checks + 3 position checks\nAndroid 测试样例（非微信实拍）");
            report.setTextColor(0xff24743a);
            android.util.Log.i("MomentsChecks", report.getText().toString());
        } catch (Throwable error) {
            report.setText(android.util.Log.getStackTraceString(error)); report.setTextColor(Color.RED);
            android.util.Log.e("MomentsChecks", "FAIL", error);
        }
        try (java.io.FileOutputStream out = openFileOutput("result.txt", MODE_PRIVATE)) {
            out.write(report.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException error) { android.util.Log.e("MomentsChecks", "report write", error); }
    }
}
