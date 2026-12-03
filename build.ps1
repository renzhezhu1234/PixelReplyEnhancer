[CmdletBinding()]
param(
    [switch]$Offline,
    [string]$KeyStore,
    [string]$KeyAlias
)
$ErrorActionPreference = 'Stop'

if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/javac.exe'))) {
    throw 'Set JAVA_HOME to a JDK 17 installation.'
}
if (-not $env:ANDROID_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:ANDROID_HOME 'platforms/android-36/android.jar'))) {
    throw 'Set ANDROID_HOME to an Android SDK with platforms;android-36.'
}
$buildTools = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
if (-not (Test-Path -LiteralPath (Join-Path $buildTools 'apksigner.bat'))) {
    throw 'Install Android SDK Build Tools 36.0.0.'
}
$wrapperJar = Join-Path $PSScriptRoot 'gradle/wrapper/gradle-wrapper.jar'
$expected = '2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046'
if ((Get-FileHash -LiteralPath $wrapperJar -Algorithm SHA256).Hash -ne $expected) {
    throw 'Gradle wrapper JAR checksum mismatch.'
}

if ($KeyStore) { $KeyStore = (Resolve-Path -LiteralPath $KeyStore).Path }
if ($KeyAlias -and -not $KeyStore) { throw '-KeyAlias requires -KeyStore.' }
Push-Location $PSScriptRoot
try {
    $gradleArgs = @('--no-daemon', '--console=plain')
    if ($Offline) { $gradleArgs += '--offline' }
    if (-not $KeyStore) { $gradleArgs += '-PlocalTestSignature=true' }
    & .\gradlew.bat @gradleArgs ':app:assembleRelease'
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }

    $releaseDir = Join-Path $PSScriptRoot 'app/build/outputs/apk/release'
    $apk = Join-Path $releaseDir 'app-release.apk'
    if ($KeyStore) {
        $unsigned = Join-Path $releaseDir 'app-release-unsigned.apk'
        $keyArgs = @('--ks', $KeyStore)
        if ($KeyAlias) { $keyArgs += @('--ks-key-alias', $KeyAlias) }
        & (Join-Path $buildTools 'apksigner.bat') sign @keyArgs --out $apk $unsigned
        if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
    }
    & (Join-Path $buildTools 'apksigner.bat') verify --verbose --print-certs $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
    & (Join-Path $buildTools 'zipalign.exe') -c -P 16 4 $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK alignment verification failed.' }
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk | Format-List
} finally {
    Pop-Location
}
