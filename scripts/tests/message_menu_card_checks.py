"""Message popup detection, host interaction, styling, and detach lifecycle checks."""
import argparse
import importlib.util
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("plus_doubles", Path(__file__).with_name("plus_menu_card_checks.py"))
base = importlib.util.module_from_spec(spec)
spec.loader.exec_module(base)
SOURCES = dict(base.SOURCES)
SOURCES["androidx/recyclerview/widget/RecyclerView.java"] = """package androidx.recyclerview.widget;
public class RecyclerView extends android.view.ViewGroup {
    public RecyclerView(android.content.Context c) { super(c); }
}"""
SOURCES["dev/weliquid/feature/ChatToolbarLifecycle.java"] = """package dev.weliquid.feature;
class ChatToolbarLifecycle {
    static android.app.Activity findActivity(android.content.Context c) {
        return c instanceof android.app.Activity a ? a : null;
    }
}"""
SOURCES["dev/weliquid/feature/InteractionGlass.java"] = """package dev.weliquid.feature;
class InteractionGlass {
    static android.app.Activity timeline;
    static boolean moments(android.app.Activity activity) { return activity != null && activity == timeline; }
}"""
SOURCES["dev/weliquid/feature/SwipeQuote.java"] = """package dev.weliquid.feature;
final class SwipeQuote {
    static void onMenu(android.widget.PopupWindow popup) {}
    static void unbind(android.view.View row) {}
    static boolean suppressMessageLayout() { return false; }
}"""
SOURCES["android/graphics/drawable/Drawable.java"] = SOURCES["android/graphics/drawable/Drawable.java"].replace(
    "    public int getIntrinsicHeight()", "    public boolean getPadding(Rect bounds) { return false; }\n    public int getIntrinsicHeight()")
SOURCES["android/graphics/drawable/InsetDrawable.java"] = """package android.graphics.drawable;
import android.graphics.Rect;
public class InsetDrawable extends Drawable {
    private final int left,top,right,bottom;
    public InsetDrawable(Drawable inner,int l,int t,int r,int b) {left=l;top=t;right=r;bottom=b;}
    @Override public boolean getPadding(Rect out) {
        out.left=left;out.top=top;out.right=right;out.bottom=bottom;return true;
    }
}"""
SOURCES["com/tencent/mm/ui/conversation/ConversationListView.java"] = """package com.tencent.mm.ui.conversation;
public class ConversationListView extends android.widget.ListView {
    public ConversationListView(android.content.Context c){super(c);}
}"""
SOURCES["kc5/c5.java"] = """package kc5;
public class c5 extends android.view.ViewGroup {public c5(android.content.Context c){super(c);}}"""
SOURCES["kc5/y3.java"] = """package kc5;
public class y3 extends android.widget.ListView {
    private Runnable itemClick;
    public y3(android.content.Context c){super(c);}
    public void setItemClick(Runnable value){itemClick=value;}
    public void performItemClick(){if(itemClick!=null)itemClick.run();}
}"""
SOURCES["ym5/q.java"] = """package ym5;
public class q implements android.widget.ListAdapter {
    private final int count;
    public q(){this(3);}
    public q(int count){this.count=count;}
    public int getCount(){return count;}
    public Object getItem(int position){return position;}
}"""
SOURCES["android/view/View.java"] = SOURCES["android/view/View.java"].replace(
    "public View(Context c)", """private int id;
    private Runnable click;
    public void setId(int value) { id=value; }
    public int getId() { return id; }
    public int getOutlineAmbientShadowColor() { return ambientShadowColor; }
    public int getOutlineSpotShadowColor() { return spotShadowColor; }
    public View findViewById(int value) { return id==value?this:null; }
    public boolean isClickable() { return click!=null; }
    public void setOnClickListener(Runnable value) { click=value; }
    public void performClick() { if(click!=null)click.run(); }
    public View(Context c)""")
SOURCES["android/view/ViewGroup.java"] = SOURCES["android/view/ViewGroup.java"].replace(
    "public void addView(View v)", """@Override public View findViewById(int value) {
        View own=super.findViewById(value); if(own!=null)return own;
        for(View child:children) { View result=child.findViewById(value); if(result!=null)return result; }
        return null;
    }
    public void addView(View v)""")
SOURCES["android/view/ViewOutlineProvider.java"] = SOURCES["android/view/ViewOutlineProvider.java"].replace(
    "public abstract void", "public static final ViewOutlineProvider BACKGROUND=new ViewOutlineProvider(){public void getOutline(View v,android.graphics.Outline o){}};\n    public abstract void")
SOURCES["android/widget/ImageView.java"] = SOURCES["android/widget/ImageView.java"].replace(
    "private ColorStateList tint;", """private ColorStateList tint;
    private android.graphics.ColorFilter filter;
    public android.graphics.ColorFilter getColorFilter(){return filter;}
    public void setColorFilter(android.graphics.ColorFilter value){filter=value;}""")
SOURCES["dev/weliquid/feature/NavigationBarFeature.java"] = """package dev.weliquid.feature;
class NavigationBarFeature { static void log(String message){System.out.println(message);} }"""
SOURCES["dev/weliquid/feature/PopupGlassSurface.java"] = """package dev.weliquid.feature;
import android.view.View;
class PopupGlassSurface extends android.graphics.drawable.Drawable {
    final View source; boolean disposed,dark; int invalidations;
    PopupGlassSurface(View owner,View source){this.source=source;}
    String component;PopupGlassSurface material(String component){this.component=component;return this;}
    void configure(boolean dark,float density){this.dark=dark;}
    void minimumOpacity(int percent){}
    void invalidateBackdrop(){invalidations++;}
    void updatePosition(){}
    void dispose(){disposed=true;}
}"""
SOURCES["com/tencent/mm/pluginsdk/ui/chat/ChattingUILayout.java"] = """package com.tencent.mm.pluginsdk.ui.chat;
public class ChattingUILayout extends android.view.ViewGroup {
    public ChattingUILayout(android.content.Context c){super(c);}
}"""
SOURCES["com/tencent/mm/ui/widget/imageview/WeImageView.java"] = """package com.tencent.mm.ui.widget.imageview;
public class WeImageView extends android.widget.ImageView {
    private int iconColor=0xFFFFFFFF;
    public WeImageView(android.content.Context c){super(c);}
    public int getIconColor(){return iconColor;}
    public void setIconColor(int value){iconColor=value;}
}"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, required=True)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="weliquid-message-menu-") as directory:
        temporary = Path(directory)
        for name, value in SOURCES.items():
            target = temporary / "src" / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(value, encoding="utf-8")
        classes = temporary / "classes"
        classes.mkdir()
        sources = list((temporary / "src").rglob("*.java"))
        sources += [ROOT / "app/src/main/java/dev/weliquid/feature/MessageMenuCard.java",
                    ROOT / "scripts/tests/message-menu-card/dev/weliquid/feature/MessageMenuCardChecks.java"]
        commands = [[str(args.jdk / "bin/javac.exe"), "-J-Duser.language=en", "-encoding", "UTF-8", "-d", str(classes), *map(str, sources)],
                    [str(args.jdk / "bin/java.exe"), "-ea", "-cp", str(classes), "dev.weliquid.feature.MessageMenuCardChecks"]]
        for command in commands:
            result = subprocess.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace")
            print(result.stdout + result.stderr, end="")
            if result.returncode:
                return result.returncode
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
