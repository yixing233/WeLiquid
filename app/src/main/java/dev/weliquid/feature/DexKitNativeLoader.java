package dev.weliquid.feature;

import android.app.Application;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import dev.weliquid.xposed.HookEntry;

/** Loads the module's DexKit native library on demand for host target resolution. */
final class DexKitNativeLoader {
    private static volatile boolean nativeLoaded;

    private DexKitNativeLoader() {
    }

    static synchronized boolean loadNative() {
        if (nativeLoaded) {
            return true;
        }
        try {
            String apkPath = HookEntry.getModulePath();
            if (apkPath == null || apkPath.isEmpty()) {
                return false;
            }
            File apkFile = new File(apkPath);
            if (!apkFile.isFile()) {
                return false;
            }
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app == null || app.getCacheDir() == null) {
                return false;
            }
            File nativeDir = new File(app.getCacheDir(), "wex_native");
            if (!nativeDir.exists() && !nativeDir.mkdirs()) {
                return false;
            }
            File soFile = new File(nativeDir, "libdexkit.so");
            File stampFile = new File(nativeDir, "libdexkit.stamp");

            try (ZipFile zip = new ZipFile(apkFile)) {
                ZipEntry entry = null;
                String selectedAbi = null;
                for (String abi : Build.SUPPORTED_ABIS) {
                    ZipEntry candidate = zip.getEntry("lib/" + abi + "/libdexkit.so");
                    if (candidate != null) {
                        entry = candidate;
                        selectedAbi = abi;
                        break;
                    }
                }
                if (entry == null) {
                    return false;
                }
                String expectedStamp = apkFile.length() + ":" + apkFile.lastModified()
                        + ":" + selectedAbi + ":" + entry.getCrc();
                boolean cacheHit = soFile.isFile() && soFile.length() > 0
                        && expectedStamp.equals(readStamp(stampFile));
                if (!cacheHit) {
                    File tmpFile = new File(nativeDir, "libdexkit.so.tmp");
                    try (InputStream in = zip.getInputStream(entry);
                         FileOutputStream out = new FileOutputStream(tmpFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            out.write(buf, 0, n);
                        }
                    }
                    if (!tmpFile.isFile() || tmpFile.length() == 0) {
                        tmpFile.delete();
                        return false;
                    }
                    if (soFile.exists()) {
                        soFile.delete();
                    }
                    if (!tmpFile.renameTo(soFile)) {
                        return false;
                    }
                    Files.write(stampFile.toPath(), expectedStamp.getBytes(StandardCharsets.UTF_8));
                }
            }
            System.load(soFile.getAbsolutePath());
            nativeLoaded = true;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String readStamp(File file) {
        try {
            if (!file.isFile()) {
                return "";
            }
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
        } catch (Throwable ignored) {
            return "";
        }
    }
}
