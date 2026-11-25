package android.os;

public class Process {
    public static int fakePid = 4242;
    public static int killedPid = -1;

    public static int myPid() { return fakePid; }
    public static void killProcess(int pid) { killedPid = pid; }
}
