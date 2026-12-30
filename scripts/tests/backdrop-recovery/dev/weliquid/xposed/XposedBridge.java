package dev.weliquid.xposed;

public final class XposedBridge {
    public static void log(String message) { System.err.println(message); }
}
