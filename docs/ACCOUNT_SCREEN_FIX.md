# RelayAid account screen correction

The previous account screen displayed a credential form and an inactive login
button even when no account service was configured. The inactive button could
look broken, and entering credentials could never make registration available.

The default build now shows "Registration and login unavailable", explains the
missing account service, hides the unusable credential form, and provides a
primary "Continue with offline features" button leading to the normal dashboard.
When a service is configured, the form explains the account/password requirement
and prevents credential edits during authentication.

This is a screen correction. No account service was supplied, deployed or
connected. Rescue registration, approval and assignments remain unavailable in
this build. No local approval or successful login is simulated. See
`EMERGENCY_BACKEND_API.md` for the integration contract.

## Check on a phone

1. Install the account-screen-fix APK as an update, keeping existing app data.
2. Choose Rescue Agent. Confirm the clear unavailable message replaces the form.
3. Tap Continue with offline features. Confirm the normal dashboard opens.

Use synthetic data only. No credentials are needed for this check.

## Verification scope

The phone debug APK builds successfully. Its application ID and signing
certificate match the previous prototype; all 92 app-label entries are RelayAid.
The account/API JVM test results for this correction are recorded in the
packaged `ACCOUNT_SCREEN_FIX_VERIFICATION.md`.

Phone installation, rendered appearance, accessibility and real-server login
were not tested. Full debug/release suites, release shrinking, watch builds and
lint were not rerun for this screen-only correction. Earlier full-suite results
in `EMERGENCY_UPGRADE_CHECKPOINT.md` describe the previous upgrade.
