"""Shared Android graphics and resource doubles for native file icons."""


def add_file_icons(sources):
    def append(path, code):
        sources[path] = sources[path].rstrip()[:-1] + code + "}"

    append("android/graphics/Path.java", """
        public enum FillType { EVEN_ODD }
        public void setFillType(FillType type) {}
    """)
    append("android/graphics/Canvas.java", "public void scale(float x,float y){}")
    append("android/graphics/drawable/Drawable.java", """
        public int getIntrinsicWidth(){return 48;}
        public int getAlpha(){return 255;}
    """)
    if "getIntrinsicHeight" not in sources["android/graphics/drawable/Drawable.java"]:
        append("android/graphics/drawable/Drawable.java", "public int getIntrinsicHeight(){return 48;}")
    append("android/content/res/Resources.java", """
        public String getResourceEntryName(int id) {
            return switch (id) {
                case 1 -> "unknown_default_light";
                case 2 -> "unknown_default_dark";
                case 3 -> "unknown_expired_light";
                case 4 -> "unknown_transmitting_dark";
                default -> "word_default_dark";
            };
        }
    """)
    sources["androidx/core/graphics/PathParser.java"] = """package androidx.core.graphics;
        public class PathParser {
            public static android.graphics.Path createPathFromPathData(String data) {
                if (!data.startsWith("M")) throw new AssertionError(data);
                return new android.graphics.Path();
            }
        }"""
