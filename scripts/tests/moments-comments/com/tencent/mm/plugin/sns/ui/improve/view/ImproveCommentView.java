package com.tencent.mm.plugin.sns.ui.improve.view;
import android.content.Context;
import android.widget.LinearLayout;
import android.widget.TextView;
public final class ImproveCommentView extends LinearLayout {
    public a65.ha6 s = new a65.ha6();
    public final ImproveTextView text;
    public ImproveCommentView(Context context) {
        super(context);
        text = new ImproveTextView(context);
        text.setTextSize(15);
        addView(text, new LayoutParams(-1, -2));
    }
}
