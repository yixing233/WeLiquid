package dev.weliquid.xposed;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewGroup;
import com.android.intentresolver.ChooserActivity;

public final class ResolverGlassChecks {
    private static int checks;
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    public static final class NativeRoot {
        public Drawable createBackgroundBlurDrawable() { return new Blur(); }
    }
    public static final class Blur extends Drawable {
        public int blur;
        public float radius;
        public void setBlurRadius(int value) { blur = value; }
        public void setCornerRadius(float value) { radius = value; }
    }
    private static ViewGroup child(ViewGroup parent, int id) {
        ViewGroup result = new ViewGroup(parent.getContext());
        result.setId(id); result.layout(0,0,1000,1600);
        result.setBackground(new ColorDrawable(-1)); parent.addView(result);
        return result;
    }
    private static void attach(ChooserActivity activity) throws Exception {
        var method = ResolverGlass.class.getDeclaredMethod("attach", android.app.Activity.class);
        method.setAccessible(true); method.invoke(null, activity);
    }
    public static void main(String[] args) throws Exception {
        check(ResolverGlass.isResolverProcess("com.android.intentresolver:chooser")
                && !ResolverGlass.isResolverProcess("com.tencent.mm")
                && !ResolverGlass.isResolverProcess("com.android.intentresolver.other"), "resolver process matches exact package and colon suffix");
        ChooserActivity other = new ChooserActivity(); other.launchedFrom = "other.app";
        attach(other);
        check(other.getWindow().getDecorView().getViewTreeObserver().listeners.isEmpty(), "other apps retain native chooser");
        ChooserActivity activity = new ChooserActivity();
        ViewGroup root = (ViewGroup)activity.getWindow().getDecorView();
        ViewGroup sheet = child(root,10), content = child(sheet,11);
        ViewGroup preview = child(content,0x010202d5);
        View icon = new View(activity); preview.addView(icon);
        Drawable iconImage = new ColorDrawable(0xff139876); icon.setBackground(iconImage);
        Drawable original = sheet.getBackground(), nativeContent = content.getBackground();
        sheet.setPadding(1,2,3,4);
        View.testRoot = new NativeRoot(); attach(activity); attach(activity);
        check(root.getViewTreeObserver().listeners.size() == 1, "resume reuses observer");
        var listener = root.getViewTreeObserver().listeners.get(0); listener.onPreDraw();
        check(sheet.getBackground() instanceof LayerDrawable && content.getBackground() == null, "sheet uses native blur below translucent material");
        Blur blur = (Blur)((LayerDrawable)sheet.getBackground()).layers[0];
        check(blur.blur > 0 && blur.radius > 0, "native blur has rounded corners and nonzero radius");
        Drawable glass = sheet.getBackground(); listener.onPreDraw();
        check(sheet.getBackground() == glass && sheet.getPaddingLeft() == 1 && sheet.getPaddingBottom() == 4,
                "redraw reuses material and preserves panel geometry");
        check(icon.getBackground() == iconImage && preview.getChildAt(0) == icon, "preview and app controls retain content");
        root.setAttached(false);
        check(sheet.getBackground() == original && content.getBackground() == nativeContent, "detach restores native backgrounds");
        ChooserActivity unsupported = new ChooserActivity();
        root = (ViewGroup)unsupported.getWindow().getDecorView(); sheet = child(root,10); content = child(sheet,11);
        original = sheet.getBackground(); nativeContent = content.getBackground();
        View.testRoot = new Object(); attach(unsupported);
        root.getViewTreeObserver().listeners.get(0).onPreDraw();
        check(sheet.getBackground() == original && content.getBackground() == nativeContent, "unavailable native blur leaves native panel intact");
        root.setAttached(false);
        System.out.println("PASS system chooser glass ("+checks+" assertions; host doubles)");
    }
}
