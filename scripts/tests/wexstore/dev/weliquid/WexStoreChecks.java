package dev.weliquid;

import android.database.sqlite.SQLiteDatabase;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class WexStoreChecks {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void expectNpe(Runnable action, String expectedMessage, String label) {
        try {
            action.run();
            throw new AssertionError(label + ": expected NullPointerException");
        } catch (NullPointerException expected) {
            check(expectedMessage.equals(expected.getMessage()),
                    label + ": expected message '" + expectedMessage + "', got '" + expected.getMessage() + "'");
        }
    }

    private static void runBenchmark(boolean assertZeroAlloc) {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        for (int i = 0; i < 40; i++) {
            SQLiteDatabase.seedExternal("setting_bool_" + i, (i % 2 == 0) ? "true" : "false");
            SQLiteDatabase.seedExternal("setting_str_" + i, "value_" + i);
        }
        // Warm cache
        check(WexStore.INSTANCE.getBool("setting_bool_0", false), "bench warm bool");
        check("value_0".equals(WexStore.INSTANCE.getString("setting_str_0", "")), "bench warm str");

        // JIT warmup
        int sink = 0;
        for (int i = 0; i < 100_000; i++) {
            if (WexStore.INSTANCE.getBool("setting_bool_0", false)) sink++;
            sink += WexStore.INSTANCE.getString("setting_str_0", "").length();
        }

        com.sun.management.ThreadMXBean bean =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        // Warm up ThreadMXBean call itself so measurement overhead is zero
        bean.getCurrentThreadAllocatedBytes();

        final int iterations = 100_000;
        long allocBefore = bean.getCurrentThreadAllocatedBytes();
        long startNs = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            if (WexStore.INSTANCE.getBool("setting_bool_0", false)) sink++;
            sink += WexStore.INSTANCE.getString("setting_str_0", "").length();
        }
        long elapsedNs = System.nanoTime() - startNs;
        long allocBytes = bean.getCurrentThreadAllocatedBytes() - allocBefore;

        if (sink == 0) {
            throw new AssertionError("unexpected zero sink");
        }
        double elapsedMs = elapsedNs / 1_000_000.0;
        System.out.printf("BENCH: %d getBool + %d getString calls: %.3f ms, allocatedBytes=%d%n",
                iterations, iterations, elapsedMs, allocBytes);
        if (assertZeroAlloc) {
            check(allocBytes == 0, "Expected 0 allocated bytes on cache hits, got " + allocBytes);
            System.out.println("PASS: zero allocations across 100,000 cached getBool + getString calls");
        }
    }

    private static void testValueAndExceptionParity() {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("b_true", "true");
        SQLiteDatabase.seedExternal("b_false", "false");
        SQLiteDatabase.seedExternal("b_malformed_yes", "yes");
        SQLiteDatabase.seedExternal("b_malformed_empty", "");
        SQLiteDatabase.seedExternal("b_malformed_upper", "TRUE");
        SQLiteDatabase.seedExternal("s_val", "hello");
        SQLiteDatabase.seedExternal("s_empty", "");
        SQLiteDatabase.seedExternal("s_null", null);

        check(WexStore.INSTANCE.getBool("b_true", false), "true value");
        check(!WexStore.INSTANCE.getBool("b_false", true), "false value");
        check(WexStore.INSTANCE.getBool("b_malformed_yes", true), "malformed yes -> def true");
        check(!WexStore.INSTANCE.getBool("b_malformed_yes", false), "malformed yes -> def false");
        check(WexStore.INSTANCE.getBool("b_malformed_empty", true), "malformed empty -> def true");
        check(!WexStore.INSTANCE.getBool("b_malformed_upper", false), "malformed TRUE -> def false");
        check(WexStore.INSTANCE.getBool("absent", true), "absent -> def true");
        check(!WexStore.INSTANCE.getBool("absent", false), "absent -> def false");

        check("hello".equals(WexStore.INSTANCE.getString("s_val", "def")), "present string");
        check("".equals(WexStore.INSTANCE.getString("s_empty", "def")), "empty string");
        check("def".equals(WexStore.INSTANCE.getString("s_null", "def")), "null DB value -> def");
        check("def".equals(WexStore.INSTANCE.getString("absent", "def")), "absent string -> def");

        expectNpe(() -> WexStore.INSTANCE.getBool(null, true), "key", "getBool(null)");
        expectNpe(() -> WexStore.INSTANCE.getString(null, "def"), "key", "getString(null, def)");
        expectNpe(() -> WexStore.INSTANCE.getString("k", null), "def", "getString(k, null)");
        expectNpe(() -> WexStore.INSTANCE.putBool(null, true), "key", "putBool(null)");
        expectNpe(() -> WexStore.INSTANCE.putString(null, "v"), "key", "putString(null, v)");
        expectNpe(() -> WexStore.INSTANCE.putString("k", null), "value", "putString(k, null)");

        // getSettingChecked direct-DB semantics
        check("hello".equals(WexStore.INSTANCE.getSettingChecked("s_val")), "getSettingChecked present");
        check(WexStore.INSTANCE.getSettingChecked("absent") == null, "getSettingChecked absent");
        SQLiteDatabase.failOpenReturnNull = true;
        boolean threw = false;
        try {
            WexStore.INSTANCE.getSettingChecked("s_val");
        } catch (IllegalStateException expected) {
            threw = true;
        }
        check(threw, "getSettingChecked throws IllegalStateException when DB unavailable");
        SQLiteDatabase.failOpenReturnNull = false;

        System.out.println("PASS: value, fallback, NPE, and getSettingChecked parity");
    }

    private static void testPutVisibilityWithoutUiReloadAndInvalidate() {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("existing", "v0");

        // Cold read loads once
        check("v0".equals(WexStore.INSTANCE.getString("existing", "def")), "cold read");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == 1, "expected 1 full query on cold read");

        // Warm cache putBool / putString must refresh snapshot from DB and avoid reloads on subsequent reads
        WexStore.INSTANCE.putBool("flag_a", true);
        WexStore.INSTANCE.putString("str_a", "alpha");
        int queriesAfterWarmPut = SQLiteDatabase.FULL_QUERY_COUNT.get();
        check(WexStore.INSTANCE.getBool("flag_a", false), "putBool visible immediately");
        check("alpha".equals(WexStore.INSTANCE.getString("str_a", "def")), "putString visible immediately");
        check("v0".equals(WexStore.INSTANCE.getString("existing", "def")), "existing key preserved");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == queriesAfterWarmPut,
                "subsequent reads after put must not reload SQLite");

        // Cold cache putString must preserve existing DB keys and warm the snapshot
        WexStore.INSTANCE.invalidateCache();
        WexStore.INSTANCE.putString("str_b", "beta");
        int queriesAfterColdPut = SQLiteDatabase.FULL_QUERY_COUNT.get();
        check("beta".equals(WexStore.INSTANCE.getString("str_b", "def")), "cold put visible");
        check("v0".equals(WexStore.INSTANCE.getString("existing", "def")), "cold put preserves existing DB keys");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == queriesAfterColdPut,
                "subsequent UI reads after cold put must not trigger SQLite reload");

        // Cross-process invalidation: external DB update becomes visible after invalidateCache()
        SQLiteDatabase.seedExternal("str_a", "from_other_process");
        check("alpha".equals(WexStore.INSTANCE.getString("str_a", "def")), "cached before invalidateCache");
        int beforeInvalidateQueries = SQLiteDatabase.FULL_QUERY_COUNT.get();
        WexStore.INSTANCE.invalidateCache();
        check("from_other_process".equals(WexStore.INSTANCE.getString("str_a", "def")),
                "invalidateCache forces SQLite reload");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == beforeInvalidateQueries + 1,
                "expected exactly 1 reload after invalidateCache");

        System.out.println("PASS: immediate put visibility without reload and invalidateCache reload");
    }

    private static void testReadersDoNotBlockDuringSqliteWrite() throws Exception {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("bubble_enabled", "true");
        SQLiteDatabase.seedExternal("bubble_mode", "2");
        check(WexStore.INSTANCE.getBool("bubble_enabled", false), "warm cache before blocking write");

        CountDownLatch writeEntered = new CountDownLatch(1);
        CountDownLatch releaseWrite = new CountDownLatch(1);
        SQLiteDatabase.onWriteEntered = writeEntered;
        SQLiteDatabase.releaseWrite = releaseWrite;

        Thread writer = new Thread(() -> WexStore.INSTANCE.putString("bubble_mode", "3"), "wex-writer");
        writer.start();
        check(writeEntered.await(5, TimeUnit.SECONDS), "writer did not enter SQLite execSQL");

        // While writer is blocked inside SQLite execSQL, UI-thread reader must complete immediately
        AtomicReference<Throwable> readerError = new AtomicReference<>();
        CountDownLatch readerDone = new CountDownLatch(1);
        Thread uiReader = new Thread(() -> {
            try {
                for (int i = 0; i < 1_000; i++) {
                    check(WexStore.INSTANCE.getBool("bubble_enabled", false), "non-blocking getBool");
                    check("2".equals(WexStore.INSTANCE.getString("bubble_mode", "0")),
                            "reader sees committed snapshot while write is in flight");
                }
            } catch (Throwable t) {
                readerError.set(t);
            } finally {
                readerDone.countDown();
            }
        }, "wex-ui-reader");
        uiReader.start();

        check(readerDone.await(2, TimeUnit.SECONDS),
                "UI reader blocked on in-flight SQLite put() write!");
        if (readerError.get() != null) {
            throw new AssertionError("Reader error during in-flight write", readerError.get());
        }

        // Now let the write complete and verify new value is visible
        releaseWrite.countDown();
        writer.join(5_000);
        check(!writer.isAlive(), "writer did not finish");
        check("3".equals(WexStore.INSTANCE.getString("bubble_mode", "0")),
                "updated value visible after write completes");

        System.out.println("PASS: lock-free readers do not block on SQLite writes");
    }

    private static void testSqliteFailureDoesNotPublishUnpersistedValue() {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("k", "committed");
        check("committed".equals(WexStore.INSTANCE.getString("k", "def")), "warm committed");

        // Failure 1: openDb returns null
        SQLiteDatabase.seedExternal("external", "updated");
        SQLiteDatabase.failOpenReturnNull = true;
        WexStore.INSTANCE.putString("k", "unpersisted_null_db");
        SQLiteDatabase.failOpenReturnNull = false;
        check("committed".equals(WexStore.INSTANCE.getString("k", "def")),
                "openDb()==null must not publish unpersisted value");
        check("updated".equals(WexStore.INSTANCE.getString("external", "def")),
                "a failed open must allow reads to recover external writes");

        // Failure 2: execSQL throws exception
        SQLiteDatabase.failWriteThrow = true;
        WexStore.INSTANCE.putString("k", "unpersisted_throw");
        SQLiteDatabase.failWriteThrow = false;
        check("committed".equals(WexStore.INSTANCE.getString("k", "def")),
                "execSQL exception must not publish unpersisted value");

        // Failure 3: reload query throws after execSQL commits -> cache cleared so next read reloads
        SQLiteDatabase.failQueryThrow = true;
        WexStore.INSTANCE.putString("k", "persisted_after_reload_error");
        SQLiteDatabase.failQueryThrow = false;
        check("persisted_after_reload_error".equals(WexStore.INSTANCE.getString("k", "def")),
                "reload failure after execSQL must clear cache so subsequent read reloads committed value");

        System.out.println("PASS: SQLite failure never publishes unpersisted values");
    }

    private static void testWarmPutRefreshesExternalProcessUpdates() {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("a", "old");

        // Process A warms cache with a=old
        check("old".equals(WexStore.INSTANCE.getString("a", "def")), "initial warm read a=old");

        // External process updates a=new directly in SQLite
        SQLiteDatabase.seedExternal("a", "new");

        // Process A writes a different key b; local successful write must refresh other keys from DB
        WexStore.INSTANCE.putString("b", "val_b");
        int queriesAfterPut = SQLiteDatabase.FULL_QUERY_COUNT.get();
        check("new".equals(WexStore.INSTANCE.getString("a", "def")),
                "REGRESSION: warm put(b) kept stale a=old instead of refreshing external committed a=new");
        check("val_b".equals(WexStore.INSTANCE.getString("b", "def")), "local put(b) visible");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == queriesAfterPut,
                "subsequent hot reads after put must stay lock-free without reloading SQLite");

        // Also verify putBool refreshes external updates
        SQLiteDatabase.seedExternal("a", "newer");
        WexStore.INSTANCE.putBool("flag_b", true);
        int queriesAfterPutBool = SQLiteDatabase.FULL_QUERY_COUNT.get();
        check("newer".equals(WexStore.INSTANCE.getString("a", "def")),
                "warm putBool(flag_b) must refresh external committed a=newer");
        check(WexStore.INSTANCE.getBool("flag_b", false), "local putBool(flag_b) visible");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == queriesAfterPutBool,
                "subsequent hot reads after putBool must not reload SQLite");

        System.out.println("PASS: warm put refreshes other keys committed by external processes");
    }

    private static void testConcurrentInvalidateDuringPutDoesNotPublishStaleSnapshot() throws Exception {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("a", "v1");
        check("v1".equals(WexStore.INSTANCE.getString("a", "def")), "warm initial a=v1");

        CountDownLatch writeEntered = new CountDownLatch(1);
        CountDownLatch releaseWrite = new CountDownLatch(1);
        SQLiteDatabase.onWriteEntered = writeEntered;
        SQLiteDatabase.releaseWrite = releaseWrite;

        Thread writer = new Thread(() -> WexStore.INSTANCE.putString("b", "v2"), "wex-put-in-flight");
        writer.start();
        check(writeEntered.await(5, TimeUnit.SECONDS), "writer did not enter SQLite execSQL");

        Thread invalidator = new Thread(() -> WexStore.INSTANCE.invalidateCache(), "wex-concurrent-invalidate");
        invalidator.start();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (invalidator.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
            Thread.yield();
        }
        check(invalidator.getState() == Thread.State.BLOCKED,
                "invalidateCache should serialize with in-flight put via WRITE_LOCK");

        releaseWrite.countDown();
        writer.join(5_000);
        invalidator.join(5_000);
        check(!writer.isAlive() && !invalidator.isAlive(), "writer or invalidator did not finish");

        // External update after put completes; because invalidateCache ran after put, next read must reload
        SQLiteDatabase.seedExternal("a", "v3");
        int queriesBeforeRead = SQLiteDatabase.FULL_QUERY_COUNT.get();
        check("v3".equals(WexStore.INSTANCE.getString("a", "def")),
                "concurrent invalidateCache must not be overwritten by in-flight put");
        check("v2".equals(WexStore.INSTANCE.getString("b", "def")),
                "committed put value must be visible after reload");
        check(SQLiteDatabase.FULL_QUERY_COUNT.get() == queriesBeforeRead + 1,
                "expected fresh reload after concurrent invalidateCache");

        System.out.println("PASS: concurrent invalidateCache during put does not leave stale snapshot");
    }

    @SuppressWarnings("unchecked")
    private static void testImmutableSnapshotAndNoCloningRegression() throws Exception {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        SQLiteDatabase.seedExternal("k", "v");
        check("v".equals(WexStore.INSTANCE.getString("k", "def")), "warm cache");

        Field cacheField = WexStore.class.getDeclaredField("cache");
        check(Modifier.isVolatile(cacheField.getModifiers()), "cache field must be volatile");
        cacheField.setAccessible(true);
        Map<String, String> cachedSnapshot = (Map<String, String>) cacheField.get(null);
        check(cachedSnapshot != null, "cache snapshot must be non-null after read");

        boolean mutationBlocked = false;
        try {
            cachedSnapshot.put("evil", "1");
        } catch (UnsupportedOperationException expected) {
            mutationBlocked = true;
        }
        check(mutationBlocked, "cached snapshot must be unmodifiable");

        Method readAll = WexStore.class.getDeclaredMethod("readAll");
        check(!Modifier.isSynchronized(readAll.getModifiers()),
                "readAll() must not be synchronized on the fast path");
        readAll.setAccessible(true);
        Object snap1 = readAll.invoke(WexStore.INSTANCE);
        Object snap2 = readAll.invoke(WexStore.INSTANCE);
        check(snap1 == cachedSnapshot && snap2 == cachedSnapshot,
                "REGRESSION: readAll() cloned or recreated the map on cache hits instead of returning the immutable snapshot");

        System.out.println("PASS: immutable volatile snapshot and anti-cloning regression check");
    }

    private static void testConcurrentStress() throws Exception {
        SQLiteDatabase.reset();
        WexStore.INSTANCE.invalidateCache();
        for (int i = 0; i < 16; i++) {
            SQLiteDatabase.seedExternal("k_" + i, "init_" + i);
            SQLiteDatabase.seedExternal("b_" + i, "false");
        }
        // Warm cache
        WexStore.INSTANCE.getString("k_0", "");

        final int writerCount = 4;
        final int readerCount = 8;
        final int writesPerWriter = 500;
        AtomicBoolean writersDone = new AtomicBoolean(false);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        List<Thread> writers = new ArrayList<>();
        List<Thread> readers = new ArrayList<>();

        for (int w = 0; w < writerCount; w++) {
            final int writerId = w;
            Thread t = new Thread(() -> {
                try {
                    for (int step = 0; step < writesPerWriter; step++) {
                        String key = "k_" + writerId;
                        String bKey = "b_" + writerId;
                        WexStore.INSTANCE.putString(key, "w" + writerId + "_" + step);
                        WexStore.INSTANCE.putBool(bKey, (step % 2) == 0);
                    }
                } catch (Throwable err) {
                    failure.compareAndSet(null, err);
                }
            }, "stress-writer-" + w);
            writers.add(t);
        }

        for (int r = 0; r < readerCount; r++) {
            Thread t = new Thread(() -> {
                try {
                    int idx = 0;
                    while (!writersDone.get() && failure.get() == null) {
                        int slot = idx++ & 15;
                        String v = WexStore.INSTANCE.getString("k_" + slot, "missing");
                        check(v != null && !v.equals("missing"), "unexpected missing value during stress read");
                        WexStore.INSTANCE.getBool("b_" + slot, false);
                    }
                } catch (Throwable err) {
                    failure.compareAndSet(null, err);
                }
            }, "stress-reader-" + r);
            readers.add(t);
        }

        for (Thread r : readers) r.start();
        for (Thread w : writers) w.start();
        for (Thread w : writers) w.join(30_000);
        writersDone.set(true);
        for (Thread r : readers) r.join(10_000);

        if (failure.get() != null) {
            throw new AssertionError("Concurrent stress test failed", failure.get());
        }

        // Verify no stale reads after all writers completed
        for (int w = 0; w < writerCount; w++) {
            String expected = "w" + w + "_" + (writesPerWriter - 1);
            String actual = WexStore.INSTANCE.getString("k_" + w, "");
            check(expected.equals(actual),
                    "Stale read for k_" + w + ": expected " + expected + ", got " + actual);
            boolean expectedBool = ((writesPerWriter - 1) % 2) == 0;
            boolean actualBool = WexStore.INSTANCE.getBool("b_" + w, !expectedBool);
            check(expectedBool == actualBool,
                    "Stale bool read for b_" + w + ": expected " + expectedBool + ", got " + actualBool);
        }

        System.out.println("PASS: concurrent stress test (4 writers x 500 writes, 8 readers, zero CME, zero stale reads)");
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "--bench-only".equals(args[0])) {
            runBenchmark(false);
            return;
        }
        testValueAndExceptionParity();
        testPutVisibilityWithoutUiReloadAndInvalidate();
        testWarmPutRefreshesExternalProcessUpdates();
        testReadersDoNotBlockDuringSqliteWrite();
        testSqliteFailureDoesNotPublishUnpersistedValue();
        testConcurrentInvalidateDuringPutDoesNotPublishStaleSnapshot();
        testImmutableSnapshotAndNoCloningRegression();
        testConcurrentStress();
        runBenchmark(true);
    }
}
