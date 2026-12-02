package dev.weliquid.xposed;

import android.content.Context;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

import java.util.ArrayList;
import java.util.List;

/** Real XposedProvider/XposedServiceHelper against a fake IXposedService speaking the AIDL transaction codes. */
public final class XposedServiceChecks {
    private static int checks;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    /** Fake framework binder; `modern` selects the API 101+ long properties vs API 100 int privilege reply. */
    private static final class FakeService implements IBinder {
        final int api;
        final String descriptor;
        final long properties;
        final int privilege;
        final List<String> scope;
        boolean alive = true;
        boolean failScope;
        DeathRecipient recipient;
        int unlinked;
        final List<Integer> calls = new ArrayList<>();

        FakeService(String descriptor, int api, long properties, int privilege, List<String> scope) {
            this.descriptor = descriptor;
            this.api = api;
            this.properties = properties;
            this.privilege = privilege;
            this.scope = scope;
        }

        void die() {
            alive = false;
            if (recipient != null) recipient.binderDied();
        }

        @Override public boolean isBinderAlive() { return alive; }
        @Override public String getInterfaceDescriptor() { return descriptor; }
        @Override public void linkToDeath(DeathRecipient recipient, int flags) { this.recipient = recipient; }
        @Override public boolean unlinkToDeath(DeathRecipient recipient, int flags) {
            if (this.recipient == recipient) { this.recipient = null; unlinked++; return true; }
            return false;
        }

