package android.os;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class Bundle {
    private final Map<String, Object> values = new HashMap<>();

    public boolean containsKey(String key) { return values.containsKey(key); }
    public void putBoolean(String key, boolean value) { values.put(key, value); }
    public boolean getBoolean(String key) { return getBoolean(key, false); }
    public boolean getBoolean(String key, boolean fallback) { Object v = values.get(key); return v instanceof Boolean ? (Boolean) v : fallback; }
    public void putInt(String key, int value) { values.put(key, value); }
    public int getInt(String key, int fallback) { Object v = values.get(key); return v instanceof Integer ? (Integer) v : fallback; }
    public void putLong(String key, long value) { values.put(key, value); }
    public long getLong(String key, long fallback) { Object v = values.get(key); return v instanceof Long ? (Long) v : fallback; }
    public void putString(String key, String value) { values.put(key, value); }
    public String getString(String key) { Object v = values.get(key); return v instanceof String ? (String) v : null; }
    public void putStringArrayList(String key, ArrayList<String> value) { values.put(key, value); }
    @SuppressWarnings("unchecked")
    public ArrayList<String> getStringArrayList(String key) { Object v = values.get(key); return v instanceof ArrayList ? (ArrayList<String>) v : null; }
    public void putBinder(String key, IBinder value) { values.put(key, value); }
    public IBinder getBinder(String key) { Object v = values.get(key); return v instanceof IBinder ? (IBinder) v : null; }
}
