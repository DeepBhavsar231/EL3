# RelayAid prototype branding

The phone and Wear clients use the display name **RelayAid**. The original
navy-and-teal shield contains three linked nodes, representing assistance over
a mesh. Launcher assets cover adaptive, round, monochrome/themed and legacy
launchers. The phone chat/About glyph uses the same shield-and-mesh motif.
Localized display strings, permission explanations, notifications and the
local APK-sharing page use the new name.

The application ID, signing setup, persisted preferences, BLE/Wi-Fi discovery
identifiers, packet formats, verification contexts and upstream links are
retained. Install the new debug APK as an update over the previous prototype;
do not uninstall it to apply the branding. The original public-domain license
and upstream attribution remain in the repository.

This is a branding update to the Phase 4 Bluetooth-fix prototype. It adds no
messaging, rescue or routing behavior. Earlier checkpoint verification counts
refer to those earlier builds, not a new physical-device validation.

## Verification for this update

- `:app:assembleDebug :wear:assembleDebug --max-workers=2` passed on the final
  source state.
- APK inspection verified all 92 packaged phone application labels as RelayAid.
  The application ID and signing certificate match the prior Bluetooth-fix APK.
- Local asset checks cover every declared localized app name, adaptive and
  themed-icon XML, and all ten phone/watch legacy launcher PNG dimensions.
- The icon preview was inspected locally. Source ZIP integrity was checked;
  checksums accompany the deliverables.
- Unit tests, lint, release builds and physical-phone installation/radio tests
  were not rerun for this branding update. Earlier functional test results are
  documented separately.
