#requires -Version 7.2
# Local synthetic-key integration test. Never supply a production keystore here.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$UnsignedApk,
    [Parameter(Mandatory)][string]$ScratchDirectory,
    [string]$SdkRoot = $env:ANDROID_SDK_ROOT
)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
if ([string]::IsNullOrWhiteSpace($SdkRoot)) { $SdkRoot = $env:ANDROID_HOME }
if (Test-Path -LiteralPath $ScratchDirectory) { throw 'Use a fresh scratch directory.' }
$scratch = [IO.Path]::GetFullPath($ScratchDirectory)
New-Item -ItemType Directory -Path $scratch > $null
$keystore = Join-Path $scratch 'synthetic.jks'
$certificate = Join-Path $scratch 'synthetic.der'
$signed = Join-Path $scratch 'synthetic-signed.apk'
$wrongCertOutput = Join-Path $scratch 'wrong-cert.apk'
$badHashOutput = Join-Path $scratch 'bad-hash.apk'
$oldFixtureSecret = [Environment]::GetEnvironmentVariable('PHASE4_TEST_PASSWORD', 'Process')
$secretBefore = @(
    [Environment]::GetEnvironmentVariable('PHASE4_SIGN_STORE_PASSWORD', 'Process'),
    [Environment]::GetEnvironmentVariable('PHASE4_SIGN_KEY_PASSWORD', 'Process')
)
$fixturePassword = [guid]::NewGuid().ToString('N')
$securePassword = ConvertTo-SecureString $fixturePassword -AsPlainText -Force
$keytool = Join-Path (Split-Path (Get-Command java).Source) 'keytool.exe'
$helper = Join-Path $PSScriptRoot 'sign-prototype-apk.ps1'
try {
    [Environment]::SetEnvironmentVariable('PHASE4_TEST_PASSWORD', $fixturePassword, 'Process')
    $generation = & $keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias synthetic `
        -dname 'CN=Synthetic Fixture' -keyalg RSA -keysize 2048 -validity 1 `
        -storepass:env PHASE4_TEST_PASSWORD -keypass:env PHASE4_TEST_PASSWORD 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'Synthetic fixture generation failed.' }
    $export = & $keytool -exportcert -keystore $keystore -alias synthetic -file $certificate `
        -storepass:env PHASE4_TEST_PASSWORD 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'Synthetic certificate export failed.' }
    $arguments = @{
        UnsignedApk = $UnsignedApk
        Keystore = $keystore
        KeyAlias = 'synthetic'
        ExpectedUnsignedSha256 = (Get-FileHash -LiteralPath $UnsignedApk).Hash
        ExpectedCertSha256 = (Get-FileHash -LiteralPath $certificate).Hash
        SdkRoot = $SdkRoot
        StorePassword = $securePassword
        KeyPassword = $securePassword
    }
    & $helper @arguments -SignedApk $signed > $null
    if (-not (Test-Path -LiteralPath $signed)) { throw 'Valid signed output missing.' }

    $rejectedOverwrite = $false
    try { & $helper @arguments -SignedApk $signed > $null } catch { $rejectedOverwrite = $true }
    if (-not $rejectedOverwrite) { throw 'Existing output was not protected.' }

    $expectedHash = $arguments.ExpectedUnsignedSha256
    $arguments.ExpectedUnsignedSha256 = '0' * 64
    $rejectedHash = $false
    try { & $helper @arguments -SignedApk $badHashOutput > $null } catch { $rejectedHash = $true }
    if (-not $rejectedHash -or (Test-Path -LiteralPath $badHashOutput)) { throw 'Input tampering was not rejected.' }
    $arguments.ExpectedUnsignedSha256 = $expectedHash

    $arguments.ExpectedCertSha256 = '0' * 64
    $rejectedCertificate = $false
    try { & $helper @arguments -SignedApk $wrongCertOutput > $null } catch { $rejectedCertificate = $true }
    if (-not $rejectedCertificate -or (Test-Path -LiteralPath $wrongCertOutput)) { throw 'Wrong signing identity was not rejected.' }
    if ((Get-FileHash -LiteralPath $UnsignedApk).Hash -ne $expectedHash) { throw 'The source APK changed.' }
    if ([Environment]::GetEnvironmentVariable('PHASE4_SIGN_STORE_PASSWORD', 'Process') -cne $secretBefore[0] -or
        [Environment]::GetEnvironmentVariable('PHASE4_SIGN_KEY_PASSWORD', 'Process') -cne $secretBefore[1]) {
        throw 'Signing environment was not restored.'
    }
    Write-Output 'Six signing checks passed: valid signature, overwrite protection, input hash, certificate identity, source integrity, secret cleanup.'
} finally {
    if ($null -eq $oldFixtureSecret) {
        [Environment]::SetEnvironmentVariable('PHASE4_TEST_PASSWORD', [NullString]::Value, 'Process')
    } else {
        [Environment]::SetEnvironmentVariable('PHASE4_TEST_PASSWORD', $oldFixtureSecret, 'Process')
    }
    $securePassword.Dispose()
    foreach ($fixtureFile in @($keystore, $certificate, $signed, $wrongCertOutput, $badHashOutput)) {
        if (Test-Path -LiteralPath $fixtureFile) { Remove-Item -LiteralPath $fixtureFile }
    }
    if ((Test-Path -LiteralPath $scratch) -and @(Get-ChildItem -LiteralPath $scratch -Force).Count -eq 0) {
        Remove-Item -LiteralPath $scratch
    }
}
