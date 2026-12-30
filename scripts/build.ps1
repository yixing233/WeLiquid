# WeLiquid 纯源码 Gradle 构建脚本
#
# 用法（工程根目录）：
#   powershell -ExecutionPolicy Bypass -File scripts/build.ps1
# 产物：build/pure-build-<时间与编号>/WeLiquid-<版本号>.apk；不覆盖已有产物。
# 默认使用离线模式（--offline）；首次拉取依赖请加 -Online。
#
# 可用环境变量覆盖自动探测：
#   MINDLINK_JDK / MINDLINK_SDK / MINDLINK_PYTHON / MINDLINK_GRADLE
#   MINDLINK_KEYSTORE / MINDLINK_KS_PASS / MINDLINK_KEY_ALIAS / MINDLINK_KEY_PASS

param(
  [string]$BuildRoot,
  [switch]$SkipLint,
  [switch]$CandidateSkipSidePanelLint,
  [switch]$Unsigned,
  [switch]$Online,
  [string]$VersionName,
  [int]$VersionCode = 0
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Find-Jdk {
  if ($env:MINDLINK_JDK -and (Test-Path "$($env:MINDLINK_JDK)\bin\javac.exe")) { return $env:MINDLINK_JDK }
  foreach ($g in @(
      "C:\Program Files\Microsoft\jdk-*",
      "C:\Program Files\Eclipse Adoptium\jdk-*",
      "C:\Program Files\Java\jdk-*")) {
    $d = Get-ChildItem -Path $g -Directory -ErrorAction SilentlyContinue |
         Where-Object { Test-Path "$($_.FullName)\bin\javac.exe" } |
         Sort-Object Name -Descending | Select-Object -First 1
    if ($d) { return $d.FullName }
  }
  if ($env:JAVA_HOME -and (Test-Path "$($env:JAVA_HOME)\bin\javac.exe")) { return $env:JAVA_HOME }
  throw "找不到 JDK，请设置 MINDLINK_JDK"
}

function Find-Sdk {
  if ($env:MINDLINK_SDK -and (Test-Path "$($env:MINDLINK_SDK)\platforms")) { return $env:MINDLINK_SDK }
  $c = @()
  if ($env:LOCALAPPDATA) { $c += "$env:LOCALAPPDATA\Android\Sdk" }
  if ($env:ANDROID_HOME) { $c += $env:ANDROID_HOME }
  if ($env:ANDROID_SDK_ROOT) { $c += $env:ANDROID_SDK_ROOT }
  $c += "C:\Android\Sdk"
  foreach ($d in $c) { if ($d -and (Test-Path "$d\platforms")) { return $d } }
  throw "找不到 Android SDK，请设置 MINDLINK_SDK"
}

function Find-Python {
  if ($env:MINDLINK_PYTHON -and (Test-Path $env:MINDLINK_PYTHON)) { return $env:MINDLINK_PYTHON }
  foreach ($g in @(
      "E:\Dev\Python\pyenv\pyenv-win\versions\*\python.exe",
      "$env:USERPROFILE\.pyenv\pyenv-win\versions\*\python.exe",
      "$env:LOCALAPPDATA\Programs\Python\Python3*\python.exe",
      "C:\Python3*\python.exe")) {
    $f = Get-ChildItem -Path $g -ErrorAction SilentlyContinue |
         Sort-Object FullName -Descending | Select-Object -First 1
    if ($f) { return $f.FullName }
  }
  foreach ($n in @("python", "python3")) {
    $cmd = Get-Command $n -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd -and $cmd.Source -and $cmd.Source -match "\.exe$") { return $cmd.Source }
  }
  throw "找不到 Python 3，请设置 MINDLINK_PYTHON"
}

