package dev.weliquid.feature;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import dev.weliquid.compose.DesktopUi;

/** Desktop safety boundary check against the unified ComposePayloadBridge. */
public final class ComposeBoundaryChecks {
    private static int checks;
    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }
    private static void denied(Runnable action, String phrase) {
        try {
            action.run();
            throw new AssertionError("unexpected desktop UI access");
        } catch (IllegalStateException expected) {
            check(expected.toString().contains(phrase)
                    || (expected.getCause() != null && expected.getCause().toString().contains(phrase)),
                    "failure evidence: " + phrase);
        }
    }

    public static void main(String[] args) {
        Activity desktop = new Activity();
        Application.process = "com.tencent.mm";
        denied(() -> AboutPageBuilder.build(desktop), "desktop-process only");
        denied(() -> AboutPageBuilder.save(desktop, new Bundle()), "desktop-process only");
        denied(() -> AboutPageBuilder.back(desktop), "desktop-process only");
        check(DesktopUi.creates == 0 && DesktopUi.saves == 0 && DesktopUi.backs == 0,
                "host process never invokes DesktopUi");

        Application.process = "dev.weliquid";
        Activity foreign = new Activity() {
            @Override public String getPackageName() { return "com.tencent.mm"; }
        };
        denied(() -> AboutPageBuilder.build(foreign), "desktop-process only");

        android.view.View built = AboutPageBuilder.build(desktop);
        desktop.setContentView(built);
        check(DesktopUi.creates == 1 && built != null, "desktop process creates unified DesktopUi");

        AboutPageBuilder.save(desktop, new Bundle());
        AboutPageBuilder.lifecycle(desktop, true);
        check(!AboutPageBuilder.back(desktop) && DesktopUi.saves == 1
                && DesktopUi.lifecycles == 1 && DesktopUi.backs == 1,
                "bridge forwards save/lifecycle/back to DesktopUi");

        DesktopUi.consumeBack = true;
        check(AboutPageBuilder.back(desktop), "bridge returns DesktopUi back consumption");
        AboutPageBuilder.dispose(desktop);
        check(DesktopUi.disposes == 1, "bridge forwards dispose to DesktopUi");
        check(dev.weliquid.WexStore.calls == 0 && FeatureDiagnostics.calls == 0 && ImagePicker.calls == 0,
                "no host store/diagnostics/picker access on desktop boundary");
        System.out.println("PASS: " + checks + " unified Compose desktop boundary assertions; Compose rendering NOT tested on JVM");
    }
}
