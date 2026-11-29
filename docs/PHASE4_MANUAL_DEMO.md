# Phase 4 short manual demo

Use only synthetic traffic. No physical devices were tested during implementation.
Keep device identifiers, raw logs and captures local. Record logical connections
only; do not collect location, distance or movement.

1. Install the same Phase 4 debug APK on three participating phones, labeled A,
   B and C locally. Grant the app's necessary BLE permissions. Keep the phones
   awake for this first functional run.
2. Enable BLE and packet relay. For a controlled recording, enable **Record local
   diagnostics**, synchronize clocks manually before the run and keep Wi-Fi Aware
   disabled. Recording is off by default. Use FLOODING for the first run.
3. On C, open **Rescue and diagnostics** and enable **Receive as rescue node**.
   Confirm A/B do not advertise the rescue role. Restart C and verify the role
   remains enabled. The role is informational, not proof of official status.
4. Establish logical A-B-C connections with no direct A-C path. Confirm the negative
   control by disabling B's relay and verifying a fresh test message cannot reach C.
   Re-enable relay before the measured SOS. Avoid recording any identifying UI.
5. Tap **Send SOS** on A. It submits the fixed public BLE preset without coordinates.
   The UI reports submission requested, never delivery confirmation. Verify one
   highlighted SOS in B/C's public mesh history and one entry in C's rescue inbox.
6. Tap again within 10 seconds: expect a cooldown notice and no second request.
   After the cooldown, a new deliberate tap creates a new request.
7. Select a private or geohash conversation and tap the main SOS control where
   available. Verify the SOS remains public BLE traffic, not a private/Nostr send.
   Do not activate or read real location to perform this test; use synthetic state
   tests or skip the inherited location screen until it can be tested safely.
8. Repeat with RANDOM and OPTIMIZED. The exact public SOS preset must bypass their
   suppression/ranking. Ordinary messages keep their configured policy. Physical
   loss can still occur; this does not override radio sleep or disabled relays.
9. Pull only the experiment CSVs using the helper in TEST_PLAN.md. Expected A-B-C
   evidence for one short SOS: A SENT/TX, B RX/RELAY/TX (PRIORITY_FLOOD), C
   RX/DELIVERED (RESCUE_DELIVERED). message_priority should be emergency. Correlate
   by packet hash, not user/peer identifiers. At C, intermediate-hop estimate is 1.
10. Disable the rescue role: the inbox view becomes empty/disabled, with ordinary
    history governed by existing retention. Test panic clear only on synthetic
    test state; it must reset the role and send-controller state.

Battery behavior is proven first using injected bands/randomness in
EmergencyPolicyTest. Real battery savings, foreground/background radios, accessibility,
legacy clients, release installation and Wear require the separate device matrix.
An unsigned release APK is a review artifact, not an installable signed release.
Use PHASE4_SIGNING_WINDOWS.md to sign it locally with an owned key before the
release-installation checks. The helper is tested with synthetic keys; no
production key is included. Controls now include translated labels and an
announced status for accessibility services, which still need device validation.
