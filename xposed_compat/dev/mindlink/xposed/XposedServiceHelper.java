package dev.mindlink.xposed;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import java.util.ArrayList;

/**
 * Receives the framework's IXposedService binder (libxposed service protocol, API 100-102) and
 * summarizes it for the module's own desktop page.
 *
 * Transaction codes and the interface descriptor come from the official IXposedService.aidl.
 * Nothing here leaves the module process: {@link XposedProvider} only hands snapshots to its own UID.
 */
public final class XposedServiceHelper {
    public static final String AUTHORITY = "dev.mindlink.XposedService";
    public static final String SEND_BINDER = "SendBinder";
    public static final String GET_STATUS = "GetStatus";
    public static final Uri STATUS_URI = Uri.parse("content://" + AUTHORITY + "/status");
    public static final String DESCRIPTOR = "io.github.libxposed.service.IXposedService";

    static final int TRANSACTION_GET_API_VERSION = IBinder.FIRST_CALL_TRANSACTION + 1;
    static final int TRANSACTION_GET_FRAMEWORK_NAME = IBinder.FIRST_CALL_TRANSACTION + 2;
    static final int TRANSACTION_GET_FRAMEWORK_VERSION = IBinder.FIRST_CALL_TRANSACTION + 3;
    static final int TRANSACTION_GET_FRAMEWORK_VERSION_CODE = IBinder.FIRST_CALL_TRANSACTION + 4;
    /** API 101+: long capability bitmask. API 100: int privilege enum. */
    static final int TRANSACTION_GET_FRAMEWORK_PROPERTIES = IBinder.FIRST_CALL_TRANSACTION + 5;
    static final int TRANSACTION_GET_SCOPE = IBinder.FIRST_CALL_TRANSACTION + 10;

    public static final long PROP_CAP_SYSTEM = 1L;
    public static final long PROP_CAP_REMOTE = 1L << 1;
    public static final long PROP_RT_API_PROTECTION = 1L << 2;

    private interface Reader<T> { T read(Parcel reply); }

    private static final Object LOCK = new Object();
    private static volatile Context appContext;
    private static IBinder activeBinder;
    private static IBinder.DeathRecipient deathRecipient;

    private XposedServiceHelper() { }

    static void attachContext(Context context) {
        if (context == null) return;
        // A provider's onCreate runs before Application is attached, so getApplicationContext() can be null.
        Context application = context.getApplicationContext();
        appContext = application != null ? application : context;
    }

    /** Entry for the framework's SendBinder call; foreign or spoofed binders are ignored. */
    public static void onBinderReceived(IBinder binder) {
        if (binder == null) return;
        try {
            if (!binder.isBinderAlive() || !DESCRIPTOR.equals(binder.getInterfaceDescriptor())) return;
        } catch (Throwable ignored) {
            return;
        }
        synchronized (LOCK) {
            unlinkLocked();
            final IBinder owner = binder;
            IBinder.DeathRecipient recipient = new IBinder.DeathRecipient() {
                @Override public void binderDied() {
                    synchronized (LOCK) {
                        if (activeBinder != owner) return;
                        activeBinder = null;
                        deathRecipient = null;
                    }
                    notifyStatusChanged();
                }
            };
            try {
                binder.linkToDeath(recipient, 0);
            } catch (Throwable ignored) {
                return;
            }
            activeBinder = binder;
            deathRecipient = recipient;
        }
        notifyStatusChanged();
    }

    static void resetForTest() {
        synchronized (LOCK) {
            unlinkLocked();
            activeBinder = null;
            deathRecipient = null;
        }
        appContext = null;
    }

    private static void unlinkLocked() {
        if (activeBinder != null && deathRecipient != null) {
            try { activeBinder.unlinkToDeath(deathRecipient, 0); } catch (Throwable ignored) { }
        }
    }

    private static void notifyStatusChanged() {
        Context context = appContext;
        if (context == null) return;
        try { context.getContentResolver().notifyChange(STATUS_URI, null); } catch (Throwable ignored) { }
    }

    private static void clearIfCurrent(IBinder binder) {
        synchronized (LOCK) {
            if (activeBinder != binder) return;
            unlinkLocked();
            activeBinder = null;
            deathRecipient = null;
        }
        notifyStatusChanged();
    }

    /** Always non-null; "active" is true only while a live, protocol-valid binder answers getApiVersion(). */
    static Bundle snapshot() {
        Bundle out = new Bundle();
        IBinder binder;
        synchronized (LOCK) { binder = activeBinder; }
        if (binder == null || !binder.isBinderAlive()) {
            out.putBoolean("active", false);
            return out;
        }
        int api;
        try {
            api = transactInt(binder, TRANSACTION_GET_API_VERSION);
        } catch (Exception failed) {
            api = -1;
        }
        if (api < 0) {
            if (!binder.isBinderAlive()) clearIfCurrent(binder);
            out.putBoolean("active", false);
            return out;
        }
        out.putBoolean("active", true);
        out.putInt("apiVersion", api);
        String name = "", version = "";
        long code = -1L;
        try { String value = transactString(binder, TRANSACTION_GET_FRAMEWORK_NAME); if (value != null) name = value; } catch (Exception ignored) { }
        try { String value = transactString(binder, TRANSACTION_GET_FRAMEWORK_VERSION); if (value != null) version = value; } catch (Exception ignored) { }
        try { code = transactLong(binder, TRANSACTION_GET_FRAMEWORK_VERSION_CODE); } catch (Exception ignored) { }
        out.putString("frameworkName", name);
        out.putString("frameworkVersion", version);
        out.putLong("frameworkVersionCode", code);
        boolean hasProperties = false;
        long properties = 0L;
        int privilege = -1;
        if (api >= 101) {
            try { properties = transactLong(binder, TRANSACTION_GET_FRAMEWORK_PROPERTIES); hasProperties = true; } catch (Exception ignored) { }
        } else if (api == 100) {
            try { privilege = transactInt(binder, TRANSACTION_GET_FRAMEWORK_PROPERTIES); } catch (Exception ignored) { }
        }
        out.putBoolean("hasFrameworkProperties", hasProperties);
        out.putLong("frameworkProperties", properties);
        out.putInt("frameworkPrivilege", privilege);
        ArrayList<String> scope = null;
        try { scope = transactStringList(binder, TRANSACTION_GET_SCOPE); } catch (Exception ignored) { }
        out.putBoolean("hasScope", scope != null);
        if (scope != null) out.putStringArrayList("scope", scope);
        return out;
    }

    private static <T> T transact(IBinder binder, int code, Reader<T> reader) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!binder.transact(code, data, reply, 0)) throw new RemoteException("Transaction refused: " + code);
            reply.readException();
            return reader.read(reply);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int transactInt(IBinder binder, int code) throws RemoteException {
        return transact(binder, code, reply -> reply.readInt());
    }

    private static long transactLong(IBinder binder, int code) throws RemoteException {
        return transact(binder, code, reply -> reply.readLong());
    }

    private static String transactString(IBinder binder, int code) throws RemoteException {
        return transact(binder, code, reply -> reply.readString());
    }

    private static ArrayList<String> transactStringList(IBinder binder, int code) throws RemoteException {
        return transact(binder, code, reply -> reply.createStringArrayList());
    }
}
