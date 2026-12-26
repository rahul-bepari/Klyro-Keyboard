# Builds, signs and audits the release APK. Run build-apk.ps1 once first.
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = 'C:\glass-tools\jdk'
$env:ANDROID_HOME = 'C:\glass-tools\sdk'
$bt = "$env:ANDROID_HOME\build-tools\34.0.0"
$key = "$HOME\glasskeyboard.jks"

Write-Host 'Audit 1: no network or logging code'
$bad = Get-ChildItem "$PSScriptRoot\app\src" -Recurse -Filter *.kt |
    Select-String 'java\.net|android\.net|HttpURL|Socket|WebView|android\.util\.Log|println\(|DownloadManager'
if ($bad) { $bad; throw 'AUDIT FAILED: network or logging code found' }

& 'C:\glass-tools\gradle-8.9\bin\gradle.bat' -p $PSScriptRoot assembleRelease
if ($LASTEXITCODE -ne 0) { throw 'Build failed' }
if (!(Test-Path $key)) {
    & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $key -alias glass -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Glass Keyboard'
    if ($LASTEXITCODE -ne 0) { throw 'Key creation failed' }
}
$aligned = "$PSScriptRoot\app\build\aligned.apk"
$out = "$PSScriptRoot\Klyro-Keyboard-v1.2.0.apk"
& "$bt\zipalign.exe" -f 4 "$PSScriptRoot\app\build\outputs\apk\release\app-release-unsigned.apk" $aligned
& "$bt\apksigner.bat" sign --ks $key --ks-key-alias glass --out $out $aligned
if ($LASTEXITCODE -ne 0) { throw 'Signing failed' }

Write-Host 'Audit 2: the only permission is VIBRATE'
if (& "$bt\aapt2.exe" dump permissions $out | Select-String 'uses-permission' | Where-Object { $_.Line -notmatch "'android\.permission\.VIBRATE'" }) { throw 'AUDIT FAILED: permission found' }
Write-Host 'Audit 3: the APK is not debuggable'
if (& "$bt\aapt2.exe" dump badging $out | Select-String 'application-debuggable') { throw 'AUDIT FAILED: debuggable' }
Write-Host 'Audit 4: signature'
& "$bt\apksigner.bat" verify --print-certs $out
if ($LASTEXITCODE -ne 0) { throw 'AUDIT FAILED: signature' }
Get-FileHash $out -Algorithm SHA256 | Format-List Hash
Write-Host "ALL CHECKS PASSED: $out" -ForegroundColor Green
