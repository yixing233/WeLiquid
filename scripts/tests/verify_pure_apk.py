"""Verify a pure-source Gradle release APK (alignment, signing, Xposed metadata, native libs, and DEX)."""

import argparse
import pathlib
import subprocess
import sys
import tempfile
import zipfile

DEFAULT_CERT_SHA256 = "5336c26ab2ec4eebebb4facc3e0f2d03d075f6a758e0ae135efa956493e581bf"

REQUIRED_ENTRIES = (
    "META-INF/xposed/java_init.list",
    "META-INF/xposed/module.prop",
    "META-INF/xposed/scope.list",
    "lib/arm64-v8a/libdexkit.so",
    "assets/weliquid/THIRD-PARTY-NOTICES.md",
    "assets/weliquid/licenses/LUCIDE-ISC.txt",
)

EXPECTED_DEX_CLASSES = (
    "Ldev/weliquid/xposed/ModuleEntry;",
    "Ldev/weliquid/xposed/HookEntry;",
    "Ldev/weliquid/feature/FeatureBootstrap;",
    "Ldev/weliquid/feature/DiscoverPageCards;",
    "Ldev/weliquid/feature/HomeSidePanelMultiTask;",
    "Ldev/weliquid/feature/DexKitNativeLoader;",
    "Ldev/weliquid/compose/SidePanelUi;",
    "Ldev/weliquid/compose/SettingsUi;",
    "Ldev/weliquid/compose/DesktopUi;",
)

FORBIDDEN_DEX_PREFIXES = (
    "Lio/github/libxposed/api/",
    "Lwex/ui/core/",
    "Ldev/mindlink/",
)

FORBIDDEN_DEX_CLASSES = (
    "Ldev/weliquid/feature/ComposePayloadLoader;",
    "Ldev/weliquid/feature/AdaptProgressCard;",
    "Ldev/weliquid/feature/DexKitAutoAdapt;",
)


def parse_cert_sha256(verify_output: str) -> str:
    marker = "certificate SHA-256 digest:"
    for line in verify_output.splitlines():
        if marker in line:
            return line.split(marker, 1)[1].strip().lower()
    return ""


def collect_dex_classes(apk_path: pathlib.Path, dexdump: pathlib.Path, dex_names: list[str]) -> set[str]:
    classes: set[str] = set()
    with zipfile.ZipFile(apk_path) as zf, tempfile.TemporaryDirectory(prefix="weliquid-verify-") as td:
        for dex_name in dex_names:
            dex_file = pathlib.Path(td) / dex_name
            dex_file.write_bytes(zf.read(dex_name))
            out = subprocess.check_output([str(dexdump), str(dex_file)], text=True, errors="replace")
            for line in out.splitlines():
                if "Class descriptor" in line:
                    start = line.find("'")
                    end = line.rfind("'")
                    if 0 <= start < end:
                        classes.add(line[start + 1:end])
    return classes


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=pathlib.Path)
    parser.add_argument("--jdk", required=True, type=pathlib.Path)
    parser.add_argument("--build-tools", required=True, type=pathlib.Path)
    parser.add_argument("--expected-cert-sha256", default=DEFAULT_CERT_SHA256)
    parser.add_argument("--unsigned", action="store_true")
    args = parser.parse_args()

    apk = args.apk.resolve()
    if not apk.is_file():
        raise FileNotFoundError(f"APK not found: {apk}")

    zipalign = args.build_tools / ("zipalign.exe" if sys.platform == "win32" else "zipalign")
    res = subprocess.run([str(zipalign), "-c", "-p", "4", str(apk)],
                         capture_output=True, text=True, encoding="utf-8", errors="replace")
    if res.returncode != 0:
        raise AssertionError(f"zipalign verification failed:\n{res.stdout}\n{res.stderr}")

    if not args.unsigned:
        java = args.jdk / "bin" / ("java.exe" if sys.platform == "win32" else "java")
        apksigner = args.build_tools / "lib" / "apksigner.jar"
        sig_res = subprocess.run([str(java), "-jar", str(apksigner), "verify", "--print-certs", str(apk)],
                                 capture_output=True, text=True, encoding="utf-8", errors="replace")
        if sig_res.returncode != 0:
            raise AssertionError(f"apksigner verify failed:\n{sig_res.stdout}\n{sig_res.stderr}")
        actual_sha = parse_cert_sha256(sig_res.stdout)
        expected_sha = args.expected_cert_sha256.strip().lower()
        if actual_sha != expected_sha:
            raise AssertionError(f"Certificate SHA-256 mismatch: expected {expected_sha}, got {actual_sha}")

    with zipfile.ZipFile(apk) as zf:
        names = set(zf.namelist())

    missing_entries = [entry for entry in REQUIRED_ENTRIES if entry not in names]
    if missing_entries:
        raise AssertionError(f"Missing required APK entries: {missing_entries}")

    payload_bins = sorted(n for n in names if "compose-payload" in n or (n.endswith(".bin") and n != "DebugProbesKt.bin"))
    if payload_bins:
        raise AssertionError(f"Unexpected compose payload binaries remain in APK: {payload_bins}")

    dex_names = sorted(n for n in names if n.startswith("classes") and n.endswith(".dex"))
    if not dex_names:
        raise AssertionError("No classes*.dex found in APK")

    dexdump = args.build_tools / ("dexdump.exe" if sys.platform == "win32" else "dexdump")
    classes = collect_dex_classes(apk, dexdump, dex_names)

    missing_classes = [cls for cls in EXPECTED_DEX_CLASSES if cls not in classes]
    if missing_classes:
        raise AssertionError(f"Missing expected classes in DEX: {missing_classes}")

    leaked = sorted(cls for cls in classes if any(cls.startswith(prefix) for prefix in FORBIDDEN_DEX_PREFIXES))
    if leaked:
        raise AssertionError(f"Forbidden compileOnly libxposed-api classes leaked into DEX: {leaked}")

    forbidden = [cls for cls in FORBIDDEN_DEX_CLASSES if cls in classes]
    if forbidden:
        raise AssertionError(f"Forbidden legacy classes found in DEX: {forbidden}")

    print(
        f"PASS: pure Gradle APK verified ({apk.name}, {apk.stat().st_size} bytes, "
        f"{len(dex_names)} dex, {len(classes)} classes, 0 leaked libxposed-api)"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
