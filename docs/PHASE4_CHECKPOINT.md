# Phase 4 checkpoint

Branding follow-up: the current prototype is **RelayAid** with a new shield and
mesh icon. See [branding notes](RELAYAID_BRANDING.md). References below to pending
branding describe the earlier checkpoint; the application ID is still retained.

Later discovery hotfix: see [PHASE4_BLUETOOTH_FIX.md](PHASE4_BLUETOOTH_FIX.md).
The verification below describes the pre-hotfix checkpoint. The dedicated
Bluetooth-fix debug APK supersedes earlier debug APKs for the next phone test;
earlier unsigned release APKs do not include that subsequent fix.

Phase 4 adds the emergency prototype and release-readiness materials to the
existing repository. Stop here; no later phase or publication is authorized.
The app name and application ID remain unchanged pending the branding answer.
The unused vector icon is a placeholder for review.

## Completion follow-up

The full debug suite is now **662 passed, zero failures, zero skips**. The prior
24 failures and three skips are resolved. Native SQLite fixtures now use short,
stable names inside Robolectric's isolated per-test directories, avoiding Windows
path limits. No production database, persistence assertion, transport or security
boundary was weakened. The five formerly failing classes first passed all 38
tests in isolation, then passed in the complete suite.

Three ignored command tests were restored with channel-membership assertions.
Phase 4 labels now have 627 translated entries across 33 resource locales, checked
for completeness and format placeholders. Buttons share available width and
status changes use a polite accessibility announcement. Real-device font, RTL
and TalkBack checks are still outstanding.

Six synthetic-key signing integration checks passed: valid signature, overwrite
protection, wrong input hash, wrong certificate, original-file integrity and
process-secret cleanup. The Windows helper signs an already reviewed APK without
rebuilding or uploading. No production key was accessed and no synthetic signed
APK is delivered as a release. See PHASE4_SIGNING_WINDOWS.md.

## Delivered

- Main composer SOS control: fixed public BLE text, timeline emphasis, ten-second
  local debounce and honest submission status. No location or personal data is
  appended. It does not contact official emergency services.
- Persistent rescue role, existing backward-compatible capability announcement,
  and an inbox filtered from accepted public history (latest 100, own messages
  excluded). Panic clear resets the role and local send state.
- Exact SOS recognition uses existing signed MESSAGE bytes; no new wire flags,
  packet schemas, signature rewrites or TTL cap changes. Priority floods bypass
  RANDOM/model/battery suppression, preserving existing validity/dedup checks.
- Existing PowerManager bands supply ordinary-public forwarding budgets of
  1/.5/.25, with charging exemption. SOS, encrypted and control traffic are
  exempt. Known low candidate battery scales scores; unknown remains neutral.
- Visible opt-in debug recording control, OFF at startup; release recording and
  model adapters stay inert. The rescue role works independently in release.
- Privacy addendum, architecture/limitations, three-phone demo, device matrix,
  draft store listing/data-safety worksheet and documentation-only signing
  template plus a verified local signing helper. No production key, account,
  physical device or store publication was accessed.

See [release readiness](PHASE4_RELEASE_READINESS.md) for design/tradeoffs and
[manual demo](PHASE4_MANUAL_DEMO.md) for the expected CSV evidence.

## Verification

| Check | Actual result |
| --- | --- |
| Debug APK assembly | Passed; universal APK supplied |
| Unsigned release APK assembly | Passed, including R8 and resource shrinking |
| Focused debug regression tests | Initial 54 passed; covered again by the full suite |
| Release safety tests | Both pass, including in the full release suite |
| Python analysis/training/export tests | 25 passed at the earlier checkpoint; unchanged tooling |
| Existing tooling plus locale contract | 20 passed |
| Complete debug suite | 662 passed, zero failures, zero skips |
| Complete release unit suite | 661 passed, zero failures, zero skips |
| clientRewriteContractTest | Passed; uses the full debug task |
| Wear shared-source compilation and debug APK assembly | Passed |
| Synthetic-key signing integration | Six checks passed |
| Debug lint | Completed under non-blocking configuration; not clean |

