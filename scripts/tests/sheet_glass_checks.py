"""Exercise the actual cross-window sheet and popup with a counting PixelCopy double."""
import argparse
from pathlib import Path
import runpy
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
FEATURE = ROOT / "app/src/main/java/dev/weliquid/feature"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path, required=True)
    args = parser.parse_args()
    sources = runpy.run_path(str(Path(__file__).with_name("message_menu_card_checks.py")))["SOURCES"]
    del sources["dev/weliquid/feature/PopupGlassSurface.java"]

    def extend(name, methods):
        sources[name] = sources[name].rstrip()[:-1] + methods + "}"

    extend("android/view/View.java", """
        public float getX(){return 0;} public float getY(){return 0;}
        public int getScrollX(){return 0;} public int getScrollY(){return 0;}
        public void postOnAnimation(Runnable r){r.run();}
        public android.os.Handler getHandler(){return null;}
        public boolean isShown(){return true;}
    """)
    extend("android/graphics/Rect.java", "public void set(Rect r){left=r.left;top=r.top;right=r.right;bottom=r.bottom;}")
    extend("android/graphics/RectF.java", "public float width(){return right-left;}")
    extend("android/graphics/Canvas.java", "public int saveLayerAlpha(RectF r,int a){return save();}public void drawPaint(Paint p){}")
    extend("android/graphics/Paint.java", "public static final int FILTER_BITMAP_FLAG=2;")
    extend("android/graphics/Bitmap.java", "public int getWidth(){return width;}public int getHeight(){return height;}")
    sources["android/graphics/Matrix.java"] = "package android.graphics;public class Matrix {public void setScale(float x,float y){}}"
    sources["android/graphics/BitmapShader.java"] = """package android.graphics;
        public class BitmapShader extends Shader {
            public BitmapShader(Bitmap b,TileMode x,TileMode y){} public void setLocalMatrix(Matrix m){}
        }"""
    sources["android/view/PixelCopy.java"] = """package android.view;
        public class PixelCopy {
            public static int requests;
            public static final int SUCCESS=0;
            public static void request(Window host,android.graphics.Rect r,android.graphics.Bitmap b,
                    java.util.function.IntConsumer cb,android.os.Handler h){requests++;cb.accept(SUCCESS);}
        }"""
    sources["dev/weliquid/feature/LiquidGlassDecoration.java"] = """package dev.weliquid.feature;
        class LiquidGlassDecoration {void highlight(Object... args){} void release(){}}"""
    extend("dev/weliquid/feature/LiquidGlassLayer.java", """
        static float blur; static boolean liquid; static int opacity;
        static int tintAlpha(int o,boolean l,float b){opacity=o;liquid=l;blur=b;return o;}
        boolean drawRecordedBackground(Object... args){return true;} void release(){}
    """)
    sources["dev/weliquid/feature/SheetChecks.java"] = """package dev.weliquid.feature;
        import android.view.*;
        public class SheetChecks {
            public static void main(String[] args) {
                var context = new android.content.Context();
                View source = new View(context), panel = new View(context);
                source.layout(0,0,400,900);panel.layout(0,0,240,180);
                for (int mode=0;mode<=3;mode++) {
                    ChatGlassSurface.mode=mode%3;
                    ChatGlassSurface.blurDp=5;
                    ChatGlassSurface.opacity=9;
                    PixelCopy.requests=0;
                    SheetGlassSurface sheet=new SheetGlassSurface(panel,new Window(source),
                            mode==3 ? "message_menu" : "message_delete",false,2f);
                    sheet.setBounds(0,0,240,180);
                    sheet.draw(new android.graphics.Canvas());
                    sheet.draw(new android.graphics.Canvas());
                    assert PixelCopy.requests==(mode==0?0:1);
                    if(mode!=0){
                        assert LiquidGlassLayer.liquid==(mode!=1);
                        assert LiquidGlassLayer.blur==(mode==3?24f:10f);
                        assert LiquidGlassLayer.opacity==(mode==3?24:9);
                    }
                    sheet.dispose();
                }
                System.out.println("PASS deletion surfaces and menu defaults, including snapshot counts");
            }
        }"""
    assert 'new InteractionGlass.Card(card, host, "message_delete")' in (FEATURE / "ActionSheet.java").read_text("utf-8")
    assert '"message_delete"' in (FEATURE / "GlassMaterialSettings.java").read_text("utf-8")
    assert 'componentMaterialLink("message_delete"' in (FEATURE.parent / "compose/SettingsSpec.kt").read_text("utf-8")
    with tempfile.TemporaryDirectory(prefix="weliquid-sheets-") as tmp:
        root = Path(tmp)
        for name, source in sources.items():
            file = root / name
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(source, encoding="utf-8")
        files = [*root.rglob("*.java"), FEATURE / "PopupGlassSurface.java", FEATURE / "SheetGlassSurface.java"]
        ext = ".exe" if (args.jdk / "bin/java.exe").exists() else ""
        subprocess.run([args.jdk / f"bin/javac{ext}", "-J-Duser.language=en", "-encoding", "UTF-8",
                        "-d", root, *files], check=True)
        subprocess.run([args.jdk / f"bin/java{ext}", "-ea", "-cp", root, "dev.weliquid.feature.SheetChecks"], check=True)


if __name__ == "__main__":
    main()
