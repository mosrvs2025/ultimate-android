# Octopus Mesh: your own devices, working together (Ultimate+)

Your phones, tablets, computers and watch find each other, lend each other their senses and pass things over. No server and no account:
only devices with your pairing code can join, and nothing runs until you start it. Turning a spare phone into a camera has its own page:
[OCTOPUS_HOME.md](OCTOPUS_HOME.md).

## How it fits together

| Part | Where | What it does |
| --- | --- | --- |
| Messages | `mesh/MeshWire` | Everything, names and message kinds included, is inside AES-256-GCM with a key made from the pairing code (PBKDF2, 120,000 rounds) and a fresh nonce each time. Replays and messages older than 60 s are refused. |
| Who does what | `mesh/Routing` | A job under 15 ms stays where it is (a reflex). Anything heavier goes to the device expected to finish first, sparing one low on battery. |
| Staying together | `mesh/MeshNode` | Heartbeats carry what each device can do, how busy it is and whom it knows, so one address is enough to find all of them. A failed send goes to the next best device, and in the end to this one. |
| On Android | `src/ultimateplus/.../mesh/` | `MeshManager` finds devices, `MeshTool` draws them as arms, and a notification with Stop stays for as long as it runs. After a restart it starts again when you open the app; Android doesn't allow sooner. |

## Finding each other

1. A signed broadcast on the Wi-Fi (UDP 47800; the devices then talk over TCP 47801), and Android's own service discovery for routers that
   swallow broadcasts.
2. Bluetooth, to know that a phone is near. It carries no data, and nearness is a band (right next to, arm's reach, same room, far), never metres.
3. From anywhere (`mesh/Reach.kt`): devices remember each other's addresses, Tailscale first, then other VPNs. Without one of those, devices on
   different networks can't reach each other. There is no relay, and the screen says so.

Guest Wi-Fi often keeps devices apart. A hotspot on one phone gets around it.

## What they can do for each other

- **Send** apps, links, text and files; ring, talk out loud and turn the flashlight on.
- **Lend senses.** Record motion on another phone, or show its readings in Blueprint. Only on a phone that lends itself, and it shows a banner with Stop.
- **Measure distance by sound** (`PeerRange`): both phones chirp once, each hears both chirps, and the clocks cancel out. In simulation it is within
  2 to 4 cm from 0.3 to 7 m. Many phones filter sound that high, and a phone that heard nothing says so.
- **Live picture and sound** (WebRTC): the camera is shared only after you arm it on that phone, and its notification names who is watching. The
  call is set up through the mesh's own sealed messages (`rtc.offer`, `rtc.answer`, `rtc.bye`), and the stream is encrypted. If a direct connection
  isn't possible it falls back to still pictures, 3 to 4 a second, and says so.
- **Rules** hear about it: `mesh:device_joined`, `device_back`, `device_lost`, `device_near`, `device_away`.

There is no hidden mode, and none will be added.

## Measured

`MeshTest` runs three real nodes over loopback sockets, and `MeshSim` compares designs on 2,000 made-up jobs and outages
(`app/build/mesh-benchmark.txt`). `MeshRemoteTest` covers lending, refusals and distance by sound; `ReachTest` covers addresses.

## Limits

- **Few of these have been tried on two phones**, and connecting across two networks hasn't been.
- Whoever knows the pairing code is trusted. A short code can be guessed from one captured message, so the screen warns about weak ones. A key
  exchange for each pair (SPAKE2, say) would fix that and isn't built; until then there is no forward secrecy.
- The only shared job is a small calculation that can be checked. Devices don't send each other code, on purpose.