Focused Phase 1-4 debug tests: **54 passed** across eleven classes, including
eight SOS/battery/state tests and three persistent rescue-role tests.
Focused release safety tests: **2 passed**. Existing Python analysis/training/
export tests: **25 passed**; existing tooling plus the locale contract: **20 passed**.

Unit tests exercise synthetic state only. They do not demonstrate physical radio
delivery, energy savings, UI rendering/accessibility or emergency reliability.

The complete suite and release-safety/Wear checks use normal strict dependency
verification and locking, without --write-locks. Previously failing Nostr,
conversation database/repository, admission and media suites now all pass.
The final full-release/contract/Wear invocation succeeded with the updated
1 GiB metadata cap and no metadata-pressure warning. No physical Mesh Lab,
connected/instrumented tests, Wear release APK, coverage-floor or reproducible
two-build comparison has been performed. Unchanged Python analysis tests were
not repeated during this follow-up; the 20 tooling/locale checks were rerun.

## Build metadata

Release unit tests are explicitly enabled using the documented AGP property.
Dependency verification remains enabled. A missing coroutines BOM 1.8.1 POM
checksum was checked against a fresh Maven Central download and the published
SHA-256, then added narrowly to verification-metadata.xml. Dependency locks are
updated for the additional release test configurations. Comparing all locked
dependency coordinates/versions with the pre-update copy found zero changes.
No runtime dependency was added.

The Gradle daemon reported metadata pressure while running Kotlin/Compose, R8 and
lint together. Its metadata cap is increased from 512 MiB to 1 GiB for subsequent
invocations; no verification checks or runtime behavior are disabled.

R8's unused-code report lists RelayEventLogger, RelayCandidateLogger,
RelayDecisionLogger and RelayModel as removed from release. This is build-time
evidence, not signed-release runtime validation. Native libraries that could not
be stripped were packaged with the existing build behavior.

Final lint: **305 errors, 351 warnings and 17 hints**, plus baseline notices. The
19 Phase 4 missing-label translation errors are gone; the SharedPreferences KTX
style warning is resolved. No findings remain in EmergencyPolicy,
EmergencyControls or RescueNodeSettings. The deliberately unused icon is pending
branding approval. The remaining inherited error inventory is 241 translations,
35 permission findings, 19 plural-resource findings, five Compose resource calls,
three indentation findings, one API-level use and one receiver export flag.
They remain unresolved and were not suppressed, downgraded or baselined here.
Successful lint task completion reflects the existing non-blocking configuration,
not clean lint. These inherited whole-app issues still block a release-readiness
claim and need a broader product audit/cleanup.

## Remaining release gates

All rows in [the device matrix](DEVICE_TEST_MATRIX.md) are **not run**. Required
physical Mesh Lab validation, signed-release installation, old-client/Wear
interop, denied permissions, large fonts/TalkBack, screen-off radios and battery
measurements remain outstanding. No live/historical location was read or used.
No completed Play data-safety declaration, certification, public signing or
publication is claimed. Existing optional Nostr/geohash features still require
the full-app privacy audit described in the checklist.

Remaining owner-dependent decisions are the confirmed branding/application ID,
an owned release signing key and sanitized physical test evidence. The code,
translations, test repairs and local signing workflow are supplied for review;
none of those external decisions is represented as completed.

The maximum existing TTL is already 7 for normal public messages. SOS therefore
uses the same cap and gains priority through relay-policy bypass. The rescue
role is informational; it does not verify official status. Public SOS is visible
to mesh participants and any peer can originate the preset. Physical radio sleep
and packet loss can still delay or prevent delivery.

## Test first

1. Extract the source archive and open its existing project root.
2. With JDK 21 and the configured Android SDK, run the focused checks:

   ```powershell
   .\gradlew.bat :app:testDebugUnitTest --tests '*EmergencyPolicyTest' --tests '*RescueNodeSettingsRobolectricTest'
   .\gradlew.bat :app:testReleaseUnitTest --tests '*ReleaseResearchSafetyRobolectricTest'
   ```

3. Install the debug APK on participating test phones, then follow
   PHASE4_MANUAL_DEMO.md with synthetic messages only. Keep raw evidence local.
4. Resolve remaining suite/lint/device gates before a release decision. Branding
   still requires the user's chosen app name and owned application ID.