function Find-Gradle {
  if ($env:MINDLINK_GRADLE -and (Test-Path $env:MINDLINK_GRADLE)) { return $env:MINDLINK_GRADLE }
  $candidates = @()
  if ($env:USERPROFILE) {
    $candidates += Get-ChildItem "$env:USERPROFILE\.gradle\wrapper\dists\gradle-9.6.1-bin" -Recurse -Filter gradle.bat -ErrorAction SilentlyContinue |
      Select-Object -ExpandProperty FullName
  }
  if ($candidates.Count -gt 0) { return $candidates[0] }
  $wrapper = Join-Path $root 'gradlew.bat'
  if (Test-Path $wrapper) { return $wrapper }
  throw "找不到 Gradle 9.6.1 或 gradlew.bat，请设置 MINDLINK_GRADLE"
}

$JDK = Find-Jdk
$SDK = Find-Sdk
$PYTHON = Find-Python
$GRADLE = Find-Gradle

$BTDIR = Get-ChildItem "$SDK\build-tools" -Directory -ErrorAction SilentlyContinue |
         Where-Object { Test-Path "$($_.FullName)\zipalign.exe" } |
         Sort-Object Name -Descending | Select-Object -First 1
if (-not $BTDIR) { throw "SDK 里没有可用 build-tools" }
$BT = $BTDIR.FullName

$now = Get-Date
$stamp = $now.ToString('yyyyMMdd-HHmm')
$baseVersion = '1.0.0'
if ([string]::IsNullOrWhiteSpace($VersionName)) {
  $gitShort = $null
  $dirtyTag = ''
  try {
    $gitOut = (& git rev-parse --short=7 HEAD 2>$null)
    if ($LASTEXITCODE -eq 0 -and $gitOut) {
      $trimmed = ($gitOut | Select-Object -First 1).ToString().Trim()
      if ($trimmed -match '^[0-9a-fA-F]{7,}$') {
        $gitShort = $trimmed.ToLowerInvariant()
        $dirtyOut = (& git status --porcelain 2>$null)
        if ($LASTEXITCODE -eq 0 -and ($dirtyOut | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })) {
          $dirtyTag = '-dirty'
        }
      }
    }
  } catch { }
  $effectiveVersionName = if ($gitShort) { "$baseVersion-$stamp.$gitShort$dirtyTag" } else { "$baseVersion-$stamp" }
} else {
  $effectiveVersionName = $VersionName.Trim()
}
$effectiveVersionCode = if ($VersionCode -gt 0) {
  $VersionCode
} else {
  ([int]($now.Year - 2020) * 100000000) + ([int]$now.ToString('MMddHHmm'))
}
$apkVersionTag = [regex]::Replace($effectiveVersionName, '[^A-Za-z0-9._+-]', '-')

if (-not $BuildRoot) {
  $BuildRoot = "$root\build\pure-build-$(Get-Date -Format 'yyyyMMdd-HHmmss')-$([Guid]::NewGuid().ToString('N').Substring(0,8))"
}
$BUILD = [IO.Path]::GetFullPath($BuildRoot)
if (Test-Path -LiteralPath $BUILD) { throw "构建目录必须是新目录，不覆盖已有产物: $BUILD" }
New-Item -ItemType Directory $BUILD -Force | Out-Null

$ksPath = if ($env:MINDLINK_KEYSTORE) { $env:MINDLINK_KEYSTORE } else { "$root\build\mindlink.jks" }
if (-not $Unsigned -and -not (Test-Path $ksPath)) {
  throw "原签名密钥缺失: $ksPath（可用 -Unsigned 构建未签名包）"
}

Write-Host "JDK    : $JDK"
Write-Host "SDK    : $SDK"
Write-Host "BT     : $BT"
Write-Host "Gradle : $GRADLE"
Write-Host "python : $PYTHON"
Write-Host "Version: $effectiveVersionName ($effectiveVersionCode)"
Write-Host ""

$env:JAVA_HOME = $JDK
$env:ANDROID_HOME = $SDK
$env:ANDROID_SDK_ROOT = $SDK
if (-not $env:GRADLE_USER_HOME -and (Test-Path "$root\build\material3-gradle-home")) {
  $env:GRADLE_USER_HOME = "$root\build\material3-gradle-home"
}

