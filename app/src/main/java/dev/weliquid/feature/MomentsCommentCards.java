package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ClickableSpan;
import android.text.style.StyleSpan;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.IdentityHashMap;
import java.util.HashMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Restyles native comment views: never replaces the adapter, actions or emoji spans. */
final class MomentsCommentCards {
    private static final java.util.WeakHashMap<TextView, java.lang.ref.WeakReference<TextState>> nativeTexts = new java.util.WeakHashMap<>();
    static void init(ClassLoader loader) {
        try {
            Class<?> type = Class.forName("com.tencent.mm.plugin.sns.ui.improve.view.ImproveTextView", false, loader);
            // Format before the host measures/caches the native text, never after its layout.
            dev.weliquid.xposed.XposedBridge.hookAllMethods(type, "b", new dev.weliquid.xposed.XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (!(p.thisObject instanceof TextView text) || p.args.length != 2
                            || !(p.args[0] instanceof CharSequence value) || value.length() == 0) return;
                    var ref = nativeTexts.get(text);
                    TextState state = ref == null ? null : ref.get();
                    if (state == null || state.changing) return;
                    state.nativeText = value instanceof Spanned ? new android.text.SpannedString(value) : value;
                    p.args[0] = format(state.nativeText, state.author, state);
                    state.changing = true;
                    p.setObjectExtra("weliquid.comment.state", state);
                }
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    Object value = p.getObjectExtra("weliquid.comment.state");
                    if (!(value instanceof TextState state)) return;
                    state.changing = false;
                    state.written = state.view.getText();
                    state.dirty = false;
                }
            });
        } catch (ReflectiveOperationException | LinkageError error) {
            NavigationBarFeature.log("朋友圈原生评论绑定未适配 " + error.getClass().getSimpleName());
        }
    }
    private final ViewGroup host;
    private final boolean dark;
    private final IdentityHashMap<View, Tile> tiles = new IdentityHashMap<>();
    private final HashMap<String, Tile> ids = new HashMap<>();
    private int generation;
    private ViewGroup.MarginLayoutParams shiftedParams;
    private int nativeStart, appliedStart;
    private boolean relativeStart;
    private final java.util.ArrayList<ViewGroup> unclipped = new java.util.ArrayList<>();
    private final java.util.ArrayList<Boolean> nativeClipping = new java.util.ArrayList<>();
    private Drawable nativeBackdrop;
    private final Drawable backdrop = new Drawable() {
        private final RectF bounds = new RectF();
        @Override public void draw(Canvas canvas) {
            for (int i = 0; i < host.getChildCount(); i++) {
                Tile tile = tiles.get(host.getChildAt(i));
                if (tile == null || tile.background.joinTop || tile.view.getVisibility() != View.VISIBLE) continue;
                CommentSurface surface = tile.background;
                View last = surface.groupLast == null ? tile.view : surface.groupLast;
                bounds.set(tile.view.getLeft(), tile.view.getTop() + 3 * surface.dp,
                        tile.view.getRight(), last.getBottom() - 3 * surface.dp);
                surface.drawGlass(canvas, bounds);
            }
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    };

    MomentsCommentCards(ViewGroup host, boolean dark) {
        this.host = host;
        this.dark = dark;
    }

    boolean isFor(ViewGroup host) { return this.host == host; }

    void shiftLeftWithin(ViewGroup post) {
        if (!(host.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params)) return;
        if (shiftedParams != params) {
            restorePosition();
            shiftedParams = params;
            relativeStart = params.isMarginRelative();
            nativeStart = relativeStart ? params.getMarginStart() : params.leftMargin;
            appliedStart = nativeStart;
        }
        int current = relativeStart ? params.getMarginStart() : params.leftMargin;
        if (current != appliedStart) nativeStart = current;
        appliedStart = nativeStart - Math.round(12 * host.getResources().getDisplayMetrics().density);
        if (current != appliedStart) {
            if (relativeStart) params.setMarginStart(appliedStart);
            else params.leftMargin = appliedStart;
            host.setLayoutParams(params);
        }
        // Extend the measured card, rather than translating text outside its hit box.
        // Ancestors in the native content column otherwise clip its left edge.
        View parent = host.getParent() instanceof View ? (View) host.getParent() : null;
        while (parent instanceof ViewGroup group && group != post) {
            if (!unclipped.contains(group)) {
                unclipped.add(group); nativeClipping.add(group.getClipChildren());
            }
            if (group.getClipChildren()) group.setClipChildren(false);
            parent = group.getParent() instanceof View ? (View) group.getParent() : null;
        }
    }

    private void restorePosition() {
        if (shiftedParams != null && host.getLayoutParams() == shiftedParams) {
            int current = relativeStart ? shiftedParams.getMarginStart() : shiftedParams.leftMargin;
            if (current == appliedStart) {
                if (relativeStart) shiftedParams.setMarginStart(nativeStart);
                else shiftedParams.leftMargin = nativeStart;
                host.setLayoutParams(shiftedParams);
            }
        }
        shiftedParams = null;
        for (int i = 0; i < unclipped.size(); i++)
            unclipped.get(i).setClipChildren(nativeClipping.get(i));
        unclipped.clear(); nativeClipping.clear();
    }

    void sync() {
        if (host.getBackground() != backdrop) {
            nativeBackdrop = host.getBackground();
            host.setBackground(backdrop);
        }
        generation++;
        String owner = NativeComment.owner(host);
        boolean rebuild = host.getChildCount() != tiles.size();
        for (int i = 0; i < host.getChildCount(); i++) {
            View child = host.getChildAt(i);
            Tile tile = tiles.get(child);
            if (tile == null) { tile = new Tile(child); tiles.put(child, tile); rebuild = true; }
            tile.seen = generation;
            NativeComment data = NativeComment.read(child, tile.data);
            if (data != tile.data) { tile.data = data; rebuild = true; }
        }
        if (rebuild) {
            ids.clear();
            for (int i = 0; i < host.getChildCount(); i++) {
                Tile tile = tiles.get(host.getChildAt(i));
                if (!tile.data.id.isEmpty()) ids.put(tile.data.id, tile);
            }
        }
        for (int i = 0; i < host.getChildCount(); i++) {
            Tile tile = tiles.get(host.getChildAt(i));
            int depth = 0;
            Tile parent = ids.get(tile.data.parent);
            Tile firstParent = parent;
            Tile root = tile;
            while (parent != null && parent != tile && depth < host.getChildCount()) {
                depth++;
                root = parent;
                parent = ids.get(parent.data.parent);
                if (parent == firstParent) break;
            }
            if (depth == 0 && tile.data.reply) depth = 1;
            tile.root = root;
            tile.depth = Math.min(depth, 2);
        }
        Tile previous = null;
        for (int i = 0; i < host.getChildCount(); i++) {
            Tile tile = tiles.get(host.getChildAt(i));
            Tile next = i + 1 < host.getChildCount() ? tiles.get(host.getChildAt(i + 1)) : null;
            boolean joined = tile.depth > 0 && previous != null && previous.root == tile.root;
            boolean joinBottom = next != null && next.depth > 0 && next.root == tile.root;
            if (tile.background.joinTop != joined || tile.background.joinBottom != joinBottom) {
                if (joined && !tile.background.joinTop) tile.background.releaseGlass();
                tile.background.joinTop = joined;
                tile.background.joinBottom = joinBottom;
                tile.background.invalidateSelf();
                backdrop.invalidateSelf();
            }
            tile.sync(!owner.isEmpty() && owner.equals(tile.data.user), tile.depth, joined);
            previous = tile;
        }
        // Share the full outer shape across contiguous rows, avoiding internal lens seams.
        for (int i = 0; i < host.getChildCount();) {
            int end = i;
            while (end + 1 < host.getChildCount() && tiles.get(host.getChildAt(end)).background.joinBottom) end++;
            View first = host.getChildAt(i), last = host.getChildAt(end);
            for (int j = i; j <= end; j++) {
                CommentSurface surface = tiles.get(host.getChildAt(j)).background;
                surface.groupFirst = first; surface.groupLast = last;
            }
            i = end + 1;
        }
        var iterator = tiles.values().iterator();
        while (iterator.hasNext()) {
            Tile tile = iterator.next();
            if (tile.seen == generation) continue;
            tile.restore();
            iterator.remove();
        }
    }

    void restore() {
        restorePosition();
        if (host.getBackground() == backdrop) host.setBackground(nativeBackdrop);
        for (Tile tile : tiles.values()) tile.restore();
        tiles.clear();
        ids.clear();
    }

    private final class Tile {
        final View view;
        Drawable original;
        final CommentSurface background;
        int left, top, right, bottom;
        final int inset, vertical;
        final IdentityHashMap<TextView, TextState> texts = new IdentityHashMap<>();
        int seen, textGeneration, depth;
        NativeComment data = NativeComment.EMPTY;
        Tile root;
        boolean author;
        boolean paddingApplied;
        int appliedLeft, appliedTop, appliedRight, appliedBottom;

        Tile(View view) {
            this.view = view;
            original = view.getBackground();
            float dp = view.getResources().getDisplayMetrics().density;
            inset = Math.round(16 * dp); vertical = Math.round(9 * dp);
            background = new CommentSurface(host, dp, dark);
        }

        private void capturePadding() {
            // Native binding preserves getPaddingRight() while resetting the other edges.
            // Only adopt edges it actually changed, or the module inset would accumulate.
            if (!paddingApplied || view.getPaddingLeft() != appliedLeft) left = view.getPaddingLeft();
            if (!paddingApplied || view.getPaddingTop() != appliedTop) top = view.getPaddingTop();
            if (!paddingApplied || view.getPaddingRight() != appliedRight) right = view.getPaddingRight();
            if (!paddingApplied || view.getPaddingBottom() != appliedBottom) bottom = view.getPaddingBottom();
        }

        void sync(boolean author, int depth, boolean separator) {
            boolean changedAuthor = this.author != author;
            this.author = author;
            capturePadding();
            if (view.getBackground() != background) {
                original = view.getBackground();
                view.setBackground(background);
            }
            float dp = view.getResources().getDisplayMetrics().density;
            int indent = Math.round(depth * 12 * dp);
            if (background.indent != indent || background.separator != separator || background.reply != (depth > 0)) {
                background.indent = indent;
                background.reply = depth > 0;
                background.separator = separator;
                background.invalidateSelf();
            }
            appliedLeft = left + inset + indent;
            appliedTop = top + vertical;
            appliedRight = right + Math.round(10 * dp);
            appliedBottom = bottom + vertical;
            paddingApplied = true;
            if (view.getPaddingLeft() != appliedLeft || view.getPaddingTop() != appliedTop
                    || view.getPaddingRight() != appliedRight || view.getPaddingBottom() != appliedBottom)
                view.setPadding(appliedLeft, appliedTop, appliedRight, appliedBottom);
            if (changedAuthor) for (TextState state : texts.values()) state.setAuthor(author);
            textGeneration++;
            visit(view, 0);
            var it = texts.values().iterator();
            while (it.hasNext()) {
                TextState state = it.next();
                if (state.seen == textGeneration) continue;
                state.restore(); it.remove();
            }
        }

        void visit(View child, int depth) {
            if (child instanceof TextView text) {
                TextState state = texts.get(text);
                if (state == null) { state = new TextState(text, author); texts.put(text, state); }
                state.apply();
                state.seen = textGeneration;
            } else if (depth < 5 && child instanceof ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) visit(group.getChildAt(i), depth + 1);
            }
        }

        void restore() {
            background.releaseGlass();
            for (TextState state : texts.values()) state.restore();
            texts.clear();
            // Restoring a padded drawable can itself reset all four edges.
            capturePadding();
            if (view.getBackground() == background) view.setBackground(original);
            if (view.getPaddingLeft() != left || view.getPaddingTop() != top
                    || view.getPaddingRight() != right || view.getPaddingBottom() != bottom)
                view.setPadding(left, top, right, bottom);
        }
    }

    private static final class TextState implements TextWatcher {
        final TextView view;
        CharSequence nativeText, written;
        boolean changing;
        boolean author;
        boolean dirty;
        int nativeBody, formattedBody;
        int seen;

        TextState(TextView view, boolean author) {
            this.view = view;
            this.author = author;
            nativeTexts.put(view, new java.lang.ref.WeakReference<>(this));
            view.addTextChangedListener(this);
            apply();
        }

        // An in-place body edit leaves our display header intact. Keep the original
        // colon, spacing and click spans for author changes and eventual recycling.
        private void captureBodyEdit() {
            if (!dirty || formattedBody == 0 || view.getText() != written) return;
            nativeText = new SpannableStringBuilder(nativeText, 0, nativeBody)
                    .append(written, formattedBody, written.length());
            dirty = false;
        }

        private void apply() {
            if (changing) return;
            if (dirty) captureBodyEdit();
            CharSequence text = view.getText();
            if (!dirty && text == written) return;
            dirty = false;
            // Snapshot Editable as well as all native ClickableSpan/ImageSpan instances.
            nativeText = text instanceof Spanned ? new android.text.SpannedString(text) : text;
            CharSequence formatted = format(nativeText, author, this);
            if (formatted == nativeText) { written = null; return; }
            changing = true;
            try { view.setText(formatted); written = view.getText(); }
            finally { changing = false; }
        }

        void setAuthor(boolean author) {
            if (this.author == author) return;
            captureBodyEdit();
            this.author = author;
            if (!dirty && view.getText() == written && nativeText != null) {
                changing = true;
                try { view.setText(nativeText); written = null; }
                finally { changing = false; }
            }
            apply();
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (!changing && (s != written || start < formattedBody)) formattedBody = 0;
        }
        @Override public void afterTextChanged(Editable s) {
            if (changing) return;
            // Do not recursively call setText while native setText is still dispatching
            // listeners. Its remaining work can overwrite the new layout/editor buffer.
            // The page pre-draw synchronizes once the native binding has completed.
            dirty = true;
        }

        void restore() {
            captureBodyEdit();
            nativeTexts.remove(view);
            view.removeTextChangedListener(this);
            if (!dirty && view.getText() == written && nativeText != null) view.setText(nativeText);
        }
    }

    /** Only split after a native clickable name; punctuation in the message is untouched. */
    static CharSequence format(CharSequence text) {
        return format(text, false);
    }

    static CharSequence format(CharSequence text, boolean author) {
        return format(text, author, null);
    }

    private static CharSequence format(CharSequence text, boolean author, TextState state) {
        if (state != null) state.formattedBody = 0;
        if (!(text instanceof Spanned spanned)) return text;
        ClickableSpan[] links = spanned.getSpans(0, text.length(), ClickableSpan.class);
        int nameEnd = -1;
        for (ClickableSpan link : links) {
            int start = spanned.getSpanStart(link), end = spanned.getSpanEnd(link);
            if (start == 0 && end > 0) nameEnd = end;
        }
        if (nameEnd < 0) return text;
        int split = nameEnd;
        // A native reply header can contain a second clickable nickname.
        for (ClickableSpan link : links) {
            int start = spanned.getSpanStart(link), end = spanned.getSpanEnd(link);
            if (start >= nameEnd && start - nameEnd <= 4 && end > split) {
                String separator = text.subSequence(nameEnd, start).toString().trim();
                if (separator.equals("回复") || separator.equals("回覆")) split = end;
            }
        }
        int colon = split;
        while (colon < text.length() && colon - split < 3 && text.charAt(colon) == ' ') colon++;
        if (colon >= text.length() || (text.charAt(colon) != ':' && text.charAt(colon) != '：')) return text;
        int body = colon + 1;
        while (body < text.length() && text.charAt(body) == ' ') body++;
        if (body >= text.length()) return text;
        SpannableStringBuilder result = new SpannableStringBuilder(text);
        result.replace(split, body, text.charAt(body) == '\n' || text.charAt(body) == '\r' ? "" : "\n");
        result.setSpan(new StyleSpan(Typeface.BOLD), 0, split, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (author) {
            result.insert(nameEnd, " 作者");
            result.setSpan(new AuthorBadge(), nameEnd, nameEnd + 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (state != null) {
            state.nativeBody = body;
            state.formattedBody = result.length() - (text.length() - body);
        }
        return result;
    }

    private static final class AuthorBadge extends ReplacementSpan {
        @Override public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            Paint ink = new Paint(p);
            ink.setTextSize(p.getTextSize() * .60f);
            ink.setTypeface(Typeface.DEFAULT);
            return (int) Math.ceil(ink.measureText("作者") + p.getTextSize() * .72f);
        }
        @Override public void draw(Canvas c, CharSequence text, int start, int end, float x,
                int top, int y, int bottom, Paint p) {
            Paint ink = new Paint(p);
            ink.setTextSize(p.getTextSize() * .60f);
            ink.setTypeface(Typeface.DEFAULT);
            float gap = p.getTextSize() * .14f, width = ink.measureText("作者") + gap * 2;
            float left = x + p.getTextSize() * .32f;
            Paint.FontMetrics nameMetrics = p.getFontMetrics();
            Paint.FontMetrics fm = ink.getFontMetrics();
            float centerY = y + (nameMetrics.ascent + nameMetrics.descent) * .5f;
            float baseline = centerY - (fm.ascent + fm.descent) * .5f;
            float t = baseline + fm.ascent - gap * .35f, b = baseline + fm.descent + gap * .35f;
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(Math.max(1, p.getTextSize() / 30));
            c.drawRoundRect(left, t, left + width, b, gap, gap, ink);
            ink.setStyle(Paint.Style.FILL);
            c.drawText("作者", left + gap, baseline, ink);
        }
    }

    /** Verified 8.0.76 schema; unknown schemas retain basic cards without guessing identities. */
    private static final class NativeComment {
        static final NativeComment EMPTY = new NativeComment("", "", "", false);
        final String id, parent, user;
        final boolean reply;
        NativeComment(String id, String parent, String user, boolean reply) {
            this.id = id; this.parent = parent; this.user = user; this.reply = reply;
        }
        private static final HashMap<Class<?>, Field[]> fields = new HashMap<>();
        private static final HashMap<Class<?>, Method> owners = new HashMap<>(), usernames = new HashMap<>();
        int shortId, shortParent;
        long longId, longParent;
        String target;
        static NativeComment read(View view, NativeComment previous) {
            if (!view.getClass().getName().equals("com.tencent.mm.plugin.sns.ui.improve.view.ImproveCommentView")) return EMPTY;
            try {
                Class<?> type = view.getClass();
                Field[] f = fields.get(type);
                if (f == null && !fields.containsKey(type)) {
                    try {
                        Field model = type.getDeclaredField("s");
                        Class<?> data = model.getType();
                        if (!data.getName().equals("a65.ha6")) throw new NoSuchFieldException();
                        f = new Field[]{model, data.getField("d"), data.getField("o"), data.getField("m"),
                                data.getField("n"), data.getField("r"), data.getField("q")};
                        if (f[1].getType() != String.class || f[2].getType() != String.class
                                || f[3].getType() != int.class || f[4].getType() != int.class
                                || f[5].getType() != long.class || f[6].getType() != long.class)
                            throw new NoSuchFieldException();
                        for (Field field : f) field.setAccessible(true);
                    } catch (ReflectiveOperationException | RuntimeException unavailable) { f = null; }
                    fields.put(type, f);
                }
                if (f == null) return EMPTY;
                Object model = f[0].get(view);
                if (model == null) return EMPTY;
                String user = (String)f[1].get(model), target = (String)f[2].get(model);
                int id = f[3].getInt(model), parent = f[4].getInt(model);
                long longId = f[5].getLong(model), longParent = f[6].getLong(model);
                user = user == null ? "" : user;
                if (previous != EMPTY && previous.shortId == id && previous.shortParent == parent
                        && previous.longId == longId && previous.longParent == longParent
                        && previous.user.equals(user) && java.util.Objects.equals(previous.target, target)) return previous;
                NativeComment result = new NativeComment(key(id, longId), key(parent, longParent), user,
                        parent != 0 || longParent != 0 || target != null && !target.isEmpty());
                result.shortId = id; result.shortParent = parent;
                result.longId = longId; result.longParent = longParent; result.target = target;
                return result;
            } catch (ReflectiveOperationException | RuntimeException unavailable) { return EMPTY; }
        }
        private static String key(int small, long large) {
            return small != 0 ? "i" + Integer.toUnsignedString(small) : large != 0 ? "l" + Long.toUnsignedString(large) : "";
        }
        static String owner(View host) {
            View current = host;
            for (int i = 0; i < 5 && current != null; i++) {
                if (current.getClass().getName().equals("com.tencent.mm.plugin.sns.ui.improve.view.ImproveInteractionLayout")) {
                    try {
                        Method getter = owners.get(current.getClass());
                        if (getter == null) {
                            getter = current.getClass().getMethod("getSnsInfo");
                            owners.put(current.getClass(), getter);
                        }
                        Object info = getter.invoke(current);
                        if (info == null) return "";
                        Method method = usernames.get(info.getClass());
                        if (method == null) {
                            method = info.getClass().getMethod("getUserName");
                            usernames.put(info.getClass(), method);
                        }
                        Object name = method.invoke(info);
                        return name instanceof String ? (String)name : "";
                    } catch (ReflectiveOperationException | RuntimeException unavailable) { return ""; }
                }
                current = current.getParent() instanceof View ? (View)current.getParent() : null;
            }
            return "";
        }
    }

    private static final class CommentSurface extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path replyArrow = new android.graphics.Path();
        final float dp;
        final boolean dark;
        final View owner;
        MomentsCommentGlass glass;
        final RectF glassRect = new RectF();
        View groupFirst, groupLast;
        int alpha = 255;
        int indent;
        boolean reply, separator;
        boolean joinTop, joinBottom;
        final DashPathEffect dash;
        CommentSurface(View owner, float dp, boolean dark) {
            this.owner = owner;
            this.dp = dp; this.dark = dark;
            dash = new DashPathEffect(new float[]{3 * dp, 3 * dp}, 0);
        }
        void releaseGlass() {
            if (glass == null) return;
            glass.release();
            glass = null;
        }
        void drawGlass(Canvas canvas, RectF rect) {
            // Joined replies use only the group root's material.
            if (glass == null) glass = new MomentsCommentGlass(owner, dp, dark);
            paint.setColor(dark ? 0xff323236 : 0xfff3f4f6);
            paint.setAlpha(alpha);
            if (!glass.draw(canvas, rect))
                canvas.drawRoundRect(rect, 12 * dp, 12 * dp, paint);
        }
        @Override public void draw(Canvas canvas) {
            var b = getBounds();
            float gap = 3 * dp;
            paint.setColor(dark ? 0xff85858a : 0xffb8bbc0);
            paint.setAlpha(alpha);
            float x = b.left + indent + 8 * dp, y = b.top + 15 * dp;
            if (reply) {
                paint.setStrokeWidth(1.3f * dp);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                replyArrow.rewind();
                replyArrow.moveTo(x - 3 * dp, y - 3 * dp);
                replyArrow.lineTo(x - 3 * dp, y);
                replyArrow.quadTo(x - 3 * dp, y + 3 * dp, x, y + 3 * dp);
                replyArrow.lineTo(x + 4 * dp, y + 3 * dp);
                replyArrow.moveTo(x + 1.5f * dp, y + .5f * dp);
                replyArrow.lineTo(x + 4 * dp, y + 3 * dp);
                replyArrow.lineTo(x + 1.5f * dp, y + 5.5f * dp);
                canvas.drawPath(replyArrow, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setStrokeCap(Paint.Cap.BUTT);
            } else canvas.drawCircle(x, y, 1.8f * dp, paint);
            if (separator) {
                paint.setStrokeWidth(dp * .65f);
                paint.setPathEffect(dash);
                canvas.drawLine(x + 6 * dp, b.top + gap, b.right - 10 * dp, b.top + gap, paint);
                paint.setPathEffect(null);
            }
        }
        @Override public void setAlpha(int alpha) { this.alpha = alpha; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
