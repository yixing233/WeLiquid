"""Behavioral checks for WeChat cold restart handshake across host and module processes."""

import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

if str(Path(__file__).resolve().parent) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parent))
import settings_systembar_checks as bar_checks

sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]
FEATURE = ROOT / "app/src/main/java/dev/mindlink/feature"


def build_sources():
    menu = ROOT / "scripts/tests/menu"
    sources = bar_checks.fixtures()
    sources.pop("dev/mindlink/feature/WechatRestartBridge.java", None)
    sources["android/os/Bundle.java"] = (menu / "android/os/Bundle.java").read_text(encoding="utf-8")
    sources["android/os/Process.java"] = (menu / "android/os/Process.java").read_text(encoding="utf-8")
    sources["android/app/Application.java"] = (
        ROOT / "scripts/tests/compose-boundary/android/app/Application.java"
    ).read_text(encoding="utf-8")
    sources["dalvik/system/InMemoryDexClassLoader.java"] = (
        ROOT / "scripts/tests/compose-boundary/dalvik/system/InMemoryDexClassLoader.java"
    ).read_text(encoding="utf-8")
    sources["android/app/AlertDialog.java"] = sources["android/app/AlertDialog.java"].replace(
        "public Builder setMessage(String s){return this;}",
        "public static String lastMessage; public Builder setMessage(String s){lastMessage=s;return this;}",
    )
    for name in ("QuickActionCard.java", "MarkAllReadFeature.java", "LucideIcons.java"):
        rel = f"dev/mindlink/feature/{name}"
        sources[rel] = (menu / rel).read_text(encoding="utf-8")
    sources["dev/mindlink/xposed/XposedBridge.java"] = (
        "package dev.mindlink.xposed;import java.util.*;public class XposedBridge {"
        "public static final List<String> logs=new ArrayList<>();"
        "public static void log(String s){logs.add(s);}}"
    )
    sources["dev/mindlink/feature/ImagePicker.java"] = (
        "package dev.mindlink.feature;import java.util.*;public class ImagePicker {"
        "public static final ImagePicker INSTANCE=new ImagePicker();"
        "public static final List<String> toasts=new ArrayList<>();"
        "public static int forceStopCalls;"
        "public static android.content.Context lastForceStop;"
        "public void toast(android.content.Context a,String s){toasts.add(s);}"
        "public static void forceStopSelf(android.content.Context c){forceStopCalls++;lastForceStop=c;}}"
    )
    sources["dev/mindlink/compose/DesktopUi.java"] = (
        ROOT / "scripts/tests/compose-boundary/dev/mindlink/compose/DesktopUi.java"
    ).read_text(encoding="utf-8")
    sources["dev/mindlink/feature/TopBarFeature.java"] = (
        "package dev.mindlink.feature;public class TopBarFeature {"
        "public static final TopBarFeature INSTANCE=new TopBarFeature();"
        "public void applyTopBar(android.app.Activity a){}}"
    )
    sources["dev/mindlink/feature/FeatureDiagnostics.java"] = (
        ROOT / "scripts/tests/dashboard/dev/mindlink/feature/FeatureDiagnostics.java"
    ).read_text(encoding="utf-8")
    return sources


def checks(jdk, out):
    out.mkdir(parents=True, exist_ok=True)
    classes = out / "classes"
    empty = out / "empty"
    classes.mkdir(exist_ok=True)
    empty.mkdir(exist_ok=True)

    written = []
    for rel, content in build_sources().items():
        path = out / "fixtures" / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        written.append(path)

    real_sources = [
        FEATURE / (name + ".java")
        for name in (
            "WechatRestartBridge",
            "AboutPageBuilder",
            "ComposePayloadBridge",
            "SettingsShell",
            "SettingsTheme",
            "PlusMenuExtra",
        )
    ]
    real_sources += [ROOT / "app/src/main/java/dev/mindlink/ui/MindLinkColors.java"]
    real_sources.append(ROOT / "scripts/tests/restart/dev/mindlink/feature/WechatRestartChecks.java")

    compile_cmd = [
        str(jdk / "bin/javac.exe"),
        "-J-Duser.language=en",
        "-J-Duser.country=US",
        "-encoding",
        "UTF-8",
        "-proc:none",
        "-implicit:none",
        "-sourcepath",
        str(empty),
        "-d",
        str(classes),
        *map(str, written),
        *map(str, real_sources),
    ]
    res = subprocess.run(compile_cmd, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if res.stdout or res.stderr:
        print(res.stdout + res.stderr)
    if res.returncode:
        return res.returncode

    run_cmd = [
        str(jdk / "bin/java.exe"),
        "-ea",
        "-cp",
        str(classes),
        "dev.mindlink.feature.WechatRestartChecks",
        str(out),
    ]
    run = subprocess.run(run_cmd, cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace")
    print(run.stdout + run.stderr, end="", flush=True)
    return run.returncode


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="mindlink-restart-") as temporary:
        return checks(args.jdk, Path(temporary))


if __name__ == "__main__":
    raise SystemExit(main())
