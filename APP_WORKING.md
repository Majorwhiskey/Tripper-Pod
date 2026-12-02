# Hunter Tripper Android Companion App

## 1. Overview & Purpose

The Hunter Tripper Android app (`com.majorwhiskey.huntertripper`) is the phone-side bridge for a DIY turn-by-turn handlebar navigation pod built for a Royal Enfield Hunter 350. Because Google Maps provides no public live turn-by-turn SDK, the app mirrors navigation directly from Android's active Google Maps notification to an ESP32-S3 + round TFT display over Bluetooth Low Energy (BLE).

- **Stack:** 100% Kotlin, Jetpack Compose Material 3, native `android.bluetooth.*` APIs, `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`.
- **Dependencies:** Standard AndroidX, Jetpack Compose Material 3, and JUnit 4 only (no third-party BLE or parsing libraries).
- **Design goals:** Zero crashes on Google Maps notification changes, low-latency turn updates, automatic reconnection on motorcycle ignition cycles, and a high-contrast dark-mode bench/rider interface.

---

## 2. End-to-End Architecture & Data Pipeline

```text
Google Maps (com.google.android.apps.maps)
  |  posts ongoing navigation notification (title, text, subText, bigText, largeIcon)
  v
MapsNotificationListener (NotificationListenerService)
  |  filters FLAG_ONGOING_EVENT, ignores FLAG_GROUP_SUMMARY, wraps in try/catch
  +---> MapsNotificationParser (pure Kotlin)
  |       extracts dist_m, eta_min, remaining_m, instr, NavMode
  +---> IconBitmapEncoder
  |       scales largeIcon -> 64x64 ARGB_8888 -> 512 B 1-bpp MSB-first bitmap
  v
TripperRepository (singleton StateFlow hub + 400-line log ring buffer)
  |  updates liveNavState (Compose Live Pod Preview) and logs events
  v
TripperBleManager + NavSyncTracker (hosted by TripperForegroundService)
  |  deduplicates NAV_TEXT, SHA-256 checks bitmap, increments icon_seq (0..255)
  v
TripperProtocol (pure Kotlin v1 little-endian codec)
  |  encodes [ver=0x01][type][len LE][payload] packets (<= 244 B)
  v
BlePacketWriter (Channel<ByteArray>, 20 ms pacing, WRITE_TYPE_NO_RESPONSE)
  |  writes 1 packet per GATT write to Nav characteristic 993d9a6c-...
  v
ESP32-S3 Handlebar Pod ("HunterTripper" GATT Server)
```

---

## 3. Codebase & Module Breakdown

