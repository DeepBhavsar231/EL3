# bitchat Privacy Policy

*Last updated: January 2025*

## Research prototype addendum (27 October 2026)

This addendum describes the Phase 1-4 research changes, not a new claim about
every inherited feature of the base application. The app's existing optional
Nostr/geohash features need a separate full-product privacy review before release.

The SOS button sends the fixed text "SOS: Assistance requested. No location
attached." as a **public BLE mesh message**, even when another conversation is
selected. It attaches no location, movement, phone number or account information.
Existing mesh nickname/key/signature mechanisms still apply; nearby participants
can read public SOS text. Submission does not prove delivery or notify official
emergency services. Received messages use the existing local message history;
the rescue inbox is a filtered view, not a separate analytics database.

The rescue role is an off-by-default local preference. Enabling it advertises
the existing optional role capability to peers. The role grants no trust,
authorization or access to encrypted messages addressed to someone else.

Research recording is opt-in through **Rescue and diagnostics** in debug builds.
It starts OFF on every process launch and disables Wi-Fi Aware during recording.
The three local files are relay_events_v3.csv, relay_candidates_v3.csv and
relay_decisions_v3.csv in private app storage. They contain timestamps, packet
correlation hashes, permitted RSSI/battery/link-count/network-size/TTL/hop metrics,
transport, priority, policy outcomes, optional scores and a model version. Candidate
indices and random decision tokens refer only to individual observations; no
persistent neighbour identifier is written. Unknown features stay blank.

The research logger does not serialize message text, peer IDs, nicknames, device
names, radio addresses, file paths, GPS/geohash/location, distance or movement.
It does not upload or automatically export data. Correlation hashes/timing and
radio metrics may still be sensitive; keep exports local. Logs append across
launches until the operator removes only those files or app data is erased.
Existing panic wipe is not represented as a guaranteed secure erasure of these
research CSV files; remove them explicitly when no longer needed.

Release builds exclude the recording implementation; its visible control remains
disabled and OFF. No research CSV can be enabled in release. The local model is
currently trained only on synthetic fixtures, and optimized selection is a debug
experiment. Ordinary release routing retains flooding, SOS priority and the
documented public-traffic battery budget. No Android ML library is added.

This prototype has not been validated for life-critical or disaster use. Full
lint findings, physical interoperability, permission flows, retention, inherited
network features and store declarations must be reviewed before publication.

## Our Commitment

bitchat is designed with privacy as its foundation. We believe private communication is a fundamental human right. This policy explains how bitchat protects your privacy.

## Summary

**WE DO NOT COLLECT ANY INFORMATION.**

- **No personal data collection** - We don't collect names, emails, or phone numbers
- **No location data collection** - Location is accessed only for local processing (BLE/Geohash) and is never collected or sent to us
- **Hybrid Functionality** - bitchat offers two modes of communication:
  - **Bluetooth Mesh Chat**: This mode is completely offline, using peer-to-peer Bluetooth connections. It does not use any servers or internet connection.
  - **Geohash Chat**: This mode uses an internet connection to communicate with others in a specific geographic area. It relies on Nostr relays for message transport.
- **No tracking** - We have no analytics, telemetry, or user tracking
- **Open source** - You can verify these claims by reading our code

## What Information bitchat Stores

### On Your Device Only

1. **Identity Key** 
   - A cryptographic key generated on first launch
   - Stored locally in your device's secure storage
   - Allows you to maintain "favorite" relationships across app restarts
   - Never leaves your device

2. **Nickname**
   - The display name you choose (or auto-generated)
   - Stored only on your device
   - Shared with peers you communicate with

3. **Message History** (if enabled)
   - When room owners enable retention, messages are saved locally
   - Stored encrypted on your device
   - You can delete this at any time

4. **Favorite Peers**
   - Public keys of peers you mark as favorites
   - Stored only on your device
   - Allows you to recognize these peers in future sessions

### Temporary Session Data

