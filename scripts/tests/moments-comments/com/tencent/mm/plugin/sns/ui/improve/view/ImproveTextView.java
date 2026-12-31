package com.tencent.mm.plugin.sns.ui.improve.view;
public final class ImproveTextView extends android.widget.TextView {
 public ImproveTextView(android.content.Context c) { super(c); }
 public void bind(CharSequence text) { dev.weliquid.xposed.XposedBridge.bind(this,text); }
}
