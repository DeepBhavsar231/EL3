# RelayAid emergency dashboard demo

Install the new debug APK as an update over the previous RelayAid prototype on
both phones. Preserve app data. Use synthetic emergency/resource descriptions;
do not use names, contacts, device IDs, locations or actual incidents. Existing
permissions are sufficient; this update adds no permission.

Test one scenario at a time:

1. Open the app. Confirm RelayAid and the two distinct role choices. Enter Normal
   User without logging in. Open mesh chat; confirm existing direct public and
   private messaging still works. Return to the dashboard.
2. Enable the existing public rescue listener on the receiving phone through
   mesh chat's rescue/diagnostics controls. This is a public-message filter,
   not backend responder authorization.
3. On the sender choose Medical, optionally enter `Synthetic assistance`, then
   tap Send SOS once. Confirm the receiver sees the request ID, category and
   description once in public chat and the public rescue inbox. Confirm cooldown
   still blocks immediate repeated sends.
4. Open My SOS requests. Confirm a UUID, creation time, Queued locally and the
   mesh-submission notice. Confirm there is no invented rescue acknowledgement,
   assignment or resolution. A local echo is not delivery evidence.
5. With no connected peers, create a synthetic SOS and confirm it stays queued
   locally. Restart the sender, then reconnect the second phone. Confirm the
   queued request is submitted once with its original request ID. Successful
   handoffs are not blindly resent. Actual radio/process-death recovery remains
   a device test; the durable no-peer behavior is also covered by synthetic tests.
6. With mobile data and Wi-Fi disabled, add `Synthetic bottled supplies`,
   category Drinking water, quantity 12. Confirm local/unverified/queued labels.
   Edit availability and quantity, restart, and confirm the edit remains. Do
   not infer cross-phone resource sharing: it needs the configured backend.
7. Open the safety guide offline. Search `earthquake`, then `first aid`. Confirm
   all six topics can open, with sources and review dates. No download is needed.
8. Choose Rescue Agent. Confirm assignments stay locked and the missing-backend
   explanation is visible. In the default build, the account screen must show
   "Registration and login unavailable", no credential form or inactive login
   button, and an enabled "Continue with offline features" button. That button
   must open the normal dashboard. Selecting the role or enabling the public listener
   must not produce approval or sample assignments. Normal offline features
   remain reachable through Continue with offline features.
9. Check screen reader announcements, keyboard navigation, portrait/landscape,
   narrow screens and increased font size. Confirm descriptions and buttons wrap.

The following require an explicitly configured, approved backend and synthetic
test accounts on that backend; they cannot pass against the default APK:

- Register a responder and observe Pending. The configured account form requires a nonblank account identifier
  and a password of 8–256 characters; its inline hint explains this requirement.
  While authentication runs, credentials cannot be edited. Verify assignment routes refuse
  access. Approve the account on the server, refresh approval, opt into sync and
  receive only assignments for that account.
- Queue a permitted assignment action offline. Its coordinator state must stay
  unchanged until sync succeeds. Change its version/reassign it on the server;
  reconnect and confirm a conflict instead of overwriting the server.
- Revoke approval or return 401/403. Confirm assignment access closes while
  offline SOS still works. Log out during a delayed response and confirm it
  cannot restore the prior account's state.
- Synchronize an incident twice with the same UUID. Confirm one server incident
  and stable evidence, then exercise actual acknowledgement/progress/resolution.
- Edit a resource on two clients. Confirm revision conflict, preserved local
  edit and explicit server-copy resolution. Verify stale/unverified labels.

Physical three-phone A → B → C forwarding with direct A/C communication excluded
is still required for a multi-hop claim. Re-run the repo's Mesh Lab procedure
locally on the changed payload; keep all raw device evidence local. Two-phone
tests cannot establish multi-hop delivery. No production/disaster readiness is
implied by JVM tests or a successful build.

Build and unit/lint commands:

```sh
./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :wear:assembleDebug :app:lintDebug --max-workers=2 --continue
```

Use `gradlew.bat` in PowerShell. See the packaged verification checkpoint for
the checks actually executed and their results.
