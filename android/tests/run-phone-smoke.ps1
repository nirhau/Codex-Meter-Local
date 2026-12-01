param(
    [Parameter(Mandatory)][ValidatePattern('^emulator-\d+$')][string]$Serial,
    [Parameter(Mandatory)][string]$OutputDirectory
)

$ErrorActionPreference = 'Stop'
$android = Split-Path $PSScriptRoot
$sdk = $env:ANDROID_HOME
$platform = Join-Path $sdk 'platforms/android-36/android.jar'
$tools = Join-Path $sdk 'build-tools/36.0.0'
$adb = Join-Path $sdk 'platform-tools/adb.exe'
$signing = Join-Path $android '.local-signing'
$release = Join-Path $android 'app/build/outputs/apk/release/app-release.apk'
$appClasses = Join-Path $android 'app/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes'
$sharedClasses = Join-Path $android 'shared/build/classes/java/main'
$null = New-Item -ItemType Directory -Path $OutputDirectory
$out = (Resolve-Path $OutputDirectory).Path

function Invoke-Checked([string]$Executable, [string[]]$Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$(Split-Path $Executable -Leaf) exited with $LASTEXITCODE"
    }
}

$network = Invoke-Checked $adb @('-s', $Serial, 'shell', 'dumpsys', 'connectivity')
if (!($network -match '^Active default network: none\s*$')) {
    throw 'Disable network access inside the disposable emulator first.'
}
Invoke-Checked (Join-Path $env:JAVA_HOME 'bin/javac.exe') @(
    '-encoding', 'UTF-8', '--release', '17',
    '-classpath', "$platform;$appClasses;$sharedClasses",
    '-d', $out, (Join-Path $PSScriptRoot 'PhoneSmoke.java')
)
Invoke-Checked (Join-Path $tools 'd8.bat') @(
    '--lib', $platform, '--min-api', '26', '--output', $out,
    (Join-Path $out 'dev/bennett/codexmeter/PhoneSmoke.class')
)
$unsigned = Join-Path $out 'smoke-unsigned.apk'
$aligned = Join-Path $out 'smoke-aligned.apk'
$testApk = Join-Path $out 'smoke.apk'
Invoke-Checked (Join-Path $tools 'aapt2.exe') @(
    'link', '-I', $platform, '--manifest', (Join-Path $PSScriptRoot 'phone-smoke-manifest.xml'),
    '--min-sdk-version', '26', '--target-sdk-version', '36', '-o', $unsigned
)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open($unsigned, [IO.Compression.ZipArchiveMode]::Update)
try {
    $null = [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, (Join-Path $out 'classes.dex'), 'classes.dex'
    )
} finally {
    $zip.Dispose()
}
Invoke-Checked (Join-Path $tools 'zipalign.exe') @('-f', '4', $unsigned, $aligned)
Invoke-Checked (Join-Path $tools 'apksigner.bat') @(
    'sign', '--ks', (Join-Path $signing 'codex-meter-local.p12'),
    '--ks-pass', "file:$(Join-Path $signing 'password')", '--out', $testApk, $aligned
)
Invoke-Checked $adb @('-s', $Serial, 'install', '-r', $release)
Invoke-Checked $adb @('-s', $Serial, 'install', '-r', $testApk)
Invoke-Checked $adb @('-s', $Serial, 'shell', 'pm', 'grant',
    'dev.codexmeter.local', 'android.permission.POST_NOTIFICATIONS')
Invoke-Checked $adb @('-s', $Serial, 'shell', 'appops', 'set',
    'dev.codexmeter.local', 'SCHEDULE_EXACT_ALARM', 'allow')
# Avoid reusing an existing single-task dashboard while Instrumentation waits for its launch.
Invoke-Checked $adb @('-s', $Serial, 'shell', 'am', 'force-stop', 'dev.codexmeter.local')
$result = Invoke-Checked $adb @('-s', $Serial, 'shell', 'am', 'instrument', '-w', '-r',
    'dev.codexmeter.local.smoke/dev.bennett.codexmeter.PhoneSmoke')
$result
if (!($result -match '^INSTRUMENTATION_CODE: -1$') -or !($result -match '^PASS:')) {
    throw 'The Android smoke test failed.'
}