| Package / Layer | File | Responsibility |
|---|---|---|
| App Entry | `MainActivity.kt` | Runtime permission launcher (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `POST_NOTIFICATIONS`, or `ACCESS_FINE_LOCATION` on API 26-30), refreshes listener status in `onResume()`, wires UI callbacks to `TripperForegroundService` and `TripperBleManager`. |
| `protocol/` | `protocol/TripperProtocol.kt` | Pure Kotlin (zero Android imports) v1 little-endian packet encoder for `NAV_TEXT`, `NAV_ICON`, `NAV_END`, `CALL`, and `STATUS`; UTF-8 code-point-safe string truncation; hex and SHA-256 helpers. |
| `protocol/` | `protocol/IconBitmapEncoder.kt` | Scales `Icon`, `Drawable`, or `Bitmap` (including `HARDWARE` bitmaps) to `64x64`, handles transparent and opaque backgrounds, packs row-major MSB-first 1-bpp (`512` B), and decodes back to `Bitmap` for UI preview. |
| `parser/` | `parser/MapsNotificationParser.kt` | Pure Kotlin (zero Android imports) parser extracting `dist_m`, `eta_min`, `remaining_m`, `instr`, and `NavMode` from separated or combined Google Maps notification strings. |
| `service/` | `service/MapsNotificationListener.kt` | `NotificationListenerService` filtering `com.google.android.apps.maps` ongoing notifications inside defensive `try/catch` blocks; forwards updates to `TripperRepository` and emits `NAV_END` on notification removal. |
| `service/` | `service/TripperForegroundService.kt` | Persistent `connectedDevice` foreground service (`IMPORTANCE_LOW` notification channel) keeping the BLE GATT link alive and exposing `Scan`, `Disconnect`, and `Stop` notification actions. |
| `ble/` | `ble/TripperGattSpec.kt` | GATT UUIDs, `BleConnectionState`, `ActiveNavSnapshot`, `NavSyncTracker` (field deduplication and SHA-256 `icon_seq` tracking), `StatusPacketFactory`, and `BlePermissions`. |
| `ble/` | `ble/BlePacketWriter.kt` | Serialized coroutine `Channel<ByteArray>` write worker sending one packet per GATT write with `onCharacteristicWrite` wait (250 ms fallback) and 20 ms pacing, plus CCCD notification setup. |
| `ble/` | `ble/TripperGattCallback.kt` | `BluetoothGattCallback` adapter requesting `MTU = 247` on connect, discovering services after `onMtuChanged`, locating Nav/Ack characteristics, and forwarding incoming Ack bytes and disconnects. |
| `ble/` | `ble/TripperBleManager.kt` | Native `android.bluetooth.*` client scanning by Service UUID or name, connecting with `autoConnect = true` (`TRANSPORT_LE`), executing mandatory initial sync, and running the 10-minute `STATUS` heartbeat. |
| `data/` | `data/TripperRepository.kt` | Process-wide `StateFlow` store for `bleState`, `negotiatedMtu`, `listenerEnabled`, `liveNavState`, and a timestamped (`HH:mm:ss.SSS`) 400-line log ring buffer. |
| `ui/` | `ui/TripperTheme.kt` | Forced high-contrast dark theme palette (`#000000` background, `#121417` cards, `#FF6B00` amber, `#00E676` green, `#FF5252` error red). |
| `ui/` | `ui/MainScreen.kt` | Connection and listener status pills, service/scan/disconnect/`Send STATUS` controls, permission prompt, and Notification Listener warning card. |
| `ui/` | `ui/PodPreviewCard.kt` | Circular pod preview frame rendering the crisp `64x64` 1-bpp monochrome bitmap (`FilterQuality.None`), mode badge, instruction, and decoded metric values. |
| `ui/` | `ui/TestVectorPanel.kt` | One-tap buttons transmitting exact v1 test vectors from `docs/test-vectors.json` over BLE and updating the Live Pod Preview for `Right-Turn Arrow`. |
| `ui/` | `ui/DebugConsoleCard.kt` | Scrollable monospace BLE/Maps hex log console (`220-360 dp`) with **Copy Logs** (clipboard + Toast) and **Clear**. |
| `test/` | `protocol/TripperProtocolTest.kt` | JUnit 4 tests asserting exact uppercase hex equality against all 17 `encode` vectors in `docs/test-vectors.json` plus SHA-256/chunk split checks. |
| `test/` | `parser/MapsNotificationParserTest.kt` | JUnit 4 tests covering separated layouts, combined titles, metric/imperial units, ETA disambiguation, `TEXT_ONLY`, and `NO_DATA` fallback. |

---

## 4. BLE GATT Specification & Connection Lifecycle

### GATT Table

| Item | UUID | Properties | Direction |
|---|---|---|---|
| Service | `5211c17e-1a40-45ab-9bb1-023f349e963f` | -- | Advertised under name `HunterTripper` |
| Nav characteristic | `993d9a6c-8219-4ced-a1f0-3c0984fd6723` | Write without response | Phone -> Pod |
| Ack characteristic | `15f299a0-a841-4116-9dbb-30b57dafe4ef` | Notify (CCCD `00002902-...`) | Pod -> Phone (logged as `ACK RX`) |

### Connection & Synchronization Lifecycle

