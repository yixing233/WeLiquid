package com.tencent.mm.plugin.sns.ui.improve.view;
import android.content.Context;
import android.widget.LinearLayout;
public final class ImproveInteractionLayout extends LinearLayout {
    public static final class Info {
        public String user = "owner-id";
        public String getUserName() { return user; }
    }
    public final Info info = new Info();
    public ImproveInteractionLayout(Context context) { super(context); setOrientation(VERTICAL); }
    public Info getSnsInfo() { return info; }
}
