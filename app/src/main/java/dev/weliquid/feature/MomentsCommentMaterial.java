package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/** No sampled scene exists on a plain post: use tonal separation and a quiet rim. */
final class MomentsCommentMaterial {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF edge = new RectF(), cached = new RectF();
    private LinearGradient fill;
    private boolean night;

    void draw(Canvas canvas, RectF rect, float dp, boolean dark) {
        if (fill == null || !cached.equals(rect) || night != dark) {
            cached.set(rect); night = dark;
            fill = new LinearGradient(0, rect.top, 0, rect.bottom,
                    dark ? 0xff303238 : 0xfff7f8fa,
                    dark ? 0xff292b30 : 0xfff2f4f7, Shader.TileMode.CLAMP);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(fill);
        canvas.drawRoundRect(rect, 12 * dp, 12 * dp, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.65f * dp);
        paint.setColor(dark ? 0xff3d4148 : 0xffe8ebf0);
        edge.set(rect); edge.inset(.325f * dp, .325f * dp);
        canvas.drawRoundRect(edge, 12 * dp, 12 * dp, paint);
        paint.setStyle(Paint.Style.FILL);
    }
}
