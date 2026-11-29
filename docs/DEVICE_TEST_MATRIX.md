# Phase 4 device test matrix

Status: NOT RUN on physical devices. Use neutral aliases only in shareable
summaries. Do not record model names, serials, accounts, identifiers, location,
distance or movement. Keep any necessary local device inventory private.

| Device category | Platform band | Required cases | Status |
| --- | --- | --- | --- |
| Phone A, BLE baseline | Android 8-11 | Legacy BLE permission; nearby discovery; public SOS | Not run |
| Phone B, modern permissions | Android 12-13 | Nearby-device permission denied/allowed; notification flow | Not run |
| Phone C, current platform | Android 14+ | Foreground/background service limits; rescue persistence | Not run |
| Phone D, vendor power restrictions | Supported Android | Low/critical/charging profiles; screen-off mesh | Not run |
| Phone E, Wi-Fi Aware capable | Supported Android | Recording disables Aware; SOS BLE ingress/relay | Not run |
| Legacy compatible client | Existing packet implementation | SOS shows as plain text; unknown role bit tolerated | Not run |
| Wear client | Supported Wear OS | Decode/relay SOS; peer capability compatibility | Not run |

Use at least two different phone implementations for each applicable platform
band; actual identifiers stay local and are not dataset features. Use fixed
logical connection layouts from TEST_PLAN.md, not measured physical placement.

Required scenarios:

1. Fresh install and upgrade using locally owned signing identities; no account
   or live-location fixture. Confirm rescue/diagnostics defaults OFF.
2. One-tap SOS from mesh/private screens and synthetic channel UI state: packet
   remains a signed public BLE MESSAGE containing the fixed preset. Do not open
   live geohash/location views on physical devices; test destination independence
   for those views only with synthetic UI fixtures and no location provider.
3. Three-node chain and negative relay control; verify incoming SOS in rescue
   inbox, ordinary timeline emphasis, and no promise of confirmed delivery.
4. Rescue toggle, app restart, Activity recreation and panic clear. Confirm role
   capability follows the setting and inbox derives from existing history.
5. RANDOM and OPTIMIZED with a seed/known scorer: SOS bypasses suppression; TTL
   zero, duplicate and invalid signatures never bypass normal validation.
6. Fake battery profiles for deterministic tests, then local radio observations:
   normal public forwarding budgets, charging exemption, SOS/control protection.
   No physical battery/power result is claimed from a unit test.
7. TalkBack labels, large fonts, small display, dark/light themes, keyboard and
   rotation; SOS remains reachable and inbox dialog scrolls without clipping.
8. Release build: recording cannot be enabled; local SOS/rescue still available.
   Validate release installation/R8 behavior after separately configured signing.

Use synthetic text only. Preserve local raw evidence; derived summaries contain
only pass/fail, neutral aliases and relevant platform category. Never use public
relays or actual emergency-service destinations for testing.
