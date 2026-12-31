"""Exercise MomentsHeader with the shared JVM View doubles. No APK or device."""
import argparse
from pathlib import Path
import runpy
import subprocess
import tempfile


HERE = Path(__file__).resolve().parent
FEATURE = HERE.parents[2] / "app/src/main/java/dev/weliquid/feature"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path)
    jdk = parser.parse_args().jdk
    javac = jdk / "bin/javac.exe" if jdk else "javac"
    java = jdk / "bin/java.exe" if jdk else "java"
    shared = runpy.run_path(str(HERE.parent / "chat-header-toolbar-checks.py"))["SOURCES"]
    sources = {k: v for k, v in shared.items() if k.startswith("android/")}
    sources["android/view/Gravity.java"] = sources["android/view/Gravity.java"].replace(
        "CENTER=17", "CENTER=17,LEFT=3")
    sources["android/view/View.java"] = sources["android/view/View.java"].replace(
        "public View(Context c)", """
        public static final int TEXT_ALIGNMENT_GRAVITY = 1;
        private int alignment;
        public void setTextAlignment(int a){alignment=a;}
        public int getTextAlignment(){return alignment;}
        public float getY(){return getTop()+getTranslationY();}
        public View(Context c)""")
    sources["android/widget/TextView.java"] = sources["android/widget/TextView.java"].replace(
        "public void setGravity(int value){}",
        "private int g; public void setGravity(int value){g=value;} public int getGravity(){return g;}")
    sources["dev/weliquid/feature/HeaderChecks.java"] = """
        package dev.weliquid.feature;
        import android.content.Context;
        import android.view.View;
        import android.widget.FrameLayout;
        import android.widget.TextView;

        class SnsImproveCoverLayout extends View {
            SnsImproveCoverLayout(Context c) { super(c); }
        }
        class MomentsTopBarCards {
            static View findToolbar(View root) { return root.findViewById(42); }
        }
        public class HeaderChecks {
            static final Context context = new Context();
            static final FrameLayout panel = new FrameLayout(context);
            static <T extends View> T add(T v, int id, int top, int height) {
                v.setId(id);
                panel.addView(v);
                v.layout(200, top, 300, top+height);
                return v;
            }
            public static void main(String[] args) {
                FrameLayout list = new FrameLayout(context), row = new FrameLayout(context);
                list.addView(row, new FrameLayout.LayoutParams(400, 345));
                var lp = new FrameLayout.LayoutParams(400, 330);
                lp.topMargin = 5;
                lp.bottomMargin = 10;
                row.addView(panel, lp);
                panel.setId(0x7f094ce1);
                panel.layout(0, 5, 400, 335);
                add(new View(context), 42, 0, 45);
                add(new SnsImproveCoverLayout(context), 0x7f093893, 0, 220);
                add(new View(context), 0x7f09388f, 0, 220);
                View avatar = add(new View(context), 0x7f0906e8, 200, 60);
                TextView name = add(new TextView(context), 0x7f095cc1, 205, 32);
                View hint = add(new View(context), 0x7f09389e, 264, 60);
                hint.setTranslationY(3);
                name.setTranslationY(5);
                avatar.setTranslationY(2);
                MomentsHeader header = new MomentsHeader(list);
                assert header.update(true, 1);
                assert lp.topMargin + avatar.getY() == 60 : "profile pinned below toolbar";
                assert name.getY() >= avatar.getY()+avatar.getHeight();
                assert hint.getY() >= name.getY()+name.getHeight() : "unread banner overlaps";
                assert hint.getY()+hint.getHeight() <= panel.getHeight() : "banner clipped";
                for (int i=0; i<20; i++) assert !header.update(true, 1) : "layout loop";
                hint.setVisibility(View.GONE);
                header.update(true, 1);
                assert lp.topMargin + avatar.getY() == 60;
                hint.setVisibility(View.VISIBLE);
                name.layout(200, 205, 300, 253);
                header.update(true, 1);
                assert hint.getY() >= name.getY()+name.getHeight() : "taller nickname overlaps";
                header.update(true, 2);
                assert lp.topMargin == -140 && hint.getTranslationY() == 3 : "left mode";
                header.update(true, 1);
                header.update(false, 1);
                assert lp.topMargin == 5 && lp.bottomMargin == 10;
                assert row.getLayoutParams().height == 345;
                assert avatar.getTranslationY() == 2 && name.getTranslationY() == 5;
                assert hint.getTranslationY() == 3;
                System.out.println("PASS MomentsHeader spacing, stable frames, mode switch and restore");
            }
        }
    """
    with tempfile.TemporaryDirectory() as temp:
        out = Path(temp)
        for name, content in sources.items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", ".", "-sourcepath", ".",
                        str(FEATURE / "MomentsHeader.java"), "dev/weliquid/feature/HeaderChecks.java"],
                       cwd=out, check=True)
        subprocess.run([java, "-ea", "dev.weliquid.feature.HeaderChecks"], cwd=out, check=True)


if __name__ == "__main__":
    main()
