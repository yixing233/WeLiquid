package dev.mindlink.compose;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;

public final class DesktopUi {
    public static int creates, saves, lifecycles, backs, disposes;
    public static boolean consumeBack;

    private DesktopUi() { }

    public static View create(Activity activity, Bundle saved) {
        creates++;
        return new View(activity);
    }

    public static void save(View view, Bundle state) { saves++; }
    public static void lifecycle(View view, boolean resumed) { lifecycles++; }
    public static boolean back(View view) { backs++; return consumeBack; }
    public static void dispose(View view) { disposes++; }
}
