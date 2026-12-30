"""Run WexStore immutable copy-on-write snapshot correctness, concurrency, and benchmark checks.

Usage: python -I scripts/tests/wexstore_checks.py --jdk <JDK root> [--bench-only]
"""

import argparse
from pathlib import Path
import subprocess
import sys
import tempfile

sys.stdout.reconfigure(encoding="utf-8", errors="replace")
ROOT = Path(__file__).resolve().parents[2]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", required=True, type=Path)
    parser.add_argument("--bench-only", action="store_true")
    args = parser.parse_args()
    executable = ".exe" if sys.platform == "win32" else ""
    with tempfile.TemporaryDirectory(prefix="weliquid-wexstore-") as temporary:
        sources = sorted((ROOT / "scripts/tests/wexstore").rglob("*.java"))
        sources.append(ROOT / "app/src/main/java/dev/weliquid/WexStore.java")
        commands = [
            [str(args.jdk / ("bin/javac" + executable)), "-J-Duser.language=en", "-J-Duser.country=US",
             "-encoding", "UTF-8", "-d", temporary, *map(str, sources)],
            [str(args.jdk / ("bin/java" + executable)), "-cp", temporary,
             "dev.weliquid.WexStoreChecks", *(["--bench-only"] if args.bench_only else [])],
        ]
        for command in commands:
            result = subprocess.run(command, capture_output=True, text=True,
                                    encoding="utf-8", errors="replace", timeout=120)
            print(result.stdout + result.stderr, end="")
            if result.returncode:
                return result.returncode
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
