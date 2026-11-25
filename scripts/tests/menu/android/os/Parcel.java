package android.os;

public final class Parcel {
    private String token;
    public boolean recycled;

    private Parcel() {}

    public static Parcel obtain() { return new Parcel(); }
    public void recycle() { recycled = true; }
    public void writeInterfaceToken(String interfaceName) { token = interfaceName; }
    public void enforceInterface(String interfaceName) {
        if (!interfaceName.equals(token)) {
            throw new SecurityException("Binder descriptor mismatch: expected=" + interfaceName + " got=" + token);
        }
    }
}
