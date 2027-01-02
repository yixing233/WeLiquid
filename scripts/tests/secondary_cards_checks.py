"""Secondary page cards, wallpaper toggles and search-result recycling against host doubles."""
import argparse
from pathlib import Path
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    args = parser.parse_args()
    sources = dict(runpy.run_path(str(ROOT / "scripts/tests/discover_page_cards_checks.py"))["SOURCES"])

    def replace(path, old, new):
        assert old in sources[path], (path, old)
        sources[path] = sources[path].replace(old, new)

    sources["dev/weliquid/feature/GlassAction.java"] = """package dev.weliquid.feature;
class GlassAction {
    static GlassAction sync(GlassAction old, android.view.View view, boolean dark) {
        return view == null ? null : new GlassAction();
    }
    void restore() {}
}"""
    replace("dev/weliquid/feature/WallpaperGlass.java",
            "class SecondaryWallpaper { static void attach(android.app.Activity activity) {} static void attachEmbedded(View view, DiscoverPageCards.PageCard page) {} }", "")
    replace("dev/weliquid/feature/WallpaperGlass.java", "class WallpaperUnderlay {",
            "class WallpaperUnderlay { static android.graphics.drawable.Drawable originalBackground(View v) { return v.getBackground(); }")
    replace("dev/weliquid/feature/HomeWallpaperFeature.java", "public static boolean enabled",
            'static final String OVERLAY_TAG = "home_wallpaper"; public static boolean enabled')
    replace("dev/weliquid/feature/NativeTopBarCards.java", "public static Object owner;",
            "static class Dressing extends android.graphics.drawable.ColorDrawable { Dressing(){super(0);} } public static Object owner;")
    replace("android/app/Activity.java", "public boolean multiWindow;",
            "public android.content.Intent getIntent(){return new android.content.Intent();} public boolean multiWindow;")
    replace("android/R.java", "public static final int list =",
            "public static final int navigationBarBackground = 0x01020030; public static final int list =")
    replace("android/view/View.java", "public static final int VISIBLE",
            "public static final int NO_ID = -1; public static final int VISIBLE")
    replace("android/view/View.java", "public View(Context c)", """
        public float getZ(){return 0;}
        private final Map<Integer,Object> keyedTags = new HashMap<>();
        public void setTag(int key,Object value){keyedTags.put(key,value);}
        public Object getTag(int key){return keyedTags.get(key);}
        public void invalidate(){}
        private android.graphics.Rect clip;
        public android.graphics.Rect getClipBounds(){return clip;}
        public void setClipBounds(android.graphics.Rect r){clip=r;}
        public void getLocationInWindow(int[] out){out[0]=getLeft();out[1]=getTop()+(int)getTranslationY();}
        public boolean isShown(){return getVisibility()==VISIBLE && (!(parent instanceof View) || ((View)parent).isShown());}
        public android.view.WindowInsets testInsets = new android.view.WindowInsets();
        public android.view.WindowInsets getRootWindowInsets(){return getRootView().testInsets;}
        public View(Context c)""")
    replace("android/view/ViewGroup.java", "public int getChildCount()",
            "public int indexOfChild(View child){return children.indexOf(child);} public int getChildCount()")
    replace("android/graphics/Rect.java", "public int width()",
            "public boolean contains(int x,int y){return x>=left && x<right && y>=top && y<bottom;} public int width()")
    replace("dev/weliquid/xposed/XC_MethodHook.java", "public Object[] args;", """
        public Object[] args;
        public boolean skipped;
        public void setResult(Object result){skipped=true;}""")
    replace("dev/weliquid/xposed/XposedBridge.java", "public static void log(String s) {}", """
        public static void log(String s) {}
        public static boolean skipDivider(android.view.View list){
            var param = new XC_MethodHook.MethodHookParam();
            param.args = new Object[] {null, list, null};
            try { hooks.get("com.tencent.mm.ui.chatting.presenter.p#onDraw").beforeHookedMethod(param); }
            catch (Throwable e) {throw new AssertionError(e);}
            return param.skipped;
        }""")
    replace("android/widget/TextView.java", "public TextView(Context c)", """
        private android.content.res.ColorStateList colors=android.content.res.ColorStateList.valueOf(0xff777777);
        public android.content.res.ColorStateList getTextColors(){return colors;}
        public void setTextColor(android.content.res.ColorStateList c){colors=c;}
        public TextView(Context c)""")
    replace("android/widget/ImageView.java", "public ImageView(Context c)", """
        private android.content.res.ColorStateList tint;
        public android.content.res.ColorStateList getImageTintList(){return tint;}
        public void setImageTintList(android.content.res.ColorStateList c){tint=c;}
        public android.graphics.ColorFilter getColorFilter(){return null;}
        public void setColorFilter(android.graphics.ColorFilter f){}
        public ImageView(Context c)""")
    # Compile the shared color/restore implementation without installing the menu hooks.
    menu = (ROOT / "app/src/main/java/dev/weliquid/feature/MessageMenuCard.java").read_text("utf-8")
    sources["dev/weliquid/feature/MessageMenuCard.java"] = """package dev.weliquid.feature;
        import android.content.res.ColorStateList;
        import android.graphics.ColorFilter;
        import android.graphics.drawable.Drawable;
        import android.widget.ImageView;
        import android.widget.TextView;
        import android.view.View;
        class MessageMenuCard {
            static final int ARROW_TOP=-2, ARROW_BOTTOM=-3;
            static void background(View v, Drawable d){v.setBackground(d);}
        """ + menu[menu.index("private static boolean neutral(int color)"):]
    sources.update({
        "com/tencent/mm/ui/chatting/presenter/p.java": "package com.tencent.mm.ui.chatting.presenter; public class p {}",
        "com/tencent/mm/ui/chatting/gallery/FinderFeedHistoryListUI.java": "package com.tencent.mm.ui.chatting.gallery; public class FinderFeedHistoryListUI extends android.app.Activity {}",
        "com/tencent/mm/ui/chatting/search/multi/FTSChattingConvMultiTabUI.java": "package com.tencent.mm.ui.chatting.search.multi; public class FTSChattingConvMultiTabUI extends android.app.Activity {}",
        "com/tencent/mm/ui/chatting/gallery/MediaHistoryListUI.java": "package com.tencent.mm.ui.chatting.gallery; public class MediaHistoryListUI extends android.app.Activity {}",
        "com/tencent/mm/chatroom/ui/SelectDateUI.java": "package com.tencent.mm.chatroom.ui; public class SelectDateUI extends android.app.Activity {}",
        "com/tencent/mm/plugin/setting/ui/setting_new/SearchSettingsUI.java": "package com.tencent.mm.plugin.setting.ui.setting_new; public class SearchSettingsUI extends android.app.Activity {}",
        "com/tencent/mm/ui/AlbumUI.java": "package com.tencent.mm.ui; public class AlbumUI extends android.app.Activity {}",
        "com/tencent/mm/ui/contact/GroupCardSelectUI.java": "package com.tencent.mm.ui.contact; public class GroupCardSelectUI extends android.app.Activity {}",
        "com/tencent/mm/plugin/sns/ui/SnsUserUI.java": "package com.tencent.mm.plugin.sns.ui; public class SnsUserUI extends android.app.Activity {}",
        "com/tencent/mm/plugin/profile/ui/mod/ContactAssembleModRemarkUI.java": "package com.tencent.mm.plugin.profile.ui.mod; public class ContactAssembleModRemarkUI extends android.app.Activity {}",
        "android/content/Intent.java": """package android.content;
            public class Intent {
                public int getIntExtra(String key,int fallback){return fallback;}
                public boolean getBooleanExtra(String key,boolean fallback){return fallback;}
            }""",
        "android/view/WindowInsets.java": """package android.view;
            public class WindowInsets {
                public boolean ime; public int buttons;
                public boolean isVisible(int type){return ime;}
                public Insets getInsets(int type){return new Insets(buttons);}
                public static class Insets { public int bottom; Insets(int b){bottom=b;} }
                public static class Type { public static int ime(){return 1;} public static int tappableElement(){return 2;} }
            }""",
        "dev/weliquid/feature/GlobalBackgroundFeature.java": """package dev.weliquid.feature;
            class GlobalBackgroundFeature { static boolean transparentStatusBar(){return true;} }""",
        "dev/weliquid/feature/SystemBarsCoordinator.java": """package dev.weliquid.feature;
            class SystemBarsCoordinator { static void recheckProfileBottom(android.view.Window w,android.view.View v){} }""",
        "com/tencent/mm/plugin/fts/ui/FTSMainUI.java": """package com.tencent.mm.plugin.fts.ui;
            public class FTSMainUI extends android.app.Activity {}""",
        "com/tencent/mm/plugin/fts/ui/FTSDetailUI.java": """package com.tencent.mm.plugin.fts.ui;
            public class FTSDetailUI extends android.app.Activity {
                public android.content.Intent getIntent() {
                    return new android.content.Intent() {
                        public int getIntExtra(String key, int fallback) {
                            return key.equals("detail_type") ? -4 : fallback;
                        }
                    };
                }
            }""",
        "com/tencent/mm/plugin/fav/ui/FavoriteIndexUI.java": """package com.tencent.mm.plugin.fav.ui;
            public class FavoriteIndexUI extends android.app.Activity {}""",
        "com/tencent/mm/plugin/sns/ui/SnsMsgUIWithRelevance.java": """package com.tencent.mm.plugin.sns.ui;
            public class SnsMsgUIWithRelevance extends android.app.Activity {}""",
        "com/tencent/mm/ui/contact/ChatroomContactUI.java": """package com.tencent.mm.ui.contact;
            public class ChatroomContactUI extends android.app.Activity {}""",
    })
    with tempfile.TemporaryDirectory(prefix="weliquid-secondary-cards-") as temporary:
        base = Path(temporary)
        src, classes = base / "src", base / "classes"
        classes.mkdir()
        for name, value in sources.items():
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(value, encoding="utf-8")
        production = ROOT / "app/src/main/java/dev/weliquid/feature"
        files = sorted(src.rglob("*.java")) + [
            production / "DiscoverPageCards.java",
            production / "SecondaryWallpaper.java",
            production / "ChatMediaOverlay.java",
            ROOT / "scripts/tests/secondary-cards/dev/weliquid/feature/SecondaryCardsChecks.java",
        ]
        subprocess.run([str(args.jdk / "bin/javac.exe"), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], check=True)
        subprocess.run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.feature.SecondaryCardsChecks"], check=True)


if __name__ == "__main__":
    main()
