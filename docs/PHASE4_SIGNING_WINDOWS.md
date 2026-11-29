# Phase 4 local prototype signing on Windows

The supplied release APK is unsigned. The helper signs an already reviewed APK
without rebuilding it, protects the original file, and never uploads anything.
This is a local prototype workflow; official attested releases still follow
maintainer-release-guide.md and sign-release.sh. Do not publish under the base
project's application ID or represent a prototype as its official release.

Requirements: PowerShell 7.2+, JDK 21 and the Android SDK Build Tools version
declared in gradle/libs.versions.toml. Set ANDROID_SDK_ROOT or ANDROID_HOME locally.
Use an owned local key. No production key was accessed during implementation.

## Prepare locally

1. Put the reviewed unsigned APK in `artifacts/phase4-release-unsigned.apk` inside
   the extracted project. Put its SHA-256 manifest beside it. Compare the file's
   hash with the reviewed manifest before signing:

   ```powershell
   Get-FileHash .\artifacts\phase4-release-unsigned.apk -Algorithm SHA256
   ```

2. Use an existing privately managed signing key, or create a separate prototype
   key outside the repository. This optional command prompts for the password;
   no password belongs in the command, source, logs or chat. The subject uses a
   neutral project label rather than personal details:

   ```powershell
   New-Item -ItemType Directory -Path ..\private-signing
   keytool -genkeypair -keystore ..\private-signing\release.jks -storetype PKCS12 -alias phase4-release -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Local Prototype"
   ```

   Keep this key and its protected backups private. A throwaway test key is not
   suitable for ongoing distribution or updates. Choose a new directory rather
   than replacing an existing key.

3. Obtain the owned key's public SHA-256 certificate fingerprint locally:

   ```powershell
   keytool -list -v -keystore ..\private-signing\release.jks -alias phase4-release
   ```

   Keep the console output local. Use the fingerprint for the selected key;
   never substitute the base project's published signing identity.

## Sign the reviewed APK

From the project root, enter the reviewed APK hash and your certificate's public
fingerprint when prompted. Password prompts are handled separately and securely:

```powershell
$apkHash = Read-Host 'Expected APK SHA-256 from the reviewed manifest'
$certHash = Read-Host 'Owned certificate SHA-256'
.\tools\reproducible-builds\sign-prototype-apk.ps1 -UnsignedApk .\artifacts\phase4-release-unsigned.apk -SignedApk .\artifacts\phase4-signed-local.apk -Keystore ..\private-signing\release.jks -KeyAlias phase4-release -ExpectedUnsignedSha256 $apkHash -ExpectedCertSha256 $certHash
```

The helper checks alignment and the input hash, signs twice to test determinism,
verifies the APK and expected certificate, and promotes the output only after
all checks pass. It refuses to overwrite existing files. Passwords reach the
signing subprocess through temporary process environment variables, not command
arguments or files. Previous environment values are restored in `finally`;
temporary APKs are removed. This is not a guarantee of secure memory/disk erasure.

Gradle continues to produce unsigned releases by default. The example signing
properties file is documentation only and is never loaded automatically.

## Executed helper validation

The integration test creates an isolated one-day synthetic key and checks valid
signing, overwrite protection, wrong input hash, wrong certificate, original APK
integrity and secret-environment cleanup. It deletes its synthetic fixtures and
does not access a production key or phone:

```powershell
.\tools\reproducible-builds\test-sign-prototype-apk.ps1 -UnsignedApk .\artifacts\phase4-release-unsigned.apk -ScratchDirectory .\work\signing-test
```

Use a fresh scratch directory. Six checks passed during implementation. Actual
owner-key signing, signed-release installation and physical Mesh Lab validation
remain separate steps. No signed synthetic test APK is supplied as a release.
