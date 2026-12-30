package dev.weliquid;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 模块配置与日志持久化存储（SQLite + 文本日志）。 */
public final class WexStore {
    public static final WexStore INSTANCE = new WexStore();

    public static final String DIR = "/sdcard/Android/media/com.tencent.mm/Mdl";
    private static final String DB_PATH = "/sdcard/Android/media/com.tencent.mm/Mdl/wex_config.db";
    public static final String LOG = "/sdcard/Android/media/com.tencent.mm/Mdl/log.txt";

    private static final Object WRITE_LOCK = new Object();
    private static volatile Map<String, String> cache;

    private WexStore() {
    }

    /** A secondary process does not see cache invalidations from the settings UI. */
    public void invalidateCache() {
        synchronized (WRITE_LOCK) {
            cache = null;
        }
    }

    private void ensureDir() {
        migrateOldDir();
        try {
            File dir = new File(DIR);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            File nomedia = new File(dir, ".nomedia");
            if (!nomedia.exists()) {
                nomedia.createNewFile();
            }
        } catch (Exception ignored) {
        }
    }

    private void migrateOldDir() {
        try {
            File newDir = new File(DIR);
            File oldDir = new File("/sdcard/Android/media/com.tencent.mm/WEX");
            if (oldDir.exists() && !newDir.exists()) {
                oldDir.renameTo(newDir);
                File dbFile = new File(newDir, "wex_config.db");
                SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(dbFile, null);
                try {
                    db.execSQL("UPDATE config SET value=REPLACE(value,'/WEX/','/Mdl/')");
                } finally {
                    db.close();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private SQLiteDatabase openDb() {
        try {
            ensureDir();
            SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(DB_PATH, null);
            db.execSQL("CREATE TABLE IF NOT EXISTS config (key TEXT PRIMARY KEY, value TEXT)");
            return db;
        } catch (Exception e) {
            return null;
        }
    }

    private void put(String key, String value) {
        synchronized (WRITE_LOCK) {
            try {
                SQLiteDatabase db = openDb();
                if (db != null) {
                    try {
                        db.execSQL("INSERT OR REPLACE INTO config (key,value) VALUES (?,?)",
                                new String[]{key, value});
                        Map<String, String> current = cache;
                        if (current != null) {
                            LinkedHashMap<String, String> updated = new LinkedHashMap<>(current);
                            updated.put(key, value);
                            cache = Collections.unmodifiableMap(updated);
                        } else {
                            cache = loadFromDb(db);
                        }
                    } finally {
                        db.close();
                    }
                }
            } catch (Exception ignored) {
                cache = null;
            }
        }
    }

    private Map<String, String> loadFromDb(SQLiteDatabase db) {
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        try (Cursor cursor = db.rawQuery("SELECT key,value FROM config", null)) {
            while (cursor.moveToNext()) {
                result.put(cursor.getString(0), cursor.getString(1));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private Map<String, String> readAll() {
        Map<String, String> cached = cache;
        if (cached != null) {
            return cached;
        }
        synchronized (WRITE_LOCK) {
            cached = cache;
            if (cached != null) {
                return cached;
            }
            try {
                SQLiteDatabase db = openDb();
                if (db != null) {
                    try (db) {
                        Map<String, String> snapshot = loadFromDb(db);
                        cache = snapshot;
                        return snapshot;
                    }
                }
            } catch (Exception ignored) {
            }
            return Collections.emptyMap();
        }
    }

    public boolean getBool(String key, boolean def) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        String value = readAll().get(key);
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        return def;
    }

    public String getString(String key, String def) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        if (def == null) {
            throw new NullPointerException("def");
        }
        String value = readAll().get(key);
        return value != null ? value : def;
    }

    public String getSettingChecked(String key) {
        SQLiteDatabase db = openDb();
        if (db == null) {
            throw new IllegalStateException("Settings storage unavailable");
        }
        try (db; Cursor cursor = db.rawQuery("SELECT value FROM config WHERE key = ?", new String[]{key})) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    public void putBool(String key, boolean value) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        put(key, String.valueOf(value));
    }

    public void putString(String key, String value) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        if (value == null) {
            throw new NullPointerException("value");
        }
        put(key, value);
    }

    public void appendLog(String line) {
        if (line == null) {
            throw new NullPointerException("line");
        }
        if (!getBool("log_enabled", true)) {
            return;
        }
        appendLogForce(line);
    }

    public void appendLogForce(String line) {
        if (line == null) {
            throw new NullPointerException("line");
        }
        ensureDir();
        try {
            File file = new File(LOG);
            byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream fos = new FileOutputStream(file, true)) {
                fos.write(bytes);
            }
        } catch (Exception ignored) {
        }
    }

    public void logStatus(String msg) {
        if (msg == null) {
            throw new NullPointerException("msg");
        }
        String ts = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
        appendLogForce("[" + ts + "] " + msg);
    }

    public void clearLog() {
        try {
            File file = new File(LOG);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write("".getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    public List<String> readLogTail() {
        return readLogTail(100);
    }

    public List<String> readLogTail(int maxLines) {
        try {
            File file = new File(LOG);
            if (!file.exists()) {
                return Collections.emptyList();
            }
            List<String> lines = java.nio.file.Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            if (maxLines <= 0) {
                return Collections.emptyList();
            }
            int size = lines.size();
            if (size <= maxLines) {
                return new ArrayList<>(lines);
            }
            return new ArrayList<>(lines.subList(size - maxLines, size));
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
