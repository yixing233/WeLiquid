package android.os;

public class Handler {
    public static final class Scheduled {
        public final Runnable task;
        public final long delayMs;
        public Scheduled(Runnable task, long delayMs) { this.task = task; this.delayMs = delayMs; }
    }
    private static final java.util.concurrent.ConcurrentLinkedQueue<Runnable> QUEUE = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final java.util.Set<Runnable> DELAYED = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private static final java.util.List<Scheduled> TIMED = new java.util.ArrayList<>();
    public static boolean delayedForTest(Runnable task) { return delayedForTest(task, 0L); }
    public static boolean delayedForTest(Runnable task, long delayMs) {
        DELAYED.add(task);
        synchronized (TIMED) { TIMED.add(new Scheduled(task, delayMs)); }
        return true;
    }
    public static void removeForTest(Runnable task) {
        QUEUE.remove(task);
        DELAYED.remove(task);
        synchronized (TIMED) {
            for (int i = TIMED.size() - 1; i >= 0; i--) {
                if (TIMED.get(i).task == task) TIMED.remove(i);
            }
        }
    }
    public static int delayedCountForTest() { return DELAYED.size(); }
    public static java.util.List<Scheduled> timedForTest() {
        synchronized (TIMED) { return new java.util.ArrayList<>(TIMED); }
    }
    public static void clearForTest() {
        QUEUE.clear();
        DELAYED.clear();
        synchronized (TIMED) { TIMED.clear(); }
    }
    public Handler(Looper looper) {}
    public boolean post(Runnable task) { QUEUE.add(task); return true; }
    public boolean postDelayed(Runnable task, long delayMs) { return delayedForTest(task, delayMs); }
    public void removeCallbacks(Runnable task) { removeForTest(task); }
    public static void drainForTest() { for (Runnable task; (task = QUEUE.poll()) != null;) task.run(); }
    public static boolean hasPendingForTest() { return !QUEUE.isEmpty(); }
}