$releaseDir = "$root\app\build\outputs\apk\release"
if (Test-Path $releaseDir) {
  Get-ChildItem $releaseDir -Filter '*.apk' -ErrorAction SilentlyContinue | Remove-Item -Force
}

$gradleArgs = @(
  '-p', $root,
  '--no-daemon',
  '--console=plain',
  ':app:verifyVendoredSources',
  ':app:assembleRelease',
  "-PmdlVersionCode=$effectiveVersionCode",
  "-PmdlVersionName=$effectiveVersionName"
)
if (-not $Online) { $gradleArgs += '--offline' }
if ($SkipLint -or $CandidateSkipSidePanelLint) { $gradleArgs += '-PmdlSkipLint=true' }

$jvmArgs = if ($env:MINDLINK_GRADLE_JVMARGS) {
  $env:MINDLINK_GRADLE_JVMARGS
} else {
  # R8 and lintVital share this JVM. Reserve room for both on a clean release build.
  '-Xms64m -Xmx768m -XX:MaxMetaspaceSize=384m -XX:ReservedCodeCacheSize=192m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -XX:CICompilerCount=1 -Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=C:\Windows\Temp'
}
$gradleArgs += "-Dorg.gradle.jvmargs=$jvmArgs"
$gradleArgs += '-Dorg.gradle.workers.max=1'
$gradleArgs += '-Pkotlin.compiler.execution.strategy=in-process'

if ($Unsigned) {
  $gradleArgs += '-PmdlKeystore=__unsigned__'
} else {
  $gradleArgs += "-PmdlKeystore=$ksPath"
  if ($env:MINDLINK_KS_PASS) { $gradleArgs += "-PmdlKeystorePassword=$($env:MINDLINK_KS_PASS)" }
  if ($env:MINDLINK_KEY_ALIAS) { $gradleArgs += "-PmdlKeyAlias=$($env:MINDLINK_KEY_ALIAS)" }
  if ($env:MINDLINK_KEY_PASS) { $gradleArgs += "-PmdlKeyPassword=$($env:MINDLINK_KEY_PASS)" }
}

Write-Host '[1/2] 编译并打包纯源码 Release APK'
& $GRADLE @gradleArgs
if ($LASTEXITCODE -ne 0) { throw "Gradle 构建失败（退出码 $LASTEXITCODE）" }

$builtApk = if ($Unsigned) {
  "$releaseDir\app-release-unsigned.apk"
} else {
  "$releaseDir\app-release.apk"
}
if (-not (Test-Path $builtApk)) {
  $fallback = Get-ChildItem $releaseDir -Filter '*.apk' -ErrorAction SilentlyContinue | Select-Object -First 1
  if (-not $fallback) { throw "未在 $releaseDir 找到输出 APK" }
  $builtApk = $fallback.FullName
}

$suffix = if ($Unsigned) { '.unsigned.apk' } else { '.apk' }
$finalApk = "$BUILD\WeLiquid-$apkVersionTag$suffix"
Copy-Item $builtApk $finalApk -Force

Write-Host '[2/2] 校验 APK 对齐、签名、Xposed 元数据与 DEX'
$verifyArgs = @('-I', "$root\scripts\tests\verify_pure_apk.py", '--apk', $finalApk, '--jdk', $JDK, '--build-tools', $BT)
if ($Unsigned) { $verifyArgs += '--unsigned' }
& $PYTHON @verifyArgs
if ($LASTEXITCODE -ne 0) { throw "verify_pure_apk.py 校验失败（退出码 $LASTEXITCODE）" }

$sizeMB = [Math]::Round((Get-Item $finalApk).Length / 1MB, 2)
$sha = (Get-FileHash $finalApk -Algorithm SHA256).Hash
Write-Host ""
Write-Host "完成：$finalApk"
Write-Host "大小：$sizeMB MB"
Write-Host "SHA-256：$sha"
