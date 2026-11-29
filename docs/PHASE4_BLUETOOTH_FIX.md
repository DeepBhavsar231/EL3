# Phase 4 Bluetooth discovery permission fix

## Symptom and confirmed code defect

The reported symptom is no peers and no messages between participating phones,
despite Nearby Devices permission being allowed. The phone BLE permission manager
unconditionally required both foreground location permissions, including on
Android 12+. Missing either permission prevented scanning/advertising from
starting. Onboarding, background-location prompts and resume checks also imposed
legacy location prerequisites on modern Bluetooth discovery.

This is a confirmed permission-gating defect and a plausible cause of the
reported symptom, not a claim that physical connectivity has been verified.

## Changes

- Phone BLE startup and onboarding share one SDK-dependent permission policy.
  Android 12+ checks SCAN, CONNECT and ADVERTISE; each remains mandatory.
- The phone manifest declares neverForLocation for Bluetooth scans. BLE scan
  results are not used to derive physical location. This follows the
  [Android Bluetooth permission model](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions).
- Modern onboarding/resume no longer requires location services or background
  location merely to use BLE. Optional inherited location features retain their
  own permission checks; this does not describe the entire app as location-free.
- Android 11 and earlier retain their platform's legacy BLE location requirements.
  No physical location was read, enabled, collected or used in verification.
- No packet bytes, signatures, application ID, stored messages, relay policy,
  role defaults or experiment privacy protections change. Wear's separate
  permission adapter remains unchanged.

Five regression tests cover Nearby-only grants, each missing Bluetooth grant,
location not substituting for Bluetooth access, the SDK policy including Android
16, and retained legacy checks. Runtime fixtures use synthetic Robolectric
applications on SDK 28/33; checking the SDK 36 policy is not an Android 16 device
test. The pre-existing notification-permission tests also pass.

## Verification

The final normal-locked Gradle invocation succeeded: **667 debug unit tests and
666 release unit tests passed**, with zero failures, errors or skips. Debug APK
assembly and Wear shared-source Kotlin compilation passed. The focused permission
run also passed all seven tests and debug assembly. The built universal merged
manifest was checked for a single BLUETOOTH_SCAN declaration with neverForLocation.
No physical radio test, connected/instrumented test, new unsigned release APK,
new R8 pass or whole-app lint rerun is claimed for this hotfix. Prior release APKs
predate this fix; use the dedicated Bluetooth-fix debug APK for the next check.
The inherited lint findings documented in PHASE4_CHECKPOINT.md remain unresolved.

## Next manual check only

1. Install the Bluetooth-fix debug APK as an update on both test phones.
2. Keep Bluetooth on, Nearby Devices allowed and diagnostics recording OFF.
3. Open Mesh on both phones, keep the apps visible and wait up to 30 seconds.
4. Check the peer count. Report only whether each phone sees a connected peer;
   do not share names, IDs, locations, screenshots or raw logs.

Do not send another SOS until discovery is confirmed. If a phone rejects the
update, record only the generic installation error and keep existing app data.
