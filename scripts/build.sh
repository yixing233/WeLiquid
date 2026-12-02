#!/bin/bash
# WeLiquid 纯源码 Gradle 构建脚本（Linux / macOS）
#
# 用法：
#   bash scripts/build.sh
#   MINDLINK_ONLINE=1 bash scripts/build.sh
#   MINDLINK_KEYSTORE=/path/to/app.jks MINDLINK_KS_PASS=... MINDLINK_KEY_ALIAS=... bash scripts/build.sh
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"

log() { printf '\n=== %s\n' "$*"; }
die() { printf 'FAIL: %s\n' "$*" >&2; exit 1; }

JDK=${MINDLINK_JDK:-$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")}
SDK=${MINDLINK_SDK:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/root/tools/sdk}}}
PYTHON=${MINDLINK_PYTHON:-$(command -v python3)}
GRADLE=${MINDLINK_GRADLE:-$root/gradlew}
BT=$(printf '%s\n' "$SDK"/build-tools/*/ | sort -V | tail -1 | sed 's:/*$::')

[ -d "$JDK" ] || die "JDK not found: $JDK"
[ -d "$SDK/platforms" ] || die "Android SDK not found: $SDK"
[ -n "$BT" ] && [ -d "$BT" ] || die "Android build-tools not found under $SDK"
[ -x "$GRADLE" ] || chmod +x "$GRADLE" || true

export JAVA_HOME="$JDK" ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK"

stamp=$(date +%Y%m%d-%H%M)
year=$(date +%Y)
ver_code=$(( (year - 2020) * 100000000 + $(date +%m%d%H%M) ))
git_short=$(git rev-parse --short=7 HEAD 2>/dev/null || true)
ver_name="1.0.0-${stamp}${git_short:+.$git_short}"

BUILD=${MINDLINK_BUILD_ROOT:-$root/build/pure-build-$(date +%Y%m%d-%H%M%S)}
[ ! -e "$BUILD" ] || die "build root must be new: $BUILD"
mkdir -p "$BUILD"

release_dir="$root/app/build/outputs/apk/release"
rm -f "$release_dir"/*.apk

args=(
  -p "$root"
  --no-daemon
  --console=plain
  :app:verifyVendoredSources
  :app:assembleRelease
  "-PmdlVersionCode=$ver_code"
  "-PmdlVersionName=$ver_name"
)
[ "${MINDLINK_ONLINE:-0}" = "1" ] || args+=(--offline)
[ "${MINDLINK_SKIP_LINT:-1}" = "1" ] && args+=(-PmdlSkipLint=true)

ks=${MINDLINK_KEYSTORE:-$root/build/mindlink.jks}
unsigned=0
if [ -f "$ks" ]; then
  args+=("-PmdlKeystore=$ks")
  [ -n "${MINDLINK_KS_PASS:-}" ] && args+=("-PmdlKeystorePassword=$MINDLINK_KS_PASS")
  [ -n "${MINDLINK_KEY_ALIAS:-}" ] && args+=("-PmdlKeyAlias=$MINDLINK_KEY_ALIAS")
  [ -n "${MINDLINK_KEY_PASS:-}" ] && args+=("-PmdlKeyPassword=$MINDLINK_KEY_PASS")
else
  unsigned=1
  args+=("-PmdlKeystore=__unsigned__")
fi

log '[1/2] 编译并打包纯源码 Release APK'
"$GRADLE" "${args[@]}"

if [ "$unsigned" -eq 1 ]; then
  built="$release_dir/app-release-unsigned.apk"
  out="$BUILD/WeLiquid-${ver_name}.unsigned.apk"
  verify_flags=(--unsigned)
else
  built="$release_dir/app-release.apk"
  out="$BUILD/WeLiquid-${ver_name}.apk"
  verify_flags=()
fi
[ -f "$built" ] || built=$(ls -1 "$release_dir"/*.apk | head -1)
cp -f "$built" "$out"

log '[2/2] 校验 APK 结构与签名'
"$PYTHON" -I "$root/scripts/tests/verify_pure_apk.py" \
  --apk "$out" --jdk "$JDK" --build-tools "$BT" "${verify_flags[@]}"

printf '\n完成：%s\n' "$out"
sha256sum "$out"