1. **Initial Scan (`startScan`):** Uses `BluetoothLeScanner` (`SCAN_MODE_LOW_LATENCY`) with two `ScanFilter` entries (Service UUID `5211c17e-...` or device name `HunterTripper`).
2. **Ignition-Resilient Connect:** On first match, stops scanning and calls `device.connectGatt(context, true, gattCallback, BluetoothDevice.TRANSPORT_LE)`. Because `autoConnect = true`, an unexpected `STATE_DISCONNECTED` (ignition turned off) leaves the `BluetoothGatt` handle open in `CONNECTING` state so Android reconnects automatically when the ESP32-S3 powers back on. Only an explicit `disconnect()` closes the `BluetoothGatt` handle and enters `DISCONNECTED`.
3. **MTU & Service Discovery:** On `STATE_CONNECTED`, requests `MTU = 247` (`ATT payload <= 244 B`). In `onMtuChanged`, invokes `discoverServices()`. In `onServicesDiscovered`, enables CCCD notifications on the Ack characteristic if present (waiting up to `500 ms` for `onDescriptorWrite` so Android's single-op GATT queue does not collide) and transitions to `CONNECTED`.
4. **Serialized Write Queue (`BlePacketWriter`):** All packets pass through a `Channel<ByteArray>` consumed sequentially by one coroutine. Each `WRITE_TYPE_NO_RESPONSE` write waits for `onCharacteristicWrite` (with a `250 ms` fallback timeout) followed by a `20 ms` pacing delay so 4-chunk `NAV_ICON` bursts do not drop packets.
5. **Mandatory Initial Sync:** Because the ESP32-S3 loses RAM state when ignition turns off, every transition to `CONNECTED` immediately enqueues a fresh `STATUS` (`0x20`) packet, followed by the current active `NAV_TEXT` (`0x01`) and all 4 `NAV_ICON` (`0x02`) packets if navigation is currently active.
6. **Deduplication & Sequence Tracking (`NavSyncTracker`):**
   - `NAV_TEXT` is transmitted only when `(iconSeq, distM, etaMin, remainingM, instr)` changes.
   - `icon_seq` (`0..255` wrapping via `(iconSeq + 1) and 0xFF`) increments and triggers 4 `NAV_ICON` packets only when the SHA-256 digest of the 512-byte bitmap changes.
7. **Periodic `STATUS` Heartbeat:** While `CONNECTED`, a coroutine ticker sends `STATUS` every 10 minutes (`600,000 ms`) to correct clock drift and refresh phone battery percentage.

---

## 5. v1 Binary Protocol Reference

All packets use little-endian multi-byte integers and the 4-byte framing header:

```text
[ver: u8 = 0x01][type: u8][len: u16 LE][payload: len bytes]
```

- `len` counts **payload bytes only** (excluding the 4-byte header).
- Strings are raw UTF-8 without a NUL terminator.
- `TripperProtocol.truncateUtf8` slices overlong strings to their byte limit and walks backward over any `10xxxxxx` UTF-8 continuation bytes so multi-byte characters (such as Kannada script) are never split mid-code-point.

### Packet Types

| Type | Name | Payload Layout (Little-Endian) | Notes & Unknown Sentinels |
|---|---|---|---|
| `0x01` | `NAV_TEXT` | `icon_seq:u8` (1 B), `dist_m:u32` (4 B), `eta_min:u16` (2 B), `remaining_m:u32` (4 B), `instr:UTF-8` (`<= 96 B`) | `dist_m` / `remaining_m` unknown: `0xFFFFFFFF`; `eta_min` unknown: `0xFFFF`. `NO_DATA` packet: `01010B0000FFFFFFFFFFFFFFFFFFFF`. |
| `0x02` | `NAV_ICON` | `icon_seq:u8` (1 B), `chunk_idx:u8` (1 B, `0..3`), `chunk_cnt:u8` (1 B, `4`), `data` (`128 B`) | Always 4 packets of 135 B total = 512 B (`64x64`, 1-bpp, row-major, top-left first, MSB = leftmost pixel, `1` = foreground). |
| `0x03` | `NAV_END` | None (`0 B`) | Always `01030000`. Sent when ongoing Maps navigation notification is removed. |
| `0x10` | `CALL` | `caller:UTF-8` (`<= 48 B`) | UTF-8 code-point-safe truncation at 48 B. |
| `0x20` | `STATUS` | `phone_batt_pct:u8` (1 B), `unix_time:u32` (4 B), `utc_offset_min:i16` (2 B) | `phone_batt_pct` unknown: `0xFF`; `unix_time` unknown: `0`; `utc_offset_min` is signed two's complement (IST = `+330`). |

---

## 6. Graceful Degradation Modes

Google Maps notification internals are not a public API and can change across app updates. `MapsNotificationListener` and `MapsNotificationParser` isolate every extraction step so failures degrade cleanly instead of crashing:

| `NavMode` | Condition | BLE Output | Pod / UI Behavior |
|---|---|---|---|
| `FULL_NAV` | Instruction or distance parsed AND `largeIcon` encoded to 512 B 1-bpp | `NAV_TEXT` (`0x01`) + 4x `NAV_ICON` (`0x02`) on icon hash change | Full maneuver arrow + distance, ETA, remaining distance, and street text. |
| `TEXT_ONLY` | Instruction or distance parsed, but `largeIcon` missing/failed OR numeric fields missing | `NAV_TEXT` (`0x01`) with `0xFFFFFFFFu` / `0xFFFFu` for any unparsed numbers | Pod renders text-only layout and blanks unknown numeric fields. |
| `NO_DATA` | Active Maps ongoing notification yields neither `instr` nor `dist_m` | `NAV_TEXT` with `icon_seq = 0`, all sentinels, empty `instr` (`01010B0000FFFFFFFFFFFFFFFFFFFF`) | Pod shows its fallback "no data" screen while keeping BLE connected. |
| `IDLE` | Ongoing Maps notification removed (`onNotificationRemoved`) | `NAV_END` (`01030000`) | Pod exits navigation view and returns to its idle/clock screen. |

---

## 7. Rider UI, Sideloading & Bench Testing Guide

### Local Build & Unit Tests (Windows CLI)

Run from `Tripper-Pod/android/`:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

- **Unit tests:** `MapsNotificationParserTest` (8 tests) and `TripperProtocolTest` (18 tests covering all 17 `encode` vectors in `docs/test-vectors.json` + SHA-256/chunking).
- **Debug APK output:** `android/app/build/outputs/apk/debug/app-debug.apk`.
- **Install via ADB:**

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### Phone Setup (Android 13+ Sideloaded APK)

1. Launch **Hunter Tripper** and accept the runtime permissions prompt (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `POST_NOTIFICATIONS`; or `ACCESS_FINE_LOCATION` on Android 8-11).
2. Tap **Grant Notification Access** on the red warning banner (`Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`).
3. If the **Hunter Tripper** toggle is grayed out ("Restricted setting" on sideloaded APKs in Android 13+):
   - Open Android **Settings -> Apps -> Hunter Tripper** (App Info).
   - Tap the **3-dot menu** in the top-right corner and choose **Allow restricted settings**.
   - Return to **Notification Access** and enable **Hunter Tripper**. Returning to the app refreshes the status pill to `LISTENER ACTIVE` on `ON_RESUME`.

### Bench Testing Without Riding

1. Power on the ESP32-S3 pod advertising `HunterTripper`, then tap **Start Service / Scan** in the app.
2. Confirm the status pill transitions `SCANNING` -> `CONNECTING` -> `CONNECTED (MTU 247)` and the **BLE & MAPS LOGS** console records initial `STATUS` transmission.
3. Use the **PROTOCOL TEST VECTORS (v1)** buttons to push exact packets directly to the pod:
   - `Basic Nav`, `Text-Only`, `No-Data`, `Kannada UTF-8`, `NAV_END`, `STATUS (IST 80%)`.
   - `Right-Turn Arrow (Text + 4x Icon)` transmits `Basic Nav` (`icon_seq = 1`) plus all 4 `NAV_ICON` chunks and updates the **Live Pod Preview** circle with the exact `64x64` 1-bpp arrow bitmap for side-by-side comparison with the TFT display.
4. For live Google Maps testing, start a route in Google Maps and compare the **Live Pod Preview** against the TFT pod; use **Copy Logs** to copy the timestamped hex/parser trace to the clipboard for debugging.
