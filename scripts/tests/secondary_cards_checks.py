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

    replace("dev/weliquid/feature/WallpaperGlass.java",
            "class SecondaryWallpaper { static void attach(android.app.Activity activity) {} static void attachEmbedded(View view) {} }", "")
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
        private final Map<Integer,Object> keyedTags = new HashMap<>();
        public void setTag(int key,Object value){keyedTags.put(key,value);}
        public Object getTag(int key){return keyedTags.get(key);}
        public void invalidate(){}
        public boolean isShown(){return getVisibility()==VISIBLE && (!(parent instanceof View) || ((View)parent).isShown());}
        public android.view.WindowInsets testInsets = new android.view.WindowInsets();
        public android.view.WindowInsets getRootWindowInsets(){return getRootView().testInsets;}
        public View(Context c)""")
    sources.update({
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
            ROOT / "scripts/tests/secondary-cards/dev/weliquid/feature/SecondaryCardsChecks.java",
        ]
        subprocess.run([str(args.jdk / "bin/javac.exe"), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], check=True)
        subprocess.run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.feature.SecondaryCardsChecks"], check=True)


if __name__ == "__main__":
    main()
