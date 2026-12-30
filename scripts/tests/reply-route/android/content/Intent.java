package android.content;

import java.util.HashMap;

public class Intent {
    public static final String ACTION_SCREEN_OFF = "screen_off";
    public String getAction() { return token; }
    private final String token;
    private final HashMap<String, String> extras = new HashMap<>();
    public Intent(String token) { this.token = token; }
    public Intent putExtra(String key, String value) { extras.put(key, value); return this; }
    public String getIdentifier() { return token; }
    public String getStringExtra(String key) { return extras.get(key); }
}
