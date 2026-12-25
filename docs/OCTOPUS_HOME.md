# Octopus Home, Phase 1: reliable cameras (2.48.0)

Turn spare phones into home cameras and watch them from your other Ultimate+ phones. This is **step 1 of 3**: make one camera reliable,
explicitly armed, private to your own network, and revocable per viewer. Step 2 adds remote viewing over Tailscale/WireGuard; step 3 adds a
multi-camera grid and a registry. Neither is built here; the seams are listed at the end.

> **Nothing in this document has been verified on a physical phone.** The build host has no device and no emulator. What was run: JVM unit
> tests, Robolectric/Compose tests, real loopback sockets, and the Gradle builds listed in `CHANGELOG.md`/`PROJECT_STATUS.md`. The hardware
> checklist below is for the owner to run.

## 2.69.0: connect by scanning, manage from the watch

- **Mesh screen, not running:** "Connect your other phone" puts **Show my code** and **Scan a code** first. Showing starts the mesh
  with this phone's code (remembered, or a new one) and shows a QR that also carries this phone's viewer key. Scanning joins that
  mesh and pre-approves the other phone, so neither side types anything. Typing the code is still there underneath.
- **Mesh screen, running:** with no devices yet the same two buttons show; with devices, **Add another device** shows the code.
  Scanning from here only joins (it does not ask the other phone's camera to start, unlike scanning from My cameras).
- **Watch → My devices** (wear 1.11.0): the watch asks the phone (`devices?`) every 3 s while open; the phone answers with up to 8
  devices (`devices:` tab-separated: id, name, online, camera on, torch on, ringing, lends, line) or `devices:meshoff`. Tapping a
  device sends `device:camera:<id>` (start its camera, or open the watch camera view if it is already on); Ring and Light send
  `device:ring|ringstop|torchon|torchoff:<id>`. These go through the same MeshDevices actions as the phone's buttons, so the same
  grants apply. **Start Octopus Mesh** (`devices:start`) starts it with the saved code only; without one the watch says to set it up
  on the phone. Ultimate+ only; plain Ultimate has no network.
- Not yet tried on a real watch and phones.

## 2.56.0: device hub, sharp video, working flashlight

- **Overview → hub:** a compact `DeviceRow` per device under the octopus. Tapping a row, an octopus arm, or Controls on a My cameras card opens
  `DeviceHub`, with Camera, Controls, Talk and Sensors sections. Remote-recording and distance results show in that device's hub.
- **Sharp video:** `LiveViewer` publishes its received tracks to `LiveTracks`. `LiveVideo` draws them with WebRTC's `EglRenderer` on a
  `TextureView`, so it can crop to fill or fit, and supports pinch-zoom and pan (TextureView can be scaled; SurfaceView cannot). Renderers
  are detached before a call's tracks are disposed. JPEG pictures, now 640 px at quality 70, remain for the watch, the Cameras page,
  snapshots and the dimmed last frame.
- **Camera commands through the gate:** `cam.quality` (Low/Standard/High while running, via `CameraController.setQuality`; sound and name
  still need the camera stopped) and `cam.stop`.
- **Starting from the owner's own phones (2.68):** `cam.start` goes through `ViewerGate.checkStart`. It needs a signed, fresh request
  from an approved viewer on an allowed network, AND the owner's "Can start this camera" switch for that viewer on the camera phone.
  That switch is stored in `octopus_home/starters` and cleared when the viewer is removed. With Ultimate+ in front, `MeshHost` arms
  directly. Otherwise it opens the non-exported `CameraArmActivity`, which checks `mayStart` again and arms; Android allows this
  only with "Display over other apps". Without that, the camera phone gets the ask notification instead. The camera notification
  is always posted before capture, as with a local Arm.
- **Car network (2.68):** with no shared Wi-Fi, one phone makes a local-only hotspot (`CarNetwork.host`) and shows the standard
  Wi-Fi QR (`CarNet.qr`). Another phone joins it with `WifiNetworkSpecifier`, so only Ultimate+ uses it. The mesh binds sockets for
  addresses on that subnet to the joined `Network` (`MeshNode.bindFor`) and seeds the gateway, which is the phone making it.
  Mobile data keeps carrying everything else.
- **Flashlight while streaming:** Android refuses `setTorchMode` while our camera is open (CAMERA_IN_USE). `SessionTorch` instead
  re-issues WebRTC's repeating request on its own `Camera2Session`, with `FLASH_MODE_TORCH` added. Those fields are reached by reflection,
  which works because `org.webrtc.**` is kept by keep rules. The torch state is reported in the device profile.
- **Errors:** `MeshWords.error` turns raw failures into one short line. Messages are a single `toast` shown for 4 s, not a list of banners.
  Record motion follows a recording that is already running.
- **Octopus:** `OctopusMath.arms` takes direction from the device map only, and reach from a measured distance, else the Bluetooth band.
  The tip pulse follows the link's round-trip time. Arms are labelled and tappable.

## 2.55.0: My cameras as device cards

- **One card per connected phone** with a camera, whether its camera is on or not. A card has exactly one state (`EasyCameras.card`):
  Live, Connecting…, Camera off, or Not watching (you closed it here). A camera that turns off keeps its last picture, dimmed.
  A phone with its camera off shows "1. Connected / 2. Waiting for camera" and **Ask to start camera** (`cam.ask`).
- **Problems go on the card** (`MeshManager.State.camNotes`, `camOff`), not as stacked banners. The camera-off refusal is now
  `ViewerGate.OFF_REASON` ("Camera is off on that phone. Tap Start camera there to resume."). `ViewerGate.isOff` still recognises
  the older "this camera is not on" from phones on earlier versions. The "showing still pictures" notices are gone; the card shows what arrives.
- **Feed toolbar:** Full screen, Flip camera, Snapshot, Stop watching. Flip is a new camera command, `cam.flip`, that goes through the same
  `ViewerGate` as watching: the camera must be on and the viewer approved and signed. It calls `switchCamera` on the running capturer and
  notifies the camera phone. Snapshot saves the JPEG on screen to Pictures/Ultimate (MediaStore) only when you tap it.
- **Pairing tucks away:** once a phone is connected, Show my code / Scan a code sit under **+ Add device**.
- **Auto-ask after scanning:** scanning a camera phone's code from My cameras sends `cam.ask` to it as soon as it connects. On that phone,
  if the Octopus Mesh screen is open, a dialog asks "Use this phone as a camera? Start camera / Not now" (`CamAsks`); otherwise the
  notification does. Either way, the camera starts only from a tap on that phone.
- **Names:** `DeviceNames` turns Samsung model numbers into names people say (SM-F741U → Galaxy Z Flip6) and never guesses unknown
  models. Your own names (⋮ → Rename) are kept on this phone (`MeshStore.nicknames`) and win everywhere: cards, remotes and the Cameras page.

## 2.53.0: the easy way (one scan, live preview, a grid)

The Mesh screen opens on two big buttons; everything from Phase 1 is still there under **More**.

* **Use this phone as a camera** opens a full-screen camera page. Not paired yet: it says what to do and offers **Scan its code and
  start**. Paired: one **Start camera** button. On: the live picture (drawn from the same WebRTC track viewers get, through a
  `SurfaceViewRenderer`, so no second camera is opened), LIVE, who is watching, any pending viewer with **Allow / No**, **Dim screen**
  (brightness to the minimum and a black cover, tap to wake; the screen stays on while this page is up), and **Stop**. Leaving the page
  does not stop the camera.
* **Watch my cameras** opens a grid of every camera shared to this phone (adaptive, 300 dp per tile), and starts watching every mesh
  camera that is on while the page is up (and stops only the ones it started when you leave). Tap a tile for full screen.
* **Add a camera** shows a QR: `ultimate-cam:1;c=<pairing code>;k=<this phone's full viewer public key>;n=<its name>` (base64url
  fields; `CameraPairing`). If this phone has no code yet it makes one (`abcd-efgh-jkmn-pqrs`, about 80 bits) and starts the mesh.
* **Scanning it** on the camera phone joins the mesh with that code (restarting the mesh if it was on with another code), approves
  exactly that key (`ViewerGrants.preApprove`, the full key, not the short code, so nothing else with the same code is let in), and arms
  once the mesh is up. The scan is a tap on the camera phone, so arming still only ever starts locally. Anyone else still asks and waits
  for Allow on the camera phone.
* The QR carries the pairing code, so it is shown only on request on your own screen and never sent anywhere.
* **Tailscale is optional.** On one Wi-Fi nothing else is needed. Away from home, the phones need some way to reach each other; Ultimate
  has no server of its own (by design: no mandatory cloud), so the card suggests a private network you own (Tailscale or WireGuard).
* **Cameras on the watch** (watch 1.10.0): a *Cameras* launcher entry and a chip on the watch's main screen. While it is open the watch
  sends `cams:on` every 4 s over the Wear OS message link; the phone (`WatchCamFeed`) opens every mesh camera that is on, and sends each
  new picture from its camera registry, shrunk to 360 px and JPEG 60, on `/ultimate/cam` (`WatchCams.encode`: `id\tname\n` + JPEG),
  about 3 a second for one camera. With nothing to show it sends a status (mesh off, none, connecting). It stops 10 s after the last ask
  (or at `cams:off`) and closes only the cameras it opened. Read-only, so not behind "Watch controls the phone".
* **Browser**: the `/cameras` page now asks to watch every mesh camera that is on, once per page load.
* The browser join page gains **Watch the cameras** (the existing `/cameras` page). A browser can't be a camera here: it can't keep
  filming in the background, the app can.

Verified: JVM tests (`CameraPairingTest`), Robolectric/Compose tests (`CamerasEasyUiTest`), the existing camera suites. **Not verified on
a phone or watch**: the live preview, the scan-to-pair flow between two real phones, Dim screen, the grid with real cameras, and pictures arriving on a Galaxy Watch.

## What it does

* **Camera mode** (Ultimate+ only): on the camera phone, Octopus Mesh → *Camera mode* → **Arm camera**. A foreground service of type
  `camera` (plus `microphone` **only while Include sound is on**) opens the back camera and shares it with approved viewers.
* **Always visible**: an ongoing notification (lock-screen visible) says the camera is on, names who is watching ("Z Flip 6 is watching this
  camera"), shows the state and has **Stop**. If notifications are blocked, arming is refused. There is no hidden mode.
* **Local, explicit start/stop**: only a tap on the camera phone arms it. A viewer cannot (no command exists that starts it), boot does not
  (no `BOOT_COMPLETED` receiver touches it; Android 15 forbids it anyway), and a killed process or restarted phone does not.
* **Persistent config, never persistent arming**: name, quality (Low/Standard/High), sound (off by default) and network policy survive
  restarts. If the camera was armed when the process or phone died, the screen shows *"Camera was stopped — tap to re-arm"*.
* **Screen off**: while armed it holds a partial wake lock and a low-latency Wi-Fi lock (re-taken every 6 h), released on Stop.
* **Recovery**: a link failure retries with bounded exponential backoff (1 s → 30 s cap, jitter only shortens). No Wi-Fi at all is
  *Offline* (waits, no retry storm); the network's return retries at once. States: Stopped, Starting, Live, Reconnecting, Offline, Error.
  Viewers also retry with the same backoff and stop with a reason if the camera says no.
* **Health**, on the camera screen and sent to viewers in the mesh heartbeat: battery %, charging, temperature, thermal level, link quality,
  uptime, last error, current capture size/fps. **Thermal throttling**: Android thermal status ≥ SEVERE, or battery ≥ 42 °C, drops the
  capture one step (≤ 10 fps, smaller picture); ≥ CRITICAL or ≥ 46 °C drops to 320×240@5; it recovers one step at a time after 60 s and
  3 °C of margin.
* **Per-viewer approval and revocation**: see security notes.
* **Local Only** (default, the only selectable policy now): see below.

## Architecture

Pure Kotlin in `app/src/main/java/app/ultimate/mesh/home/` (compiled into every edition's unit tests, and unreachable from Ultimate's runtime
because only `src/ultimateplus` references it):

| File | Role |
| --- | --- |
| `CameraStateMachine.kt` | `Backoff`, `CameraState`, `CameraEvent`/`CameraEffect`, the reducer. Only `Arm` leaves Stopped/Error. |
| `CameraController.kt` | Runs effects against `CaptureSource` / `CameraTransport` / `PowerLock` / `Scheduler` / `HealthSource`; events are queued and handled one at a time on an injected executor. |
| `CameraConfig.kt` | Settings, `ArmMarker` (restore notice only), `RestoreNotice`. No "auto start" field exists. |
| `CameraHealth.kt` | `CameraHealth` (+ wire form), `ThermalGovernor`, `LinkQualityTracker`. |
| `NetworkPolicy.kt` | `LOCAL_ONLY` (default) and `PRIVATE_NETWORK` ("Away from home too"); `SdpPolicy` strips non-local candidates. |
| `ViewerIdentity.kt`, `ViewerGrants.kt` | Per-viewer keys, signed requests, the approval list, and `ViewerGate` (the one door for camera requests). |
| `CameraUiLogic.kt` | Arm preconditions, viewer activity, notification wording. |
| `CameraSeams.kt` | Interfaces: the device seams above plus `HubRouter`, `EventDetector`, `ClipRecorder` (not implemented). |

Android, in `app/src/ultimateplus/java/app/ultimate/mesh/`: `CameraNode` (process singleton), `CameraNodeService` (the foreground service),
`CameraAndroid.kt` (WebRTC capture source, mesh transport, wake/Wi-Fi lock, battery/thermal reader, network watcher, prefs),
`CameraModeCard.kt` (UI), `ViewerKeys.kt` (Keystore EC key), plus the changed `CameraRtc`, `LiveViewer`, `MeshHost`, `MeshManager`.
Existing capture (WebRTC/Camera2), signalling, `om2` encryption, discovery and pairing are reused, not rewritten.

Test-only simulation: `app/src/test/.../mesh/home/SimKit.kt` (`SimulatedCaptureSource`, `SimulatedCameraTransport`, `ManualScheduler`,
`SimNetwork`, `FakePower`, `SimPhone`).

## Local Only

Under Local Only (default ON) a camera: answers only peers whose address is private IPv4, link-local, unique-local IPv6 or loopback
(Tailscale's 100.64/10 and `fd7a:115c:a1e0::/48` are *not* local); never contacts a STUN/TURN server (the old "live video across different
networks" switch is gone); and removes every public, server-reflexive, relayed or overlay address from both call descriptions. The mesh's own
discovery/gossip (2.42.0 address book, Tailscale seeds) is unchanged: Local Only governs the **camera**, not the rest of the mesh.

**Away from home too** (3.42.0, `NetworkPolicy.PRIVATE_NETWORK`) is a switch on the camera phone, off by default and only changeable while the camera
is off. It also admits Tailscale's addresses, and nothing else: no STUN, no relay of ours, no port forwarding, no public address in a call. The
viewer must still be approved and sign every request. The watching phone puts its own Tailscale address into a call only when it reaches the
camera that way (`NetworkPolicy.toWatch`). Tailscale itself may relay its encrypted traffic when two devices can't connect directly.

## Security notes

Audit of `MeshWire` (`om2`), `MeshNode`, the replay guard and the camera path. Everything marked **fixed** has a test that fails on 2.47.1.

| # | Finding in 2.47.1 | Status |
| --- | --- | --- |
| 1 | **No per-device identity.** One shared pairing code; `from` is a self-asserted string inside the ciphertext. A camera could not tell viewers apart, any paired device could impersonate another, and removing one device meant changing the code everywhere. | **Fixed for cameras.** Each viewer has an ECDSA P-256 key (Android Keystore). Every camera request carries a signature over camera id, command, a hash of the arguments, a timestamp and a one-time nonce. The camera serves only keys its owner approved on the camera phone. Remove = revoke that key; a revoked key stays revoked and a fresh key is just another pending device. Tests: `ViewerAccessTest`. |
| 2 | **Camera access was gated by "lends" only**: any paired device got frames. | **Fixed.** `ViewerGate`: armed, allowed network, valid fresh single-use signature, approved key. Pending requests are listed for the owner (capped at 8); nothing is recorded when the camera is off. |
| 3 | **Revocation** impossible without rotating the code; live calls could not be cut. | **Fixed.** `ViewerGrants.revoke` closes that viewer's WebRTC call immediately (`CameraRtc.closeViewer`); calls are keyed by key fingerprint, so one viewer cannot fetch or close another's call. |
| 4 | **Replay guard evicted by count**: only the newest 4,096 (from, seq) pairs were kept, so after 4,096 other frames a still-fresh frame could be replayed inside its 60 s window. | **Fixed.** Entries expire by age (2× the skew window); if full it refuses rather than forgets. `MeshSecurityTest`. |
| 5 | **Unauthenticated unbounded read.** `readLine()` ran before authentication with no length limit and no overall deadline: one stranger could make the phone buffer unbounded data or hold threads by trickling bytes. | **Fixed.** `BoundedLine`: 16 KB limit and a total deadline (5 s); at most 48 connections served at once. Replies are bounded the same way. |
| 6 | **Replies not bound to requests**: a valid reply to a different request, or a reflected copy of our own frame, was accepted. | **Fixed.** Replies carry `re` = the request's seq (checked when present) and our own frames are refused as replies. (`re` is checked when present so 2.48 still talks to older nodes; an attacker with the pairing code can strip it, so this stops swapping by outsiders only.) |
| 7 | Node id was random per mesh start, so a camera that restarted its link looked like a new device. | **Fixed**: persisted id (`MeshStore.nodeId`). Also fixes spurious "new device joined" alerts. |
| 8 | The camera could not be reached from beyond the LAN only by accident of STUN default (STUN was ON by default). | **Changed**: Local Only default; STUN never used. |
| 9 | **Short pairing codes can be brute-forced offline** from one captured frame or from the 32-bit key fingerprint in the NSD service name / Bluetooth tag; no forward secrecy; the salt is fixed. | **Not fixed** (needs a PAKE such as SPAKE2). Mitigated by PBKDF2 (120k rounds) and the on-screen strength warning. A long code matters more than anything else here. With the code an attacker can read mesh traffic (not camera video, which is DTLS-SRTP end to end) and appear as a mesh peer, but cannot watch a camera (needs an approved viewer key). |
| 10 | Viewer *name* shown in the approval list is chosen by the viewer. | **Mitigated**: the list shows the key's short code (also shown on the viewing phone). Compare codes before approving. (See 17: the name is now signed and fixed once approved.) |
| 11 | Anyone with the code can make a peer connect to an arbitrary host:port through gossiped addresses (blind connect + one sealed frame). | **Not fixed**, low impact. |
| 12 | No rate limit on failed frames per source. | **Not fixed**; the connection cap and deadline bound the cost. |
| 13 | **(Review fix) Grants were looked up by the 32-bit key code only**, and any EC curve was accepted, so a paired or removed device could grind a key whose short code equals an approved viewer's (about 2^32 hashes) and inherit its approval. | **Fixed.** A grant is used only if the *whole public key* matches (`Decision.Mismatch` otherwise; nothing is recorded or changed), and only P-256 keys verify. The short code is for showing only. Tests: `aKeyWithTheSameShortCodeAsAnApprovedViewerIsNotThatViewer`, `onlyAnOrdinaryP256KeyCanBeAViewer`. |
| 14 | **(Review fix) The network policy was judged on a stale address.** `MeshNode` passed the camera handler the address a peer last announced in a heartbeat, not the connection's real source, so a device on Tailscale or a public address could pass `LOCAL_ONLY` by using a LAN peer's id. | **Fixed.** The handler gets the live socket address. Test: `aCommandIsJudgedByTheAddressItArrivedFromNotTheOneThePeerLastAnnounced`. |
| 15 | **(Review fix) SDP filter was fail-open.** Mixed `\r\n`/`\n` line breaks hid candidate and `c=` lines from it; candidate lines that did not match its pattern, and `a=rtcp:` / `o=` lines, passed through; `010.0.0.1` was read as private. | **Fixed.** Lines are split every way libwebrtc splits them; any `a=candidate:` line that is not an allowed plain `host` candidate is dropped (as is `a=remote-candidates`); `c=`, `a=rtcp:` and `o=` addresses are blanked; IPv4 with leading zeros is refused. Tests in `CameraHealthPolicyTest`. |
| 16 | **(Review fix) Replay memory could be used up by people who may not watch.** The nonce was recorded before the approval check, so a removed device or strangers could fill it and make every approved viewer "repeated request" for a minute. | **Fixed.** Approval is checked first; only approved requests use nonce space. Test: `peopleWhoCannotWatchCannotUseUpTheReplayMemoryOfThoseWhoCan`. |
| 17 | **(Review fix) The viewer's displayed name was unsigned** (a device on the wire could relabel a viewer) and an approved viewer could rename itself later in the camera's notification. | **Fixed.** The name is part of what is signed (`ua-cam-v2`; the camera and viewer ship together in 2.48.0), and the name the owner approved is kept. Test: `theViewersNameIsSignedAndFixedOnceTheOwnerApproved`. |
| 18 | **(Review fix) Not-live cameras served viewers.** The gate used "armed", which includes starting, reconnecting and offline, when the screen and notification cannot name viewers. | **Fixed.** Viewers are served only while the camera is `Live`; otherwise the viewer is told to retry. The notification channel being switched off now also stops arming. Tests: `aCameraThatIsNotLiveYetServesNothingAndDoesNotRecordTheAsker`, `cameraModeCannotRunWhereItsNotificationIsSwitchedOff`. |
| 19 | **(Review fix) A microphone foreground type outside camera sound.** The mesh service added the microphone type whenever the permission was granted, even for a camera armed with sound off; the camera service's failure fallback declared the manifest types. | **Fixed.** While the camera is on, the mesh service declares the microphone only if the camera's sound is on; the fallback is gone and arming without the camera permission never starts the service. Tests: `theMeshServiceStartedForAnArmedCameraWithSoundOffNeverDeclaresTheMicrophone`, `theCameraServiceStartsInTheForegroundWithoutTheMicrophoneTypeWhileSoundIsOff`. |
| 20 | **(Review fix) A revoked viewer's call could outlive the revocation.** A call being set up on its own thread could register after `closeViewer`, and a camera release could dispose a connection in use. | **Fixed.** Setup tickets go stale on revoke/replace/release, each call has its own lock around native use, and the viewer is re-checked just before registration. Test: `a setup whose viewer was removed, replaced or whose camera was released is stale`. |

Residual risk of the signature scheme: a request is single-use, so a sniffed proof cannot be replayed; an attacker who both holds the pairing
code and can block the legitimate request in flight could use it once within 30 s. Viewer keys never leave the Keystore. If a phone's Keystore
refuses EC keys, an in-memory key is used and the phone must be approved again after a restart.

Constraints, each enforced by a test: no root/Shizuku; no accounts or cloud; no remote activation without the owner's per-viewer opt-in (a test sends every defined mesh command
to a stopped camera, `cam.start` included, and a source scan checks `MeshHost` arms only in `startFor`, after `checkStart`); no hidden mode (arming refused without notifications; notification is
always posted before capture opens); audio off by default and the microphone opened only when the owner turned it on; no auto-arm after
reboot or process death; no public endpoint (Local Only).

## Known limits

* **Unverified on hardware** (see checklist). Camera2/WebRTC capture, the foreground-service rules on Android 14/15, wake/Wi-Fi lock
  behaviour with the screen off, vendor battery savers, thermal readings, and recovery timing are tested only through simulation.
* Aggressive vendor battery managers (Samsung, Xiaomi) can still kill a foreground service; exempt Ultimate+ from battery optimisation on
  the camera phone.
* From 2.48.0 to 3.41.0 the camera was **not** viewable off the home Wi-Fi, including over Tailscale (a deliberate change from 2.42.0's
  mesh-over-Tailscale for *cameras*). Since 3.42.0 *Away from home too* allows it.
* Viewers on 2.47.x cannot watch a 2.48.0 camera (no signature): update both.
* First request from a new viewer is refused until approved on the camera phone; the viewer is told to approve it there.
* No recording, motion detection or hub routing (interfaces only). Back camera only. One quality/size for all viewers.
* If the camera permission is revoked in the instant between the arm tap and the service starting, Android may log a missed
  `startForeground`; the service then stops without opening anything.
* The mesh must have been started once with the pairing code on the camera phone (the code is stored sealed by the Keystore). Arming starts
  the mesh with it and stops it again on Stop.
* Link quality is a heuristic from reconnect counts, not a Wi-Fi measurement.

## Two-phone hardware test procedure (owner)

Needs: a camera phone (old phone, Ultimate+ 2.48.0, on the home Wi-Fi, ideally on a charger) and a viewing phone (e.g. Galaxy Z Flip 6, Ultimate+ 2.48.0, same Wi-Fi). Record device models, Android versions and the result of every step.

1. **Install and pair.** Install the Ultimate+ release APK on both. On both: Octopus Mesh → same long pairing code → Start. Each lists the other.
2. **First launch is off.** On the camera phone the Camera mode card says *Stopped*, sound is off, Local only is on. No camera indicator, no notification.
3. **Denial.** Revoke the Camera permission in Settings, tap Arm: a red message explains it; nothing runs. Repeat with notifications blocked. Re-allow.
4. **Arm.** Set a name, tap Arm camera (grant permissions). The notification appears: "Camera is on · nobody is watching", with Stop. The status chip becomes Live.
5. **Approval.** On the viewer, tap *Watch camera* on the camera's card: it says it is waiting for approval and shows a code. On the camera phone the same code appears under *Who can watch*; compare, tap **Approve**. Tap Watch camera again: live video appears.
6. **Viewer named.** While watching, the camera notification and screen read "Z Flip 6 is watching this camera". Sound is off: confirm no sound and that no microphone indicator shows.
7. **Sound.** Stop, turn on *Include sound*, arm, watch: sound plays, the Android microphone indicator shows; turn it off again afterwards.
8. **Revocation.** Tap **Remove** next to the viewer on the camera phone: its video must stop within a few seconds, and Watch camera now says it was removed. Approve it again afterwards.
9. **Screen off, 60 minutes.** Lock the camera phone; keep watching from the viewer for 60 min. Note drops, battery drain, temperature, and the health panel values.
10. **30-second outage.** Switch the router off (or the camera phone's Wi-Fi) for 30 s: the card should say *Offline* (no retry storm); after it returns the camera should be Live and the viewer picture back within 15 s. Repeat by only dropping the viewer's Wi-Fi.
11. **Local Stop.** Tap Stop in the notification: the notification disappears, the camera indicator goes off, the viewer shows lost contact. Confirm in Settings → Battery that the app is not holding a wake lock.
12. **Reboot.** Arm, then restart the camera phone. After boot nothing runs; opening Octopus Mesh shows *Camera was stopped — tap to re-arm*. Also force-stop the app while armed and check the same.
13. **Heat.** Arm in a warm place or on a charger in the sun; watch whether the health panel lowers the capture size (this needs a genuinely warm phone).
14. **8-hour supervised soak.** Arm on a charger, watched intermittently; at the end record battery, temperature, any "last problem", reconnect count, and whether the camera is still Live. Stay in the room.

## What steps 2 and 3 will add (not built)

* **Step 2, remote viewing (built in 3.42.0).** Admit `NetworkPolicy.PRIVATE_NETWORK` (Tailscale/WireGuard addresses only, already modelled in `NetworkPolicy`
  and `SdpPolicy`); a selector next to the Local-only row; the viewer's ICE candidates and the gate's `allowsPeer` already take the policy.
  No STUN, no port forwarding, no public endpoint, no relay.
* **Step 3, grid and registry.** Many cameras on the viewing phone, a registry of cameras by stable id (`MeshStore.nodeId` and the viewer
  key already give stable identities). Uses `HubRouter` for a future single gateway.
* Later: `EventDetector` (motion/person) and `ClipRecorder` (local clips) hang off the capture source's frames; neither exists yet.
