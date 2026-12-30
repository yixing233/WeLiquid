param([Parameter(Mandatory=$true)][string]$Serial)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/../../..").Path
$out = 'F:/AI/codex/.tmp/moments-comments-check'
$env:TEMP = 'F:/AI/codex/.tmp'
$env:TMP = $env:TEMP
$env:JAVA_HOME = 'F:/Program Files (x86)/Eclipse Adoptium/jdk-21.0.12.101-hotspot'
$env:JAVA_OPTS = '-Xmx256m -Djava.io.tmpdir=F:/AI/codex/.tmp'
$sdk = 'F:/AI/tools/android/sdk'
$bt = "$sdk/build-tools/37.0.0"
$android = "$sdk/platforms/android-37/android.jar"
$adb = "$sdk/platform-tools/adb.exe"
function Verify-Exit { if ($LASTEXITCODE -ne 0) { throw "Command failed: $LASTEXITCODE" } }
New-Item -ItemType Directory -Force "$out/classes", "$out/dex" | Out-Null
$sources = (Get-ChildItem $PSScriptRoot -Filter '*.java' -Recurse).FullName
& "$env:JAVA_HOME/bin/javac.exe" -J-Xmx128m -encoding UTF-8 -cp $android -d "$out/classes" "$root/app/src/main/java/dev/weliquid/feature/MomentsCommentCards.java" "$root/app/src/main/java/dev/weliquid/feature/MomentsCommentMaterial.java" "$root/app/src/main/java/dev/weliquid/feature/LayoutSafeUpdate.java" $sources
Verify-Exit
$classes = (Get-ChildItem "$out/classes" -Filter '*.class' -Recurse).FullName
& "$env:JAVA_HOME/bin/java.exe" -Xmx192m -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --lib $android --output "$out/dex" $classes
Verify-Exit
& "$bt/aapt2.exe" link -o "$out/check-unsigned.apk" --manifest "$PSScriptRoot/AndroidManifest.xml" -I $android
Verify-Exit
& 'F:/Programs/Python312/python.exe' -I -S -c "import zipfile; p='F:/AI/codex/.tmp/moments-comments-check/'; z=zipfile.ZipFile(p+'check-unsigned.apk','a'); z.write(p+'dex/classes.dex','classes.dex'); z.close()"
Verify-Exit
& "$bt/zipalign.exe" -f 4 "$out/check-unsigned.apk" "$out/check-aligned.apk"
Verify-Exit
& "$bt/apksigner.bat" sign --ks F:/AI/codex/.gradle/android/debug.keystore --ks-pass pass:android --ks-key-alias androiddebugkey --out "$out/check.apk" "$out/check-aligned.apk"
Verify-Exit
& $adb -s $Serial install -r "$out/check.apk"
Verify-Exit
& $adb -s $Serial shell am force-stop dev.weliquid.momentschecks
Verify-Exit
& $adb -s $Serial shell am start -W -n dev.weliquid.momentschecks/dev.weliquid.feature.ChecksActivity
Verify-Exit
$result = & $adb -s $Serial shell run-as dev.weliquid.momentschecks cat files/result.txt
Verify-Exit
$result | Set-Content -Encoding utf8 "$out/result.txt"
$result
if (($result -join " ") -notmatch '^PASS:') { throw 'Android checks failed' }
& $adb -s $Serial shell run-as dev.weliquid.momentschecks rm -f files/layout-result.txt
& $adb -s $Serial shell am start -W -n dev.weliquid.momentschecks/dev.weliquid.feature.LayoutChecksActivity
Verify-Exit
$layout = & $adb -s $Serial shell run-as dev.weliquid.momentschecks cat files/layout-result.txt
Verify-Exit
$layout
if (($layout -join " ") -notmatch '^PASS:') { throw 'Window layout checks failed' }
