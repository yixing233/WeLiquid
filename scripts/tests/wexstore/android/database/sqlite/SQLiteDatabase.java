package android.database.sqlite;

import android.database.Cursor;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class SQLiteDatabase implements AutoCloseable {
    public static final Object DB_MONITOR = new Object();
    public static final Map<String, String> ROWS = new LinkedHashMap<>();
    public static final AtomicInteger OPEN_COUNT = new AtomicInteger();
    public static final AtomicInteger FULL_QUERY_COUNT = new AtomicInteger();
    public static final AtomicInteger SINGLE_QUERY_COUNT = new AtomicInteger();
    public static final AtomicInteger EXEC_WRITE_COUNT = new AtomicInteger();

    public static volatile boolean failOpenReturnNull;
    public static volatile boolean failOpenThrow;
    public static volatile boolean failWriteThrow;
    public static volatile boolean failQueryThrow;
    public static volatile CountDownLatch onWriteEntered;
    public static volatile CountDownLatch releaseWrite;

    public static void reset() {
        synchronized (DB_MONITOR) {
            ROWS.clear();
        }
        OPEN_COUNT.set(0);
        FULL_QUERY_COUNT.set(0);
        SINGLE_QUERY_COUNT.set(0);
        EXEC_WRITE_COUNT.set(0);
        failOpenReturnNull = false;
        failOpenThrow = false;
        failWriteThrow = false;
        failQueryThrow = false;
        onWriteEntered = null;
        releaseWrite = null;
    }

    public static void seedExternal(String key, String value) {
        synchronized (DB_MONITOR) {
            ROWS.put(key, value);
        }
    }

    public static SQLiteDatabase openOrCreateDatabase(String path, Object factory) {
        OPEN_COUNT.incrementAndGet();
        if (failOpenThrow) {
            throw new RuntimeException("simulated openDb exception");
        }
        if (failOpenReturnNull) {
            return null;
        }
        return new SQLiteDatabase();
    }

    public static SQLiteDatabase openOrCreateDatabase(File file, Object factory) {
        return openOrCreateDatabase(file.getPath(), factory);
    }

    public void execSQL(String sql) {
        if (sql.startsWith("CREATE TABLE")) {
            return;
        }
    }

    public void execSQL(String sql, Object[] bindArgs) {
        if (sql.startsWith("INSERT OR REPLACE INTO config")) {
            EXEC_WRITE_COUNT.incrementAndGet();
            CountDownLatch entered = onWriteEntered;
            if (entered != null) {
                entered.countDown();
            }
            CountDownLatch release = releaseWrite;
            if (release != null) {
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            }
            if (failWriteThrow) {
                throw new RuntimeException("simulated execSQL failure");
            }
            synchronized (DB_MONITOR) {
                ROWS.put((String) bindArgs[0], (String) bindArgs[1]);
            }
        }
    }

    public Cursor rawQuery(String sql, String[] selectionArgs) {
        if (failQueryThrow) {
            throw new RuntimeException("simulated rawQuery failure");
        }
        List<String[]> result = new ArrayList<>();
        synchronized (DB_MONITOR) {
            if (selectionArgs != null && selectionArgs.length == 1) {
                SINGLE_QUERY_COUNT.incrementAndGet();
                String key = selectionArgs[0];
                if (ROWS.containsKey(key)) {
                    result.add(new String[]{ROWS.get(key)});
                }
            } else {
                FULL_QUERY_COUNT.incrementAndGet();
                for (Map.Entry<String, String> entry : ROWS.entrySet()) {
                    result.add(new String[]{entry.getKey(), entry.getValue()});
                }
            }
        }
        return new Cursor(result);
    }

    @Override
    public void close() {
    }
}
