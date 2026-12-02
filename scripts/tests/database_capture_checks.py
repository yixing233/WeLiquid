"""Compile real database capture/bootstrap sources against isolated Java doubles.

Usage: python -I scripts/tests/database_capture_checks.py --jdk <JDK 21 root>
No Android runtime, native DexKit, shared resolver stubs, or full build is used.
Each case runs in a fresh JVM; sources are neither copied nor patched.
"""

import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
TESTS = ROOT / "scripts/tests/database-capture"
DATABASE_CASES = (
    "hook-failure", "resolver-failure", "late-capture", "named-string",
    "named-object", "verified-wrapper", "ambiguous-unknown", "ambiguous-overloads",
    "interface-metadata", "reject-unrelated-nested", "closed-database",
    "replacement-listeners", "privacy", "legacy-locate", "missing-account-metadata", "ambiguous-account-metadata",
)
BOOTSTRAP_CASES = (
    "success", "attached-loader", "resolver-throwable", "resolver-error", "host-profile-throwable", "host-profile-error", "profile-throwable",
    "profile-error", "both-fail", "each-feature-fails", "logger-fails",
)


def execute(command):
    result = subprocess.run(command, capture_output=True, text=True,
                            encoding="utf-8", errors="replace", timeout=60)
    if result.stdout:
        print(result.stdout, end="", flush=True)
    if result.stderr:
        print(result.stderr, end="", file=sys.stderr, flush=True)
    return result.returncode


def check_loader_smali():
    path = ROOT / "app/src/main/java/dev/mindlink/xposed/HookEntry.java"
    before = hashlib.sha256(path.read_bytes()).hexdigest()
    actual = path.read_text(encoding="utf-8")
    assert 'TARGET_PACKAGE = "com.tencent.mm"' in actual
    assert "!TARGET_PACKAGE.equals(lpparam.packageName)" in actual
    assert "!TARGET_PACKAGE.equals(lpparam.processName)" in actual
    assert 'XposedHelpers.findAndHookMethod(\n                    Application.class,\n                    "attach"' in actual
    assert "FeatureBootstrap.init(lpparam, attached);" in actual
    assert "doInit(lpparam);" in actual
    assert before == hashlib.sha256(path.read_bytes()).hexdigest()
    print("PASS HookEntry unified attach/bootstrap source gate")
    print(f"SHA256 {path}: {before}")


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path)
    parser.add_argument("--loader-smali", action="store_true")
    parser.add_argument("--suite", choices=("all", "database", "bootstrap"), default="all")
    parser.add_argument("--case", action="append", choices=DATABASE_CASES + BOOTSTRAP_CASES)
    args = parser.parse_args()
    if args.loader_smali:
        check_loader_smali()
        return 0
    if args.jdk is None:
        parser.error("--jdk is required for Java checks")
    suffix = ".exe" if (args.jdk / "bin/javac.exe").is_file() else ""
    javac = args.jdk / ("bin/javac" + suffix)
    java = args.jdk / ("bin/java" + suffix)
    if not javac.is_file() or not java.is_file():
        parser.error("--jdk must contain bin/javac and bin/java")
    failures = []
    with tempfile.TemporaryDirectory(prefix="mindlink-database-capture-") as temporary:
        for suite, production, entrypoint, cases in (
            ("database", ("HostDatabaseBridge", "ReadOnlySql"), "DatabaseCaptureChecks", DATABASE_CASES),
            ("bootstrap", ("FeatureBootstrap",), "FeatureBootstrapChecks", BOOTSTRAP_CASES),
        ):
            if args.suite not in ("all", suite):
                continue
            classes = Path(temporary) / suite
            classes.mkdir()
            sources = sorted((TESTS / "common").rglob("*.java"))
            sources += sorted((TESTS / suite).rglob("*.java"))
            sources += [ROOT / "app/src/main/java/dev/mindlink/feature" / (name + ".java")
                        for name in production]
            print(f"Compile real {', '.join(production)} ({suite} isolated source set)", flush=True)
            code = execute([str(javac), "-J-Duser.language=en", "-J-Duser.country=US",
                            "-encoding", "UTF-8", "--release", "21", "-sourcepath",
                            str(TESTS / suite), "-d", str(classes), *map(str, sources)])
            if code:
                failures.append(f"{suite}: compilation (exit {code})")
                continue
            for case in cases:
                if args.case and case not in args.case:
                    continue
                code = execute([str(java), "-cp", str(classes),
                                "dev.mindlink.feature." + entrypoint, case])
                if code:
                    failures.append(f"{suite}/{case} (exit {code})")
    if failures:
        print("FAILED: " + "; ".join(failures), file=sys.stderr)
        return 1
    print("All requested real-source database capture/bootstrap checks passed.")
    print("Not exercised: real ART/Xposed interception, native DexKit, Android storage or device startup.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
