# Data-safety release checklist

This is an audit worksheet, not an assertion that Play data-safety forms are done.
No publication or remote sharing is authorized by a local build request.

- [ ] Confirm app name, publisher ownership and new application ID with the user.
- [ ] Audit the **entire shipped app**, including inherited Nostr, Tor, geohash,
  media, notifications, backups and dependencies; do not describe it only from
  the new BLE/SOS path.
- [x] Document public SOS visibility, ordinary peer identifiers/signatures and
  the difference between local storage, peer sharing and developer collection.
- [ ] Verify no location/movement data enters research features or fixtures.
- [ ] Review inherited location features and permission flows without reading any
  real-device location. Use only synthetic fixtures for that review.
- [x] Verify the release adapter cannot activate research recording or the model;
  diagnostics stay OFF. Two release tests and R8 removal evidence support this.
  Signed-release runtime validation is still required.
- [ ] Validate opt-in debug behavior, local retention/removal, export access and
  queue-loss caveats. No automatic telemetry/export is introduced.
- [x] Verify rescue capability remains an informational role, not authorization.
- [ ] Verify private-message encryption/recipient boundaries remain unchanged.
- [ ] Test SOS never follows a selected private/geohash/internet destination.
- [ ] Test offline startup, denied BLE/notification permissions and radio failures.
- [ ] Check backups, local history, deletion and panic behavior, including research
  files. Do not claim secure erasure of research CSVs without implementing/testing it.
- [x] Resolve full debug-suite failures and restore the three ignored command tests.
- [x] Translate Phase 4 labels in all 33 existing localized resource folders and
  check placeholder/completeness contracts.
- [ ] Resolve inherited app-wide lint errors; complete physical Mesh Lab tests.
- [ ] Review release signing, versioning, R8 output and license/dependency notices.
- [ ] Reconcile the listing, privacy policy and current store questions immediately
  before a separately authorized upload. Keep all keys and raw evidence local.

The checked items describe source-level or automated verification, not legal
certification or completed Play Console declarations. The synthetic-key signing
integration checks pass; an owned key and real installation remain unchecked.