        @Override public boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (!alive) throw new RemoteException("dead");
            if (!XposedServiceHelper.DESCRIPTOR.equals(data.token)) throw new SecurityException("bad token");
            calls.add(code);
            reply.writeNoException();
            if (code == IBinder.FIRST_CALL_TRANSACTION + 1) reply.writeInt(api);
            else if (code == IBinder.FIRST_CALL_TRANSACTION + 2) reply.writeString("LSPosed");
            else if (code == IBinder.FIRST_CALL_TRANSACTION + 3) reply.writeString("1.10.2");
            else if (code == IBinder.FIRST_CALL_TRANSACTION + 4) reply.writeLong(7182L);
            else if (code == IBinder.FIRST_CALL_TRANSACTION + 5) { if (api >= 101) reply.writeLong(properties); else reply.writeInt(privilege); }
            else if (code == IBinder.FIRST_CALL_TRANSACTION + 10) {
                if (failScope) throw new RemoteException("scope unavailable");
                reply.writeStringList(scope == null ? null : new ArrayList<>(scope));
            } else return false;
            return true;
        }
    }

    private static Bundle send(XposedProvider provider, IBinder binder) {
        Bundle extras = new Bundle();
        extras.putBinder("binder", binder);
        return provider.call(XposedServiceHelper.SEND_BINDER, null, extras);
    }

    public static void main(String[] args) {
        // The guarded transaction codes must stay the official AIDL numbering.
        check(XposedServiceHelper.TRANSACTION_GET_API_VERSION == 2 && XposedServiceHelper.TRANSACTION_GET_FRAMEWORK_NAME == 3
                && XposedServiceHelper.TRANSACTION_GET_FRAMEWORK_VERSION == 4 && XposedServiceHelper.TRANSACTION_GET_FRAMEWORK_VERSION_CODE == 5
                && XposedServiceHelper.TRANSACTION_GET_FRAMEWORK_PROPERTIES == 6 && XposedServiceHelper.TRANSACTION_GET_SCOPE == 11,
                "AIDL transaction codes");
        check("dev.weliquid.XposedService".equals(XposedServiceHelper.AUTHORITY) && "SendBinder".equals(XposedServiceHelper.SEND_BINDER)
                && "io.github.libxposed.service.IXposedService".equals(XposedServiceHelper.DESCRIPTOR), "protocol constants");

        XposedServiceHelper.resetForTest();
        Context context = new Context();
        XposedProvider provider = new XposedProvider();
        provider.context = context;
        check(provider.onCreate(), "provider creates");
        check(context.resolver.notified.isEmpty(), "no change before a binder");

        // 1: inactive until the framework delivers a binder.
        Bundle status = provider.call(XposedServiceHelper.GET_STATUS, null, null);
        check(status != null && !status.getBoolean("active") && !status.containsKey("apiVersion"), "inactive by default");

        // 2: another UID may not read the status; unknown methods are ignored.
        Binder.callingUid = 10999;
        check(provider.call(XposedServiceHelper.GET_STATUS, null, null) == null, "foreign uid refused");
        Binder.callingUid = android.os.Process.UID;
        check(provider.call("Other", null, null) == null, "unknown method ignored");

        // 5: spoofed descriptor, null binder and dead binder never activate.
        FakeService spoof = new FakeService("com.evil.IService", 102, 0, -1, null);
        check(send(provider, spoof) != null, "SendBinder always answers an empty bundle");
        send(provider, null);
        FakeService dead = new FakeService(XposedServiceHelper.DESCRIPTOR, 102, 0, -1, null);
        dead.alive = false;
        send(provider, dead);
        check(!provider.call(XposedServiceHelper.GET_STATUS, null, null).getBoolean("active"), "spoofed/dead binders rejected");
        check(spoof.calls.isEmpty() && context.resolver.notified.isEmpty(), "spoofed binder never queried or announced");

        // 3: API 102 delivery through the real provider path.
        FakeService modern = new FakeService(XposedServiceHelper.DESCRIPTOR, 102, 3L, -1, List.of("com.tencent.mm"));
        send(provider, modern);
        check(context.resolver.notified.size() == 1 && XposedServiceHelper.STATUS_URI.equals(context.resolver.notified.get(0)), "binder arrival notifies");
        status = provider.call(XposedServiceHelper.GET_STATUS, null, null);
        check(status.getBoolean("active") && status.getInt("apiVersion", -1) == 102, "API 102 active");
        check("LSPosed".equals(status.getString("frameworkName")) && "1.10.2".equals(status.getString("frameworkVersion"))
                && status.getLong("frameworkVersionCode", -1) == 7182L, "framework identity");
        check(status.getBoolean("hasFrameworkProperties") && status.getLong("frameworkProperties", -1) == 3L
                && status.getInt("frameworkPrivilege", 0) == -1, "API 102 reads long properties");
        check(status.getBoolean("hasScope") && List.of("com.tencent.mm").equals(status.getStringArrayList("scope")), "scope list");

        // Optional queries fail independently: a failing getScope must not drop the identity.
        modern.failScope = true;
        status = provider.call(XposedServiceHelper.GET_STATUS, null, null);
        check(status.getBoolean("active") && "LSPosed".equals(status.getString("frameworkName")) && !status.getBoolean("hasScope")
                && !status.containsKey("scope"), "scope failure isolated");
        modern.failScope = false;

        // 8: a replacement binder unlinks the old death recipient; the stale death must not clear the new one.
        FakeService legacy = new FakeService(XposedServiceHelper.DESCRIPTOR, 100, 0L, 0, List.of("com.tencent.mm", "com.other"));
        send(provider, legacy);
        check(modern.unlinked == 1 && modern.recipient == null, "old binder unlinked");
        modern.alive = false;
        status = provider.call(XposedServiceHelper.GET_STATUS, null, null);
        check(status.getBoolean("active") && status.getInt("apiVersion", -1) == 100, "replacement active");

        // 4: API 100 compatibility reads the int privilege and not a long bitmask.
        check(!status.getBoolean("hasFrameworkProperties") && status.getInt("frameworkPrivilege", -1) == 0, "API 100 privilege");
        check(status.getStringArrayList("scope").size() == 2, "API 100 scope");

        // 6: death resets the status and announces it.
        int before = context.resolver.notified.size();
        legacy.die();
        check(context.resolver.notified.size() == before + 1, "death notifies");
        check(!provider.call(XposedServiceHelper.GET_STATUS, null, null).getBoolean("active"), "death clears activation");

        // 7: direct delivery without the provider (LSPosed hooks) populates the same state.
        FakeService direct = new FakeService(XposedServiceHelper.DESCRIPTOR, 101, 0L, -1, List.of());
        XposedServiceHelper.onBinderReceived(direct);
        status = provider.call(XposedServiceHelper.GET_STATUS, null, null);
        check(status.getBoolean("active") && status.getInt("apiVersion", -1) == 101 && status.getBoolean("hasFrameworkProperties")
                && status.getLong("frameworkProperties", -1) == 0L && status.getBoolean("hasScope")
                && status.getStringArrayList("scope").isEmpty(), "direct delivery");

        // A core transaction failure on a still-alive binder reports inactive but keeps the binder for a retry.
        FakeService broken = new FakeService(XposedServiceHelper.DESCRIPTOR, -5, 0L, -1, null);
        XposedServiceHelper.onBinderReceived(broken);
        check(!provider.call(XposedServiceHelper.GET_STATUS, null, null).getBoolean("active"), "invalid API version is inactive");

        // Application context null during provider startup falls back to the provider context.
        XposedServiceHelper.resetForTest();
        Context early = new Context();
        XposedProvider startup = new XposedProvider();
        startup.context = early;
        startup.onCreate();
        send(startup, new FakeService(XposedServiceHelper.DESCRIPTOR, 102, 0L, -1, List.of()));
        check(early.resolver.notified.size() == 1, "null application context falls back");

        check(Parcel.obtained == Parcel.recycled && Parcel.obtained > 0, "every Parcel recycled: " + Parcel.obtained + "/" + Parcel.recycled);
        System.out.println("PASS: " + checks + " XposedProvider/XposedServiceHelper protocol assertions (AIDL codes, API 100/101/102, UID guard, spoof, death, replacement)");
    }
}
