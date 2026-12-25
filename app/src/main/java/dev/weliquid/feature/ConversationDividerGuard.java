package dev.weliquid.feature;

import android.graphics.Paint;
import android.view.View;
import android.widget.ListView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.WeakHashMap;

/** Shares suppression of the conversation list's action-bar hairline on the UI thread. */
final class ConversationDividerGuard {
    private static final WeakHashMap<View, Divider> DIVIDERS = new WeakHashMap<>();

    private WeakReference<View> listRef;
    private Divider divider;

    boolean hide(View list) {
        if (listRef == null || listRef.get() != list) {
            restore();
            divider = DIVIDERS.computeIfAbsent(list, Divider::new);
            divider.owners++;
            listRef = new WeakReference<>(list);
        }
        return divider.hide(list);
    }

    void restore() {
        if (divider == null) return;
        View list = listRef.get();
        if (--divider.owners == 0) {
            boolean changed = divider.restoreAlpha();
            if (list != null) {
                DIVIDERS.remove(list);
                if (changed) list.invalidate();
            }
        }
        divider = null;
        listRef = null;
    }

    private static final class Divider {
        private final Field field;
        private final boolean replaceable;
        private Paint paint;
        private int nativeAlpha;
        private int owners;

        Divider(View list) {
            field = dividerField(list);
            replaceable = field != null && !Modifier.isFinal(field.getModifiers());
            paint = readPaint(field, list);
        }

        boolean hide(View list) {
            boolean changed = false;
            if (replaceable) {
                Paint current = readPaint(field, list);
                if (paint != current) {
                    changed = restoreAlpha();
                    paint = current;
                }
            }
            int alpha = paint == null ? 0 : paint.getAlpha();
            if (alpha != 0) {
                nativeAlpha = alpha;
                paint.setAlpha(0);
                changed = true;
            }
            if (changed) list.invalidate();
            return changed;
        }

        boolean restoreAlpha() {
            boolean changed = nativeAlpha != 0 && paint != null && paint.getAlpha() == 0;
            if (changed) paint.setAlpha(nativeAlpha);
            nativeAlpha = 0;
            return changed;
        }
    }

    private static Field dividerField(View list) {
        Field fixed = null, mutable = null;
        boolean ambiguousMutable = false;
        try {
            for (Class<?> type = list.getClass(); type != null && type != ListView.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    int modifiers = field.getModifiers();
                    if (field.getType() != Paint.class || Modifier.isStatic(modifiers)) continue;
                    field.setAccessible(true);
                    if (readPaint(field, list) == null) continue;
                    if (Modifier.isFinal(modifiers)) {
                        if (fixed != null) return null;
                        fixed = field;
                    } else {
                        ambiguousMutable |= mutable != null;
                        mutable = field;
                    }
                }
            }
        } catch (RuntimeException error) {
            return null;
        }
        // Older hosts use a final Paint. In newer hosts, require an unambiguous mutable stroke.
        return fixed != null ? fixed : ambiguousMutable ? null : mutable;
    }

    private static Paint readPaint(Field field, View list) {
        if (field == null) return null;
        try {
            Paint value = (Paint) field.get(list);
            return value != null && value.getStrokeWidth() > 0f ? value : null;
        } catch (IllegalAccessException | RuntimeException error) {
            return null;
        }
    }
}
