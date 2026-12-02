"""Compile the real libxposed service receiver against Android doubles and run the protocol checks."""

import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

sys.stdout.reconfigure(encoding="utf-8", errors="replace")

ROOT = Path(__file__).resolve().parents[2]


def checks(jdk, output):
    classes = output / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    sources = sorted((ROOT / "scripts/tests/xposed-service").rglob("*.java"))
    sources += [ROOT / "app/src/main/java/dev/mindlink/xposed" / name for name in ("XposedServiceHelper.java", "XposedProvider.java")]
    compiled = subprocess.run([str(jdk / "bin/javac.exe"), "-J-Duser.language=en", "-J-Duser.country=US", "-encoding", "UTF-8",
                               "--release", "11", "-d", str(classes), *map(str, sources)],
                              capture_output=True, text=True, encoding="utf-8", errors="replace")
    if compiled.returncode:
        print(compiled.stdout + compiled.stderr)
        return compiled.returncode
    result = subprocess.run([str(jdk / "bin/java.exe"), "-cp", str(classes), "dev.mindlink.xposed.XposedServiceChecks"],
                            capture_output=True, text=True, encoding="utf-8", errors="replace")
    print(result.stdout + result.stderr)
    return result.returncode


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="mindlink-xposed-service-") as temporary:
        return checks(args.jdk, Path(temporary))


if __name__ == "__main__":
    raise SystemExit(main())
