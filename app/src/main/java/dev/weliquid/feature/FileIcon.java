package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;

import androidx.core.graphics.PathParser;

import java.lang.ref.WeakReference;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Objects;

/** SVG paths are shared, while each ImageView owns its bounds, alpha and filter. */
final class FileIcon extends Drawable {
    private static final Path SHEET = PathParser.createPathFromPathData(FileIconData.SHEET);
    private static final Path FOLD = PathParser.createPathFromPathData(FileIconData.FOLD);
    private static final EnumMap<FileIconData, Path> MARKS = new EnumMap<>(FileIconData.class);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mark;
    private final int width, height;
    final FileIconData data;
    private int alpha = 255;

    private FileIcon(FileIconData data, Drawable original) {
        this.data = data;
        width = original.getIntrinsicWidth();
        height = original.getIntrinsicHeight();
        mark = MARKS.computeIfAbsent(data, key -> {
            Path path = PathParser.createPathFromPathData(key.mark);
            path.setFillType(Path.FillType.EVEN_ODD);
            return path;
        });
    }

    static FileIconData resolve(String name) {
        if (name == null) return null;
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return null;
        if (dot >= 4 && name.regionMatches(true, dot - 4, ".apk", 0, 4)) {
            int i = dot + 1;
            while (i < name.length() && name.charAt(i) >= '0' && name.charAt(i) <= '9') i++;
            if (i == name.length()) return FileIconData.APK;
        }
        return FileIconData.forExtension(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int side = Math.min(bounds.width(), bounds.height());
        if (side <= 0) return;
        int save = canvas.save();
        canvas.translate(bounds.left + (bounds.width() - side) * .5f, bounds.top + (bounds.height() - side) * .5f);
        canvas.scale(side / 48f, side / 48f);
        paint.setColor(data.color);
        paint.setAlpha(alpha);
        canvas.drawPath(SHEET, paint);
        paint.setColor(0xFF000000);
        paint.setAlpha(Math.round(alpha * .13f));
        canvas.drawPath(FOLD, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(alpha);
        canvas.drawPath(mark, paint);
        canvas.restoreToCount(save);
    }

    @Override public int getIntrinsicWidth() { return width; }
    @Override public int getIntrinsicHeight() { return height; }
    @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    static final class Binding {
        private WeakReference<ImageView> target;
        private Drawable original;
        private FileIcon written;
        private String lastName;
        private boolean unsupported;

        /** The file card title may already be ellipsized. Read the same model that supplied its image. */
        void syncCard(View card) {
            if (unsupported) return;
            ImageView image = target == null ? null : target.get();
            if (image != null && image.getDrawable() == (written != null ? written : original)) return;
            try {
                Object model = card.getClass().getMethod("getViewModel").invoke(card);
                if (model == null) return;
                if (image == null) {
                    Object holder = card.getClass().getMethod("getHolder").invoke(card);
                    if (holder == null) return;
                    image = (ImageView) holder.getClass().getMethod("g").invoke(holder);
                }
                if (image == null || image.getDrawable() == null) return;
                // 8.0.76 Chatting[New]FileMvvmView binds o (thumbnail) or q (resource).
                Class<?> type = model.getClass();
                int id = type.getField("q").getInt(model);
                String name = null;
                if (id != 0 && type.getField("o").get(model) == null && generic(card, id)) {
                    name = (String) type.getField("i").get(model);
                }
                sync(image, name, false);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                restore();
                unsupported = true;
            }
        }

        private static boolean generic(View view, int id) {
            String entry = view.getResources().getResourceEntryName(id);
            return "unknown_default_light".equals(entry) || "unknown_default_dark".equals(entry);
        }

        // Receipt icons are set with setImageResource. When the framework exposes the
        // source ID, prefer WeChat's classification (e.g. MPEG transport stream vs TypeScript).
        private static boolean receiptPlaceholder(ImageView image) {
            int id;
            try {
                id = (int) image.getClass().getMethod("getSourceResId").invoke(image);
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                return true;
            }
            try {
                return id == 0 || generic(image, id);
            } catch (RuntimeException unknownResource) {
                return false;
            }
        }

        void syncReceipt(ImageView image, String name) {
            sync(image, name, true);
        }

        private void sync(ImageView image, String name, boolean receipt) {
            if (target == null || target.get() != image) {
                restore();
                target = new WeakReference<>(image);
            }
            Drawable current = image.getDrawable();
            if (current == (written == null ? original : written) && Objects.equals(name, lastName)) return;
            if (written == null || current != written) {
                original = current;
                written = null;
            }
            lastName = name;
            FileIconData data = resolve(name);
            if (receipt && data != null && original != null && written == null && !receiptPlaceholder(image)) return;
            if (original == null || data == null) {
                if (written != null) image.setImageDrawable(original);
                written = null;
            } else if (written == null || written.data != data) {
                written = new FileIcon(data, original);
                image.setImageDrawable(written);
            }
        }

        void restore() {
            ImageView image = target == null ? null : target.get();
            if (image != null && written != null && image.getDrawable() == written) image.setImageDrawable(original);
            target = null;
            original = written = null;
            lastName = null;
        }
    }
}
