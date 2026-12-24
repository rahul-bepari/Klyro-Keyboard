# Builds GlassKeyboard.apk without Android Studio (Windows 64-bit).
$ErrorActionPreference = 'Stop'
$tools = 'C:\glass-tools'
$sdk = "$tools\sdk"
New-Item -ItemType Directory -Force $tools, "$sdk\cmdline-tools" | Out-Null

function Get-Zip($url, $dest) {
    $zip = "$tools\download.zip"
    curl.exe -L --fail -o $zip $url
    if ($LASTEXITCODE -ne 0) { throw "Download failed: $url" }
    Expand-Archive $zip -DestinationPath $dest -Force
    Remove-Item $zip
}

if (!(Test-Path "$tools\jdk")) {
    Write-Host 'Downloading Java 17...'
    Get-Zip 'https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse' "$tools\jdk-tmp"
    Move-Item (Get-ChildItem "$tools\jdk-tmp")[0].FullName "$tools\jdk"
}
$env:JAVA_HOME = "$tools\jdk"
$env:ANDROID_HOME = $sdk

$manager = "$sdk\cmdline-tools\latest\bin\sdkmanager.bat"
if (!(Test-Path $manager)) {
    Write-Host 'Downloading Android command-line tools...'
    Get-Zip 'https://dl.google.com/android/repository/commandlinetools-win-15859902_latest.zip' "$tools\clt-tmp"
    Move-Item "$tools\clt-tmp\cmdline-tools" "$sdk\cmdline-tools\latest"
}
Write-Host 'Type y and press Enter to accept each Android licence.'
& $manager "--sdk_root=$sdk" --licenses
& $manager "--sdk_root=$sdk" 'platforms;android-35' 'build-tools;34.0.0'
if ($LASTEXITCODE -ne 0) { throw 'SDK install failed' }

if (!(Test-Path "$tools\gradle-8.9")) {
    Write-Host 'Downloading Gradle...'
    Get-Zip 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' $tools
}
& "$tools\gradle-8.9\bin\gradle.bat" -p $PSScriptRoot assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'Build failed. Screenshot the first error above.' }
Copy-Item "$PSScriptRoot\app\build\outputs\apk\debug\app-debug.apk" "$PSScriptRoot\GlassKeyboard.apk" -Force
Write-Host "DONE: $PSScriptRoot\GlassKeyboard.apk" -ForegroundColor Green