During each session, bitchat temporarily maintains:
- Active peer connections (forgotten when app closes)
- Routing information for message delivery
- Cached messages for offline peers (12 hours max)

## What Information is Shared

### With Other bitchat Users

When you use bitchat, nearby peers can see:
- Your chosen nickname
- Your ephemeral public key (changes each session)
- Messages you send to public rooms or directly to them
- Your approximate Bluetooth signal strength (for connection quality)

### With Room Members

When you join a password-protected room:
- Your messages are visible to others with the password
- Your nickname appears in the member list
- Room owners can see you've joined

## What We DON'T Do

bitchat **never**:
- Collects personal information
- Collects location history
- Transmits any data to us (the developers)
- Stores data on servers
- Shares data with third parties
- Uses analytics or telemetry
- Creates user profiles
- Requires registration

## Encryption

Private mesh messages use the existing Noise protocol encryption:
- **X25519** for key exchange
- **ChaCha20-Poly1305** for private Noise message encryption
- **Ed25519** for digital signatures
- **Argon2id** for password-protected rooms

Password-protected channel encryption uses its separate AES-GCM path. Public SOS
messages are not encrypted. Signatures do not make public message content private.

## Your Rights

You have complete control:
- **Delete Everything**: Triple-tap the logo to instantly wipe all data
- **Leave Anytime**: Close the app and your presence disappears
- **No Account**: Nothing to delete from servers because there are none
- **Portability**: Your data never leaves your device unless you export it

## Location Data & Permissions

To provide the core functionality of bitchat, we access your device's location data. This access is necessary for the following specific purposes:

### 1. Bluetooth Low Energy (BLE) Scanning
- **Why we need it:** The Android operating system requires Location permission to scan for nearby Bluetooth LE devices (especially on Android 11 and lower). This is a system-level requirement because Bluetooth scans can theoretically be used to derive location.
- **How we use it:** We use this permission strictly to discover other bitchat peers nearby for the "Bluetooth Mesh Chat" mode.
- **Privacy protection:** We do not record or store your location during this process. The data is processed instantaneously by the Android system to facilitate the connection.

### 2. Geohash Chat Functionality
- **Why we need it:** The "Geohash Chat" mode allows you to communicate with others in your approximate geographic area.
- **How we use it:** If you enable this mode, we access your location to calculate a "geohash" (a short alphanumeric string representing a geographic region). This geohash is used to find and subscribe to relevant channels on decentralized Nostr relays.
- **Privacy protection:** 
  - Your precise GPS coordinates are **never** sent to any server or peer.
  - Only the coarse geohash (representing an area, not a pinpoint) is shared with the Nostr network.
  - You can use the "Bluetooth Mesh Chat" mode without this feature if you prefer.

**We do not collect, store, or share your location history.** Location data is processed locally on your device to enable these specific features.

## Children's Privacy

bitchat does not knowingly collect information from children. The app has no age verification because it collects no personal information from anyone.

## Data Retention

- **Messages**: Deleted from memory when app closes (unless room retention is enabled)
- **Identity Key**: Persists until you delete the app
- **Favorites**: Persist until you remove them or delete the app
- **Everything Else**: Exists only during active sessions

## Security Measures

- All communication is encrypted
- No data transmitted to servers (there are none)
- Open source code for public audit
- Regular security updates
- Cryptographic signatures prevent tampering

## Changes to This Policy

If we update this policy:
- The "Last updated" date will change
- The updated policy will be included in the app
- No retroactive changes can affect data (since we don't collect any)

## Contact

bitchat is an open source project. For privacy questions:
- Review our code: https://github.com/yourusername/bitchat
- Open an issue on GitHub
- Join the discussion in public rooms

## Philosophy

Privacy isn't just a feature—it's the entire point. bitchat proves that modern communication doesn't require surrendering your privacy. No accounts, no servers, no surveillance. Just people talking freely.

---

*This policy is released into the public domain under The Unlicense, just like bitchat itself.*
