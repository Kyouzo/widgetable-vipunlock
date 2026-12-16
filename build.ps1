param(
    [string]$AndroidJar = "C:\Android\platforms\android-37\android.jar",
    [string]$BuildTools = "C:\Android\build-tools\37.0.0",
    [string]$Jdk = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot"
)

$ErrorActionPreference = "Stop"
$mod = Split-Path -Parent $MyInvocation.MyCommand.Path
$root = Split-Path -Parent $mod
$apiJar = Join-Path $root "api-82.jar"
$build = Join-Path $mod "build"
$classesDir = Join-Path $build "classes"
$dexDir = Join-Path $build "dex"
$src = Join-Path $mod "src\com\bench\widgetable\vipunlock\VipHook.java"
$keystore = Join-Path $build "bench.keystore"

if (!(Test-Path $apiJar)) {
    throw "Missing Xposed API jar at $apiJar (de.robv.android.xposed:api:82)"
}
if (!(Test-Path $AndroidJar)) {
    throw "Missing android.jar at $AndroidJar"
}

Remove-Item -Recurse -Force $classesDir, $dexDir -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $classesDir, $dexDir | Out-Null

& "$Jdk\bin\javac.exe" --release 17 -cp "$AndroidJar;$apiJar" -d $classesDir $src
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

& "$Jdk\bin\jar.exe" cf "$build\classes.jar" -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }

& "$BuildTools\d8.bat" --release --min-api 26 --lib $AndroidJar --output $dexDir "$build\classes.jar"
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

& "$BuildTools\aapt2.exe" compile --dir "$mod\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

& "$BuildTools\aapt2.exe" link -o "$build\base.apk" -I $AndroidJar `
    --manifest "$mod\AndroidManifest.xml" -R "$build\res.zip" -A "$mod\assets" `
    --auto-add-overlay --min-sdk-version 26 --target-sdk-version 35
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Copy-Item "$build\base.apk" "$build\unsigned.apk" -Force
& "$Jdk\bin\jar.exe" uf "$build\unsigned.apk" -C $dexDir classes.dex
if ($LASTEXITCODE -ne 0) { throw "dex merge failed" }

if (!(Test-Path $keystore)) {
    & "$Jdk\bin\keytool.exe" -genkeypair -keystore $keystore -alias bench -keyalg RSA `
        -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=Bench"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

& "$BuildTools\zipalign.exe" -f 4 "$build\unsigned.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$outApk = Join-Path $root "WidgetableVipUnlock.apk"
& "$BuildTools\apksigner.bat" sign --ks $keystore --ks-pass pass:android `
    --key-pass pass:android --out $outApk "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& "$BuildTools\apksigner.bat" verify --verbose --print-certs $outApk
Write-Output "Built: $outApk"
