package dev.weliquid.feature;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;
import java.lang.reflect.Method;

/** ChatFooter's hold-to-talk popup (c7u). The host still draws the waveform and gesture states. */
final class VoiceRecordingGlass extends PopupGlassSurface {
    private static final int BUBBLE = 0x7f094c28, WAVE = 0x7f094c2d;
    private static final int RING = 0x7f094c1b, SEND = 0x7f094c4a, LABEL = 0x7f094c27;
    private static final String MATERIAL = "chat_voice";
    private final View view;
    private final MessageMenuCard.Saved saved;
    private final Rect viewport = new Rect();
    private final Path mask = new Path(), arc = new Path();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private Method angle, progress, width;
    private Paint snapshot;

    static boolean enabled() {
        return ChatGlassSurface.mode(MATERIAL) != ChatGlassSurface.PLAIN;
    }

    static void install(View content, Window host) {
        if (!(content.findViewById(BUBBLE) instanceof ViewGroup bubble)
                || bubble.getBackground() instanceof VoiceRecordingGlass || bubble.getBackground() == null) return;
        View wave = bubble.findViewById(WAVE), ring = content.findViewById(RING), send = content.findViewById(SEND);
        if (wave == null || !"com.tencent.mm.transvoice.ui.SoundWaveView".equals(wave.getClass().getName())
                || ring == null || !"com.tencent.mm.transvoice.ui.RingView".equals(ring.getClass().getName())
                || send == null || !(content.findViewById(LABEL) instanceof TextView)) return;

        VoiceRecordingGlass[] parts = {
                new VoiceRecordingGlass(bubble, host), new VoiceRecordingGlass(ring, host),
                new VoiceRecordingGlass(send, host)
        };
        // One still frame for the whole gesture, including the transition to transcription.
        SheetGlassSurface.capture(content, host, true, paint -> {
            for (VoiceRecordingGlass part : parts) {
                if (part.view.getBackground() != part) continue;
                part.snapshot = paint;
                part.invalidateBackdrop();
            }
        });
    }

    private VoiceRecordingGlass(View view, Window host) {
        super(view, host.getDecorView());
        this.view = view;
        saved = new MessageMenuCard.Saved(view);
        density = view.getResources().getDisplayMetrics().density;
        material(MATERIAL);
        configure(SettingsTheme.isDark(view.getContext()), density);
        if (view.getId() == RING) {
            try {
                angle = view.getClass().getMethod("getStartAngle");
                progress = view.getClass().getMethod("getProgress");
                width = view.getClass().getMethod("getRoundWidth");
            } catch (ReflectiveOperationException unavailable) {
                dispose();
                return;
            }
        }
        minimumOpacity(view.getId() == BUBBLE ? 64 : 58);
        saved.setBackground(this);
        ActionSheet.onDetach(view, () -> {
            saved.restore();
            snapshot = null;
            dispose();
        });
    }

    @Override public boolean isStateful() { return saved.original != null && saved.original.isStateful(); }

    @Override protected boolean onStateChange(int[] state) {
        return saved.original != null && saved.original.setState(state);
    }

    @Override boolean record(View root, RecordingCanvas canvas) {
        if (snapshot == null) return false;
        canvas.drawPaint(snapshot);
        return true;
    }

    @Override Rect surfaceBounds() { return view.getId() == BUBBLE ? getBounds() : viewport; }

    @Override public void draw(Canvas canvas) {
        if (snapshot == null || !canvas.isHardwareAccelerated()) {
            drawOriginal(canvas);
            return;
        }
        if (view.getId() == BUBBLE) {
            // Read the active selector on every state transition, including red slide-to-cancel.
            Drawable fill = saved.original.getCurrent();
            if (!(fill instanceof GradientDrawable gradient) || gradient.getColor() == null) {
                drawOriginal(canvas);
                return;
            }
            ColorStateList colors = gradient.getColor();
            shape(colors.getColorForState(getState(), colors.getDefaultColor()), gradient.getCornerRadius());
            super.draw(canvas);
            return;
        }
        // WeChat clips 1200/1376dp circles into short strips. Limit recording to the visible area.
        if (!view.getLocalVisibleRect(viewport)) return;
        mask.rewind();
        if (view.getId() == RING) {
            if (!ringMask()) return;
            shape(0xff242833, 0f);
        } else {
            mask.addOval(0, 0, view.getWidth(), view.getHeight(), Path.Direction.CW);
            shape(0xffe8ebf0, 0f);
        }
        int save = canvas.save();
        canvas.clipPath(mask);
        super.draw(canvas);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * density);
        stroke.setColor(0x68ffffff);
        canvas.drawPath(mask, stroke);
        canvas.restoreToCount(save);
    }

    private void drawOriginal(Canvas canvas) {
        if (saved.original == null) return;
        saved.original.setBounds(getBounds());
        saved.original.draw(canvas);
    }

    private boolean ringMask() {
        try {
            float start = (float) angle.invoke(view);
            float sweep = (float) progress.invoke(view) * 3.6f;
            int thickness = (int) width.invoke(view);
            if (sweep <= 0 || thickness <= 0) return false;
            float inset = thickness / 2 + 1;
            float end = 2 * (view.getWidth() / 2) - inset;
            arc.rewind();
            arc.addArc(inset, inset, end, end, start, sweep);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeWidth(thickness);
            return stroke.getFillPath(arc, mask);
        } catch (ReflectiveOperationException unavailable) {
            return false;
        }
    }
}
