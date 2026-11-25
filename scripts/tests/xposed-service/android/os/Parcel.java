package android.os;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;

/** Typed FIFO double: reading a value with the wrong type fails like a mis-sized Parcel would. */
public final class Parcel {
    public static int obtained;
    public static int recycled;

    public String token;
    private final Deque<Object> values = new ArrayDeque<>();

    private Parcel() { }

    public static Parcel obtain() { obtained++; return new Parcel(); }
    public void recycle() { recycled++; }

    public void writeInterfaceToken(String descriptor) { token = descriptor; }
    public void writeNoException() { }
    public void readException() { }
    public void writeInt(int value) { values.add(value); }
    public void writeLong(long value) { values.add(value); }
    public void writeString(String value) { values.add(value == null ? "\0null" : value); }
    public void writeStringList(ArrayList<String> value) { values.add(value == null ? "\0null" : value); }

    public int readInt() { return (Integer) values.removeFirst(); }
    public long readLong() { return (Long) values.removeFirst(); }
    public String readString() { Object value = values.removeFirst(); return "\0null".equals(value) ? null : (String) value; }
    @SuppressWarnings("unchecked")
    public ArrayList<String> createStringArrayList() { Object value = values.removeFirst(); return "\0null".equals(value) ? null : (ArrayList<String>) value; }
}
