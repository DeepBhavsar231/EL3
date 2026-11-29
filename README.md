<img width="256" height="256" alt="icon_128x128@2x" src="https://github.com/user-attachments/assets/90133f83-b4f6-41c6-aab9-25d0859d2a47" />

## RelayAid for Android

An offline-first emergency communication prototype with local Bluetooth mesh,
SOS requests, resource listings and bundled safety guidance. Offline features
need no account. The coordinator portal and local emergency API implementation
are in `portal/`. The Android app API URL is empty by default and is set only
for an explicitly approved HTTPS deployment; the server has not been deployed.

See [emergency architecture](docs/EMERGENCY_APP_ARCHITECTURE.md),
[backend contract](docs/EMERGENCY_BACKEND_API.md) and
[step-by-step testing](docs/EMERGENCY_APP_TESTING.md). The existing internet-based
Nostr features remain available through the inherited chat interface.

This is the Android implementation of bitchat, fully protocol-compatible with the [iOS version](https://github.com/permissionlesstech/bitchat) for cross-platform mesh communication.

[bitchat.free](http://bitchat.free)

[GitHub Releases](https://github.com/permissionlesstech/bitchat-android/releases)

[<img alt="Get it on Google Play" height="60" src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png"/>](https://play.google.com/store/apps/details?id=com.bitchat.droid)

## See it in action

<table>
  <tr>
    <th>Offline mesh conversation</th>
    <th>Geohash globe picker</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/readme-mesh-chat.png" alt="Active four-peer Bitchat mesh conversation with an image, voice messages, and text messages" width="360"/></td>
    <td><img src="docs/screenshots/readme-geohash-globe.png" alt="Bitchat geohash location picker showing the whole Earth and geohash grid" width="360"/></td>
  </tr>
</table>

## License

This project is released into the public domain. See the [LICENSE](LICENSE.md) file for details.

## Features

### Research prototype: disaster mesh (Phases 1-4)

This local research extension builds on bitchat; the original public-domain
license and attribution are retained. The prototype is branded **RelayAid**, with an original shield-and-mesh launcher
icon. The application ID is retained so existing prototype installations can
update in place. Protocol identifiers and upstream attribution remain intact.

The main chat composer offers **Send SOS** and **Rescue and diagnostics**.
SOS submits a fixed public BLE message without location, ignoring any selected
private or internet channel. Existing clients display the same text. Updated
clients prioritize it within existing TTL/security/dedup rules. The rescue role
persists and exposes an incoming-SOS view of existing message history.

```mermaid
flowchart LR
    N[Permitted RSSI / battery / link metrics] --> M[Local synthetic model - debug opt-in]
    M --> R[Existing relay engine]
    S[Public SOS preset] --> P[Priority bypass]
    P --> R
    B[Existing power profiles] --> R
    R --> L[BLE / supported Wi-Fi transport]
    L --> D[Message delivery / rescue inbox]
```

No location, distance, movement or personal identifiers are model inputs or
research CSV fields. Research recording is visible, opt-in and OFF on startup
in debug builds; release excludes its implementation and keeps the control OFF.
The existing optional geohash/Nostr features are inherited and require a complete
product privacy audit before publication. The SOS path uses BLE only.

Build with JDK 21 and the configured SDK:

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug :app:assembleRelease
python -m pip install -r tools/mesh_analysis/requirements-training.txt
python -m pytest tools/mesh_analysis -q
```

Use gradlew.bat on Windows. See [Phase 4 implementation](docs/PHASE4_RELEASE_READINESS.md),
[device matrix](docs/DEVICE_TEST_MATRIX.md), [model details](docs/PHASE3_OPTIMIZATION.md)
and [test plan](docs/TEST_PLAN.md). [Windows prototype signing](docs/PHASE4_SIGNING_WINDOWS.md)
verifies an already built APK locally; official signing keeps the existing
maintainer workflow. No real signing key is supplied.

Limitations: synthetic ML metrics do not prove better delivery. SOS is public,
submission is not delivery confirmation, and no official emergency service is
contacted. Existing radio power schedules still apply. The full debug suite now
passes, including restored command tests. Inherited lint findings and untested
physical interoperability prevent a production-readiness claim. Future work
includes real-device evaluation, reviewed signing/branding,
complete inherited-feature privacy audit and calibrated models from appropriate
local evidence. No release or store upload is performed by this work.

- **Dual Transport Architecture**: Bluetooth LE mesh for offline messaging, Nostr relays for internet-based messaging
- **Location-Based Channels**: Geographic chat rooms using geohash coordinates over Nostr relays
- **Intelligent Message Routing**: Automatically chooses the best transport, with queuing and retry when a peer is unreachable
- **End-to-End Encryption**: [Noise Protocol](https://noiseprotocol.org) (XX pattern, X25519 + ChaCha20-Poly1305) for private messages over the mesh
- **Decentralized Mesh Network**: Automatic peer discovery and multi-hop relay over Bluetooth LE (max 7 hops)
- **Wi-Fi Aware Transport**: Higher-bandwidth local mesh on supported devices
- **Channel Chats**: Topic-based group messaging with optional password protection (Argon2id + AES-256-GCM)
- **IRC-Style Commands**: Familiar `/join`, `/msg`, `/who` style interface
- **Tor Support**: Built-in Tor (Arti) for private internet connectivity
- **Emergency Wipe**: Triple-tap to instantly clear all data
- **Cross-Platform**: Binary protocol compatible with bitchat on iOS and macOS

## Technical Architecture

### Bluetooth Mesh Network (Offline)

- Direct peer-to-peer within Bluetooth range, multi-hop relay through nearby devices
- Noise Protocol sessions with forward secrecy; peer identities derived from static keys
- Compact binary packet format with fragmentation, TTL routing, and deduplication
- Adaptive duty cycling and connection limits for battery efficiency
- Foreground service keeps the mesh alive within Android background execution limits

### Nostr Protocol (Internet)

- Global reach via public relays, geohash-based location channels
- Private messages fall back to Nostr for mutual favorites when the mesh is unavailable
- Ephemeral keys per geohash area

### Android Stack

- Kotlin, Jetpack Compose (Material 3), MVVM
- Coroutines and Flow for all networking and state
- Core components: `MeshForegroundService` (persistent connectivity), `BluetoothMeshService` / `WifiAwareMeshService` (transports), `UnifiedMeshService` (transport selection), `NoiseSessionManager` (encryption sessions), `MessageRouter` (mesh/Nostr routing with outbox retry)

## Building

Requires Android Studio and the Android SDK (API 26+).

```bash
git clone https://github.com/permissionlesstech/bitchat-android.git
cd bitchat-android
./gradlew assembleDebug
```

Install on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The app requests Bluetooth, location (required for BLE scanning), and notification permissions at runtime.

Release APKs and the Android App Bundle can be rebuilt byte-for-byte in the
pinned Linux container. Maintainers should follow the
[Android release guide](docs/maintainer-release-guide.md). See
[Reproducible builds](docs/reproducible-builds.md) for the build trust model
and public GitHub/Google Play verification procedures.

## Testing

```bash
# Unit tests
./gradlew test

# Lint
./gradlew lint

# Instrumented tests (requires a device or emulator)
./gradlew connectedAndroidTest
```

Note that BLE mesh behavior is difficult to emulate; protocol and session logic is covered by unit tests, while radio-level behavior needs real devices.
