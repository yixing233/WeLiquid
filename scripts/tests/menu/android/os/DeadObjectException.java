package android.os;

public class DeadObjectException extends RemoteException {
    public DeadObjectException() { super("dead"); }
}
