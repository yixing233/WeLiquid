package android.app;

import java.util.ArrayList;
import java.util.List;

public class ActivityManager {
    public static class AppTask {
        public int removed;
        public void finishAndRemoveTask() { removed++; }
    }

    public final List<AppTask> tasks = new ArrayList<>();

    public List<AppTask> getAppTasks() { return tasks; }
}
