"""WeChat system chooser caller isolation, material ownership and failure restore."""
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

    replace("android/app/Activity.java", "public boolean multiWindow;",
            'public String launchedFrom = "com.tencent.mm"; public String getLaunchedFromPackage(){return launchedFrom;} public boolean multiWindow;')
    replace("android/content/res/Configuration.java", "public int uiMode",
            "public static final int UI_MODE_NIGHT_MASK=0x30, UI_MODE_NIGHT_YES=0x20; public int uiMode")
    replace("android/content/res/Resources.java", "public Configuration getConfiguration()",
            'public int getIdentifier(String name,String type,String pkg){return name.equals("bottom_sheet_view")?10:name.equals("contentPanel")?11:0;} public Configuration getConfiguration()')
    replace("android/graphics/drawable/GradientDrawable.java", "public int color;", """
        public enum Orientation { TL_BR }
        public GradientDrawable(){}
        public GradientDrawable(Orientation orientation,int[] colors){}
        public void setStroke(int width,int color){}
        public int color;""")
    replace("android/view/View.java", "public View(Context c)", """
        public static Object testRoot;
        public Object getViewRootImpl(){return testRoot;}
        public boolean isShown(){return getVisibility()==VISIBLE && (!(parent instanceof View) || ((View)parent).isShown());}
        public View(Context c)""")
    sources["com/android/intentresolver/ChooserActivity.java"] = """package com.android.intentresolver;
        public class ChooserActivity extends android.app.Activity {
            @Override public String getPackageName(){return "com.android.intentresolver";}
        }"""
    with tempfile.TemporaryDirectory(prefix="weliquid-resolver-") as temporary:
        base = Path(temporary)
        src, classes = base / "src", base / "classes"
        classes.mkdir()
        for name, value in sources.items():
            target = src / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(value, encoding="utf-8")
        files = sorted(src.rglob("*.java")) + [
            ROOT / "app/src/main/java/dev/weliquid/feature/DiscoverPageCards.java",
            ROOT / "app/src/main/java/dev/weliquid/xposed/ResolverGlass.java",
            ROOT / "scripts/tests/resolver-glass/dev/weliquid/xposed/ResolverGlassChecks.java",
        ]
        subprocess.run([str(args.jdk / "bin/javac.exe"), "-encoding", "UTF-8", "-d", str(classes), *map(str, files)], check=True)
        subprocess.run([str(args.jdk / "bin/java.exe"), "-cp", str(classes), "dev.weliquid.xposed.ResolverGlassChecks"], check=True)


if __name__ == "__main__":
    main()
