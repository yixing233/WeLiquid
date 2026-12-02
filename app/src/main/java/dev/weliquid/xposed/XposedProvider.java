package dev.weliquid.xposed;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;

/**
 * libxposed service endpoint: the framework calls SendBinder here with its IXposedService binder.
 * GetStatus is answered to this app's own UID only.
 */
public final class XposedProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        XposedServiceHelper.attachContext(getContext());
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (XposedServiceHelper.SEND_BINDER.equals(method)) {
            if (extras != null) {
                IBinder binder = extras.getBinder("binder");
                if (binder != null) XposedServiceHelper.onBinderReceived(binder);
            }
            return new Bundle();
        }
        if (XposedServiceHelper.GET_STATUS.equals(method)) {
            if (Binder.getCallingUid() != Process.myUid()) return null;
            return XposedServiceHelper.snapshot();
        }
        return null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
