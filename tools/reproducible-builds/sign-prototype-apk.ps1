#requires -Version 7.2
<#
.SYNOPSIS
Signs one locally reviewed prototype APK without rebuilding or publishing it.
.DESCRIPTION
Requires the expected input hash and the owner's signing-certificate fingerprint.
Passwords are prompted securely unless supplied as SecureString test inputs.
The official attested-release workflow remains sign-release.sh.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$UnsignedApk,
    [Parameter(Mandatory)][string]$SignedApk,
    [Parameter(Mandatory)][string]$Keystore,
    [Parameter(Mandatory)][string]$KeyAlias,
    [Parameter(Mandatory)][string]$ExpectedUnsignedSha256,
    [Parameter(Mandatory)][string]$ExpectedCertSha256,
    [string]$SdkRoot = $env:ANDROID_SDK_ROOT,
    [Security.SecureString]$StorePassword,
    [Security.SecureString]$KeyPassword
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
if ([string]::IsNullOrWhiteSpace($SdkRoot)) { $SdkRoot = $env:ANDROID_HOME }
$inputHash = ($ExpectedUnsignedSha256 -replace '\s', '').ToLowerInvariant()
$certificateHash = ($ExpectedCertSha256 -replace '[:\s]', '').ToLowerInvariant()
if ($inputHash -notmatch '^[a-f0-9]{64}$' -or $certificateHash -notmatch '^[a-f0-9]{64}$') {
    throw 'Expected SHA-256 values must contain exactly 64 hexadecimal digits.'
}
if (-not (Test-Path -LiteralPath $UnsignedApk -PathType Leaf)) { throw 'Unsigned APK not found.' }
if (-not (Test-Path -LiteralPath $Keystore -PathType Leaf)) { throw 'Local keystore not found.' }
$sourcePath = (Resolve-Path -LiteralPath $UnsignedApk).ProviderPath
$keystorePath = (Resolve-Path -LiteralPath $Keystore).ProviderPath
$targetPath = [IO.Path]::GetFullPath($SignedApk)
$targetParent = [IO.Path]::GetDirectoryName($targetPath)
if ($targetPath -eq $sourcePath -or (Test-Path -LiteralPath $targetPath)) {
    throw 'Choose a new output file; existing files and the input are never overwritten.'
}
if (-not (Test-Path -LiteralPath $targetParent -PathType Container)) { throw 'Output directory must already exist.' }
if ((Get-FileHash -LiteralPath $sourcePath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $inputHash) {
    throw 'Unsigned APK checksum mismatch. No signing was attempted.'
}
$catalog = Get-Content -LiteralPath (Join-Path $PSScriptRoot '../../gradle/libs.versions.toml') -Raw
$buildTools = [regex]::Match($catalog, '(?m)^buildTools\s*=\s*"([^"]+)"').Groups[1].Value
if ([string]::IsNullOrWhiteSpace($SdkRoot) -or [string]::IsNullOrWhiteSpace($buildTools)) {
    throw 'Configure the Android SDK and the repository Build Tools version.'
}
$signerJar = Join-Path $SdkRoot "build-tools/$buildTools/lib/apksigner.jar"
$zipalign = Join-Path $SdkRoot "build-tools/$buildTools/zipalign.exe"
if (-not (Test-Path -LiteralPath $signerJar) -or -not (Test-Path -LiteralPath $zipalign)) {
    throw 'Required Android signing tools are not installed.'
}
$javaTool = (Get-Command java -ErrorAction Stop).Source
$alignmentOutput = & $zipalign -c -P 16 4 $sourcePath 2>&1
if ($LASTEXITCODE -ne 0) { throw 'APK alignment check failed. Rebuild the unsigned artifact.' }
if ($null -eq $StorePassword) { $StorePassword = Read-Host 'Local keystore password' -AsSecureString }
if ($null -eq $KeyPassword) { $KeyPassword = Read-Host 'Local key password' -AsSecureString }

$secretNames = @('PHASE4_SIGN_STORE_PASSWORD', 'PHASE4_SIGN_KEY_PASSWORD')
$previousSecrets = @{}
foreach ($secretName in $secretNames) {
    $previousSecrets[$secretName] = [Environment]::GetEnvironmentVariable($secretName, 'Process')
}
function Set-SecretEnvironment([string]$Name, [Security.SecureString]$Secret) {
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secret)
    try {
        [Environment]::SetEnvironmentVariable($Name, [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer), 'Process')
    } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}
$temporaryFiles = @(
    (Join-Path $targetParent ('.phase4-sign-' + [guid]::NewGuid().ToString('N') + '.apk')),
    (Join-Path $targetParent ('.phase4-sign-' + [guid]::NewGuid().ToString('N') + '.apk'))
)
try {
    Set-SecretEnvironment $secretNames[0] $StorePassword
    Set-SecretEnvironment $secretNames[1] $KeyPassword
    foreach ($temporaryFile in $temporaryFiles) {
        $signOutput = & $javaTool -jar $signerJar sign --ks $keystorePath --ks-key-alias $KeyAlias `
            --ks-pass env:PHASE4_SIGN_STORE_PASSWORD --key-pass env:PHASE4_SIGN_KEY_PASSWORD `
            --deterministic-dsa-signing true --min-sdk-version 26 `
            --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true `
            --v4-signing-enabled false --out $temporaryFile $sourcePath 2>&1
        if ($LASTEXITCODE -ne 0) { throw 'Local APK signing failed. Check the key configuration privately.' }
    }
    if ((Get-FileHash -LiteralPath $temporaryFiles[0]).Hash -ne (Get-FileHash -LiteralPath $temporaryFiles[1]).Hash) {
        throw 'Signing was not deterministic. No output was promoted.'
    }
    $verificationOutput = & $javaTool -jar $signerJar verify --print-certs $temporaryFiles[0] 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'Signed APK verification failed.' }
    # Build Tools may report one certificate for each verified signing scheme.
    $fingerprints = [regex]::Matches(($verificationOutput -join "`n"), '(?m)^(?:Signer #\d+(?:\s+\([^\r\n]*\))?|V[0-9.]+ Signer:)[ \t]+certificate SHA-256 digest:[ \t]*([a-fA-F0-9]{64})[ \t]*\r?$')
    $identities = @($fingerprints | ForEach-Object { $_.Groups[1].Value.ToLowerInvariant() } | Sort-Object -Unique)
    if ($identities.Count -ne 1 -or $identities[0] -ne $certificateHash) {
        throw 'Signing-certificate mismatch. No output was promoted.'
    }
    if ((Get-FileHash -LiteralPath $sourcePath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $inputHash) {
        throw 'The input changed during signing. No output was promoted.'
    }
    Move-Item -LiteralPath $temporaryFiles[0] -Destination $targetPath
    Write-Output 'Prototype APK signed and verified locally. No upload performed.'
} finally {
    foreach ($secretName in $secretNames) {
        $previousValue = $previousSecrets[$secretName]
        if ($null -eq $previousValue) {
            [Environment]::SetEnvironmentVariable($secretName, [NullString]::Value, 'Process')
        } else {
            [Environment]::SetEnvironmentVariable($secretName, $previousValue, 'Process')
        }
    }
    foreach ($temporaryFile in $temporaryFiles) {
        if (Test-Path -LiteralPath $temporaryFile) { Remove-Item -LiteralPath $temporaryFile }
    }
}
