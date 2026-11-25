package android.os;

import java.util.ArrayList;
import java.util.List;

public class Binder implements IBinder {
    public static volatile int callingUid = 10123;
    public boolean deadOnLink;
    public boolean deadOnTransact;
    public Boolean transactResultOverride;
    public final List<DeathRecipient> deathRecipients = new ArrayList<>();

    public static int getCallingUid() { return callingUid; }

    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        return false;
    }

    @Override
    public void linkToDeath(DeathRecipient recipient, int flags) throws RemoteException {
        if (deadOnLink) throw new DeadObjectException();
        deathRecipients.add(recipient);
    }

    @Override
    public boolean unlinkToDeath(DeathRecipient recipient, int flags) {
        return deathRecipients.remove(recipient);
    }

    @Override
    public boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (deadOnTransact) throw new DeadObjectException();
        if (transactResultOverride != null) return transactResultOverride;
        return onTransact(code, data, reply, flags);
    }

    public void simulateDeathForTest() {
        for (DeathRecipient r : new ArrayList<>(deathRecipients)) {
            r.binderDied();
        }
    }
}
