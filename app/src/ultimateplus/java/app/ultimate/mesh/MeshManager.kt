package app.ultimate.mesh
import app.ultimate.drive.SceneLink

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import app.ultimate.MainActivity
import app.ultimate.R
import app.ultimate.UltimateApp
import app.ultimate.web.WebNodes
import app.ultimate.mesh.home.Backoff
import app.ultimate.mesh.home.NetworkPolicy
import app.ultimate.mesh.home.ViewerAuth
import app.ultimate.mesh.home.DeviceNames
import app.ultimate.mesh.home.ViewerGate
import app.ultimate.core.Signal
import app.ultimate.movement.MovementStore
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Runs this phone's side of the Octopus Mesh while the user has it switched on: finding the owner's other devices
 * (signed UDP broadcast, network-service discovery, Bluetooth presence), announcing new ones, answering their requests
 * if and only if the owner has chosen to lend this phone, and sending requests to them.
 * Off by default and never started on its own the first time. Turning it off closes every socket and forgets every peer.
 */
class MeshManager private constructor(private val app: Context) : DeviceFling.Provider {
    data class Flow(val from: String, val to: String, val at: Long, val ok: Boolean)

    /** A recording running on another device that this phone started. */
    data class RemoteRecording(
        val peerId: String, val peerName: String,
        val phase: Phase = Phase.Starting,
        val rows: Int = 0, val ms: Long = 0, val reps: Int = 0, val activeSeconds: Double = 0.0, val rms: Double = 0.0,
        val sets: List<RepCounter.EffortSet> = emptyList(),
        val fetched: Int = 0, val total: Int = 0, val keptInMovement: Boolean = false,
        val error: String? = null,
    ) { enum class Phase { Starting, Recording, Stopping, Fetching, Done, Failed } }

    sealed interface RangeState {
        data object Idle : RangeState
        data class Measuring(val peerName: String, val run: Int, val of: Int) : RangeState
        data class Result(val peerName: String, val metres: Double, val spreadMetres: Double, val runs: Int, val confidence: PeerRange.Confidence, val note: String) : RangeState
        data class Failed(val peerName: String, val why: String) : RangeState
    }

    /** The map of the owner's devices, built from the distances between every pair (see [HouseLayout]). */
    sealed interface HouseState {
        data object Idle : HouseState
        data class Measuring(val a: String, val b: String, val done: Int, val total: Int) : HouseState
        data class Done(val result: HouseLayout.Result, val names: Map<String, String>, val measured: List<HouseLayout.Measure>, val failed: List<String>, val at: Long) : HouseState
    }

    data class State(
        val running: Boolean = false,
        val selfId: String = "",
        /** Devices whose live camera picture has arrived here. */
        val liveIds: Set<String> = emptySet(),
        val selfName: String = Build.MODEL,
        val profile: DeviceProfile = DeviceProfile.Unknown,
        val lends: Boolean = false,
        val accepts: Boolean = true,
        val recordingFor: String? = null,
        val code: String? = null,
        val port: Int = -1,
        val fingerprint: String = "",
        val capacity: Double = 0.0,
        val peers: List<MeshNode.Peer> = emptyList(),
        val alive: Set<String> = emptySet(),
        val known: List<Roster.Known> = emptyList(),
        val bleBands: Map<String, MeshBleCodec.Band> = emptyMap(),
        val strangersNearby: List<MeshBleCodec.Band> = emptyList(),
        val bleNote: String? = null,
        val notices: List<String> = emptyList(),
        /** The newest short message (what just happened, or what didn't), and when: shown for a few seconds, then gone. */
        val toast: Pair<String, Long>? = null,
        /** The last distance measured by sound to each device (metres, when). */
        val distances: Map<String, Pair<Double, Long>> = emptyMap(),
        /** The picture quality you last set for each device's camera. */
        val camQuality: Map<String, app.ultimate.mesh.home.CameraQuality> = emptyMap(),
        val flows: List<Flow> = emptyList(),
        val log: List<String> = emptyList(),
        val stats: MeshNode.Stats? = null,
        val busy: Int = 0,
        val remote: RemoteRecording? = null,
        /** Devices whose cameras this phone is showing right now (ids). */
        val viewing: Set<String> = emptySet(),
        /** The flashlight state you last asked each device for, and when (shown at once, until the device's own report catches up). */
        val torchTapped: Map<String, Pair<Boolean, Long>> = emptyMap(),
        /** Devices this phone is ringing right now. */
        val ringing: Set<String> = emptySet(),
        /** One line per device for its card on My cameras (refused, lost contact, couldn't flip…), instead of stacked banners. */
        val camNotes: Map<String, String> = emptyMap(),
        /** Devices whose camera this phone has refused as off (the gate said so); cleared once a picture arrives. */
        val camOff: Set<String> = emptySet(),
        /** Devices you asked to start their camera, and when. */
        val asked: Map<String, Long> = emptyMap(),
        /** The names you gave your devices, by id. */
        val nicknames: Map<String, String> = emptyMap(),
        val range: RangeState = RangeState.Idle,
        val house: HouseState = HouseState.Idle,
        /** You on the device map, from the watch beacon (null while not tracking); and which devices could not hear it. */
        val you: WhereAmI.Estimate? = null,
        val youNote: String? = null,
        val error: String? = null,
    ) {
        /** How many times this phone's own speed the connected devices add, counting this one. */
        val meshPower: Double get() = if (capacity <= 0) 1.0 else 1.0 + peers.filter { it.id in alive }.sumOf { it.capacity } / capacity
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    init {
        // The Cameras page (in a computer's or the Quest's browser) lists these same devices and can start or stop watching them.
        CamNodes.list = { _state.value.let { s -> s.peers.filter { it.id in s.alive && it.profile.camOn }.map { CamNodes.Node(it.id, label(it), it.id in s.viewing) } } }
        CamNodes.watch = { id, on -> val known = _state.value.peers.any { it.id == id && it.id in _state.value.alive && it.profile.camOn }
            if (known && on) viewCamera(id) else if (!on) stopViewingCamera(id); known || !on }
    }
    private val _state = MutableStateFlow(State(lends = MeshStore(app).lends, accepts = MeshStore(app).accepts, nicknames = DeviceNames.decode(MeshStore(app).nicknames)))
    val state: StateFlow<State> = _state.asStateFlow()
    init {
        // The home screen's Devices card: your other devices, one line each, with their flashlight and ringer.
        MeshDevices.act = { id, a -> when (a) {
            MeshDevices.Action.TorchOn -> torch(id, true); MeshDevices.Action.TorchOff -> torch(id, false)
            MeshDevices.Action.Ring -> ring(id, true); MeshDevices.Action.StopRinging -> ring(id, false)
            MeshDevices.Action.StartCamera -> askCamera(id)
            MeshDevices.Action.Watch -> viewCamera(id); MeshDevices.Action.StopWatching -> stopViewingCamera(id)
        } }
        MeshDevices.liveView = { id, m -> LiveVideo(id, m, fill = true) }
        scope.launch { LiveTracks.tracks.collect { t -> _state.update { it.copy(liveIds = t.filterValues { v -> v.video != null }.keys) } } }
        scope.launch {
            _state.collect { s ->
                val now = System.currentTimeMillis()
                MeshDevices.publish(s.peers.map { p ->
                    val on = p.id in s.alive
                    MeshDevices.Device(p.id, label(p), on,
                        MeshDevices.line(on, p.profile.camOn, p.id in s.viewing, p.battery, s.distances[p.id]?.first, s.bleBands[p.id]?.label),
                        camOn = p.profile.camOn, torchOn = RemoteMath.torchLit(p.profile.torch, s.torchTapped[p.id], now), ringing = p.id in s.ringing, lends = p.profile.lends,
                        watching = p.id in s.viewing, live = p.id in s.liveIds)
                }, s.running)
            }
        }
    }
    val store = MeshStore(app)
    private var roster = Roster.decode(store.roster)
    private var node: MeshNode? = null
    private var ble: MeshBle? = null
    private var nsd: MeshNsd? = null
    private var key: ByteArray? = null
    private var jobs = listOf<Job>()
    private var remoteJob: Job? = null
    private var udp: DatagramSocket? = null
    private var lock: WifiManager.MulticastLock? = null
    private val host = MeshHost(app, lends = { store.lends }, onChange = ::onHostChange, notifyPing = ::notifyPing, accepts = { store.accepts }, rangeToPeer = { id -> rangeTo(id, runs = 2) }, selfId = { node?.id.orEmpty() })
    private val ranger = PeerRanger(app)
    private var rangeRecord: Job? = null

    private fun log(line: String) = _state.update { it.copy(log = (listOf("%tT  %s".format(System.currentTimeMillis(), line)) + it.log).take(80)) }
    private fun notice(text: String) { log(text); _state.update { it.copy(toast = text to System.currentTimeMillis()) } }
    fun dismissToast() = _state.update { it.copy(toast = null) }
    private fun fail(peerId: String, action: String, e: Throwable) = notice(MeshWords.error("$action ${peerName(peerId)}", e.message, peerName(peerId)))
    fun dismissNotice(text: String) = _state.update { it.copy(notices = it.notices - text) }

    private fun battery(): Double? {
        val bm = app.getSystemService(BatteryManager::class.java) ?: return null
        if (bm.isCharging) return 1.0
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }?.div(100.0)
    }

    private fun profile() = MeshProfiles.local(app, store.lends)

    /** Brings the mesh back if it was on when the app last closed. Quiet if it was not, or if Android will not allow it from here. */
    fun resumeIfWasOn() {
        if (_state.value.running || !store.wasOn) return
        store.loadCode()?.let { start(it, resumed = true) }
    }

    /** The start in progress, if any. A second start while one is under way joins it (it would only fight over the same ports). */
    @Volatile private var startJob: Job? = null
    private val startLock = Any()

    /** Starts the mesh. Returns whether this call began a start: false if it is already running or a start is already under way (that one is not this caller's). */
    @Volatile private var carNet: CarNetwork? = null
    @Volatile private var carHost: String? = null

    /** A car network was joined (or left, with null): reach the phone that made it over that network. */
    fun useCarNetwork(c: CarNetwork?, host: String?) {
        carNet = c; carHost = host
        val n = node ?: return
        n.bindFor = c?.let { net -> { sock: java.net.Socket, h: String -> net.bind(sock, h) } }
        if (c != null && host != null) scope.launch { runCatching { n.addSeed(host, PORT) } }
    }

    fun start(code: String, resumed: Boolean = false): Boolean = synchronized(startLock) {
        if (_state.value.running || startJob?.isActive == true) return@synchronized false
        _state.update { it.copy(error = null) }   // an error shown now is about this attempt, never the last one
        startJob = scope.launch {
            try {
                val k = MeshWire.keyFromCode(code.trim())
                key = k
                log("measuring this phone…")
                val cap = Kernels.calibrate()
                val n = MeshNode(Build.MODEL, k, id = store.nodeId, port = PORT, capacity = cap, battery = ::battery, log = ::log, profile = ::profile).start()
                node = n
                n.commands = MeshNode.CommandHandler { from, cmd, args ->
                    if (cmd == SceneLink.POLL) {
                        if (store.lends && from.id in state.value.alive) SceneLink.reply(from.id, android.os.SystemClock.elapsedRealtime()) else emptyMap()
                    } else host.handle(from, cmd, args)
                }
                carNet?.let { c -> n.bindFor = { sock, h -> c.bind(sock, h) } }
                n.onEvent = ::onPeerEvent
                lock = (app.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("ultimate-mesh").apply { setReferenceCounted(false); acquire() }
                val sock = DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(BEACON_PORT)) }
                udp = sock
                store.saveCode(code.trim()); store.wasOn = true
                val fp = MeshWire.fingerprint(k)
                _state.update { State(running = true, selfId = n.id, port = n.boundPort, fingerprint = fp, capacity = cap, profile = profile(), lends = store.lends, accepts = store.accepts, code = code.trim(), known = roster.known, log = it.log) }
                nsd = MeshNsd(app, fp, n.id, n.boundPort, ::log) { h, p -> if (n.peers().none { it.host == h && it.port == p }) n.addSeed(h, p) }.also { it.start() }
                ble = MeshBle(app, k, n.id) { }.also { it.start() }
                if (!isActive) { teardown(); return@launch }   // stopped while starting: release what this start made, whenever it got to it
                if (!refreshService() && resumed) {
                    log("could not resume in the background: open Octopus Mesh and press Start")
                    teardown(); return@launch
                }
                jobs = listOf(
                    scope.launch { // beacon
                        var seq = 0L
                        while (isActive) {
                            val line = MeshWire.encode(MeshWire.Frame(MeshWire.Type.HELLO, n.id, System.currentTimeMillis() * 1000 + seq++, System.currentTimeMillis(), mapOf("port" to n.boundPort.toString())), k).toByteArray()
                            runCatching { sock.send(DatagramPacket(line, line.size, InetAddress.getByName("255.255.255.255"), BEACON_PORT)) }
                            delay(2_000)
                        }
                    },
                    scope.launch { // listen for beacons
                        val buf = ByteArray(2048); val replay = ReplayGuard()
                        while (isActive) {
                            val p = DatagramPacket(buf, buf.size)
                            runCatching { sock.receive(p) }.onFailure { return@launch }
                            val f = runCatching { MeshWire.decode(String(p.data, 0, p.length), k) }.getOrNull() ?: continue
                            if (f.from == n.id || !replay.firstTime(f.from, f.seq)) continue
                            val port = f.payload["port"]?.toIntOrNull() ?: continue
                            if (n.peers().none { it.id == f.from }) n.addSeed(p.address.hostAddress ?: continue, port)
                        }
                    },
                    scope.launch { // look for remembered devices that are not here, on every address they gave (Tailscale and VPN first)
                        while (isActive) {
                            val peers = n.peers()
                            peers.forEach { if (n.alive(it)) remember(it) }
                            val alive = peers.filter(n::alive).map { it.id }.toSet()
                            carHost?.let { h -> if (peers.none { it.host == h && n.alive(it) }) n.addSeed(h, PORT) }
                            Reach.toTry(Reach.decodeBook(store.addressBook), alive, Reach.decode(store.typedAddresses)).forEach { h ->
                                if (peers.none { it.host == h && n.alive(it) }) n.addSeed(h, PORT)
                            }
                            delay(20_000)
                        }
                    },
                    scope.launch { // mirror node state for the UI
                        while (isActive) {
                            val peers = n.peers()
                            val near = ble?.nearby().orEmpty()
                            val byPeer = peers.mapNotNull { p -> near[MeshBleCodec.tagHex(k, p.id)]?.let { p.id to it.band } }.toMap()
                            nearness(peers, byPeer)
                            val matched = peers.map { MeshBleCodec.tagHex(k, it.id) }.toSet()
                            _state.update { s -> s.copy(peers = peers, alive = peers.filter(n::alive).map { it.id }.toSet(), stats = n.stats(), profile = profile(), lends = store.lends,
                                bleBands = byPeer, strangersNearby = near.filterKeys { it !in matched }.values.map { it.band }, bleNote = ble?.note,
                                recordingFor = host.recordingFor, known = roster.known,
                                flows = s.flows.filter { System.currentTimeMillis() - it.at < 2_500 }) }
                            delay(250)
                        }
                    },
                )
                if (resumed) log("mesh resumed")
            } catch (e: Exception) {
                log("could not start: ${e.message}"); teardown(); _state.update { it.copy(error = e.message) }
            }
        }
        true
    }

    // ---- who is here ----

    private fun onPeerEvent(e: MeshNode.PeerEvent) {
        val p = e.peer
        when (e) {
            is MeshNode.PeerEvent.Joined, is MeshNode.PeerEvent.Returned -> {
                remember(p)
                val s = roster.seen(p.id, p.name, System.currentTimeMillis())
                store.roster = roster.encode()
                when (s) {
                    is Roster.Sighting.New -> {
                        senses()?.publish(Signal("mesh", "device_joined", "${p.name} joined your mesh", mapOf("device" to p.name)))
                        val text = "New device joined your mesh: ${p.name} (${p.profile.describe()})"
                        log(text); notice(text); announce("New device on your mesh", "${p.name} · ${p.profile.describe()}")
                    }
                    is Roster.Sighting.Back -> { log("${p.name} is back after ${s.awayMs / 60_000} min"); senses()?.publish(Signal("mesh", "device_back", "${p.name} is back in reach", mapOf("device" to p.name))) }
                    Roster.Sighting.Same -> log("${p.name} reconnected")
                }
            }
            is MeshNode.PeerEvent.Lost -> { log("${p.name} went out of reach"); senses()?.publish(Signal("mesh", "device_lost", "${p.name} went out of reach", mapOf("device" to p.name))) }
        }
    }

    private fun senses() = (app as? UltimateApp)?.senses

    /** Tells the senses bus when a known device crosses between "within arm's reach" and further away, once per crossing. */
    private val wasNear = HashMap<String, Boolean>()
    private fun nearness(peers: List<MeshNode.Peer>, bands: Map<String, MeshBleCodec.Band>) {
        for (p in peers) {
            val band = bands[p.id] ?: continue
            val near = band == MeshBleCodec.Band.Touching || band == MeshBleCodec.Band.Near
            val before = wasNear.put(p.id, near)
            if (before != null && before != near) senses()?.publish(Signal("mesh", if (near) "device_near" else "device_away", if (near) "${p.name} is within arm's reach" else "${p.name} moved away", mapOf("device" to p.name, "band" to band.name)))
        }
    }

    private fun announce(title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ALERTS, "Mesh devices", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(app, 43, Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, "mesh").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(title.hashCode() xor text.hashCode(), NotificationCompat.Builder(app, ALERTS).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build())
    }

    private fun notifyPing(fromName: String) = announce("$fromName is looking for this phone", "Sent from Octopus Mesh")

    private fun onHostChange() { _state.update { it.copy(recordingFor = host.recordingFor) }; refreshService() }

    /** Re-declares the running mesh service (its notification and foreground type), for when something it depends on changed, such as the camera being armed. */
    fun refreshNotification() { if (_state.value.running) refreshService() }

    /** (Re)posts the mesh's ongoing notification, which carries the current status. */
    private fun refreshService(): Boolean = runCatching { app.startForegroundService(Intent(app, MeshService::class.java)) }.isSuccess

    fun forgetDevice(id: String) { roster.forget(id); store.roster = roster.encode() }

    /** Removes the saved code and every remembered device, and stops the mesh. */
    fun forgetEverything() { stop(); roster.forgetAll(); store.forgetAll(); _state.update { it.copy(code = null, known = emptyList()) } }

    fun setLends(on: Boolean) {
        store.lends = on
        if (!on) host.stopRecording()
        _state.update { it.copy(lends = on, profile = profile()) }
        log(if (on) "this phone is now lending its sensors and speaker to your devices" else "this phone stopped lending")
    }

    fun stopLocalRecording() = host.stopRecording()

    fun addAddress(text: String) {
        val (h, p) = text.trim().split(':').let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: PORT) }
        node?.addSeed(h, p)
        // Kept, so this device is looked for there every time, from anywhere.
        store.typedAddresses = (Reach.decode(store.typedAddresses) + h).distinct().takeLast(6).let(Reach::encode)
    }

    /** Notes where [p] can be reached: the address it is connected on now and the ones it says it has (Tailscale, VPN, Wi-Fi). */
    private fun remember(p: MeshNode.Peer) {
        val book = Reach.decodeBook(store.addressBook).toMutableMap()
        val addrs = (p.profile.addrs + p.host).filter { Reach.classify(it) != null }.distinct().take(6)
        if (addrs.isEmpty() || book[p.id] == addrs) return
        book[p.id] = addrs
        store.addressBook = Reach.encodeBook(book)
    }

    /** Where this device is reachable right now, for the screen: (address, how). */
    fun ownAddresses(): List<Pair<String, Reach.Via>> = MeshProfiles.interfaces().mapNotNull { (i, a) -> Reach.classify(a, i)?.let { a to it } }.distinctBy { it.first }.sortedBy { it.second.rank }

    // ---- flinging things to the owner's other devices ----

    init {
        DeviceFling.provider = this
        // The headset view (phone's Wi-Fi server, /house) reads the current map and where you are from here.
        HouseFeed.source = {
            val s = _state.value; val h = s.house as? HouseState.Done; val m = h?.result as? HouseLayout.Result.Map
            if (h == null || m == null) null else { keepYouFor(30_000); HouseFeed.json(m, h.names, h.measured, s.you) }
        }
    }

    fun setAccepts(on: Boolean) { store.accepts = on; _state.update { it.copy(accepts = on) } }

    private fun web() = (app as? UltimateApp)?.sendServer?.web

    /** Screens that joined by opening the phone's /join page: they take links, text, files and apps too. */
    private fun webTargets(): List<DeviceFling.Target> = web()?.list().orEmpty().map { DeviceFling.Target(WEB + it.id, it.name, it.kind, false) }

    override fun targets(): List<DeviceFling.Target> = meshTargets() + webTargets()

    private fun meshTargets(): List<DeviceFling.Target> {
        val s = _state.value
        if (!s.running) return emptyList()
        // The device you are standing by (from the device map) comes first, then those this phone can feel nearby.
        val byYou = s.you?.nearest
        return s.peers.filter { it.id in s.alive }.map { p ->
            val band = s.bleBands[p.id]
            DeviceFling.Target(p.id, label(p), p.profile.kind.key, p.id == byYou || band == MeshBleCodec.Band.Touching || band == MeshBleCodec.Band.Near)
        }.sortedWith(compareByDescending<DeviceFling.Target> { it.id == byYou }.thenByDescending { it.near })
    }

    private suspend fun fling(targetId: String, what: String, block: (MeshNode) -> Unit): String? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val n = node ?: return@withContext "Octopus Mesh is off"
        val name = peerName(targetId)
        try {
            block(n); log("sent $what to $name")
            _state.update { it.copy(flows = it.flows + Flow(it.selfId, targetId, System.currentTimeMillis(), true)) }
            null
        } catch (e: Exception) { log("could not send $what to $name: ${e.message}"); e.message ?: "it did not answer" }
    }

    override suspend fun buddy(targetId: String, args: Map<String, String>): String? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val n = node ?: throw IllegalStateException("Octopus Mesh is off")
        n.command(targetId, Cmd.BUDDY, args, 2_500); null
    }

    private fun toWeb(targetId: String, json: String): String? =
        if (web()?.send(targetId.removePrefix(WEB), json) == true) null else "that screen has closed its page"

    override suspend fun app(targetId: String, pkg: String, label: String) = if (targetId.startsWith(WEB)) toWeb(targetId, WebNodes.app(pkg, label, Build.MODEL)) else fling(targetId, label) { it.command(targetId, Cmd.FLING_APP, mapOf("pkg" to pkg, "label" to label)) }

    override suspend fun text(targetId: String, text: String) = if (targetId.startsWith(WEB)) toWeb(targetId,
        Fling.link(text)?.let { WebNodes.link(it, Build.MODEL) } ?: WebNodes.text(text, Build.MODEL)) else fling(targetId, "a link") { it.command(targetId, Cmd.FLING_TEXT, mapOf("text" to text.take(4_000))) }

    override suspend fun file(targetId: String, name: String, mime: String, bytes: ByteArray, progress: (Float) -> Unit) = if (targetId.startsWith(WEB)) {
        val w = web(); val safe = Fling.safeName(name)
        if (w == null) "that screen has closed its page" else toWeb(targetId, WebNodes.file(w.keep(safe, mime, bytes), safe, mime, bytes.size, Build.MODEL)).also { progress(1f) }
    } else fling(targetId, Fling.safeName(name)) { n ->
        val frames = Fling.frames(java.util.UUID.randomUUID().toString(), name, mime, bytes)
        frames.forEachIndexed { i, (cmd, args) -> n.command(targetId, cmd, args, timeoutMs = 15_000); progress((i + 1f) / frames.size) }
    }

    override suspend fun frame(targetId: String, jpeg: ByteArray, taken: Long, progress: (Float) -> Unit): String? = if (targetId.startsWith(WEB)) "a browser has no frame" else fling(targetId, "a picture for its frame") { n ->
        val frames = Fling.frames(java.util.UUID.randomUUID().toString(), "picture.jpg", "image/jpeg", jpeg, mapOf("to" to "frame", "taken" to taken.toString()))
        var reply = emptyMap<String, String>(); frames.forEachIndexed { i, (cmd, args) -> reply = n.command(targetId, cmd, args, timeoutMs = 15_000); progress((i + 1f) / frames.size) }
        // An older version there doesn't know the frame and kept it as a file.
        if (reply["frame"] != "1") throw IllegalStateException("that phone needs the newest Ultimate, so it went to its Downloads")
    }

    fun startBluetooth(): Boolean = ble?.start() ?: false

    /** Turns another device's flashlight on or off, or has it say [text] out loud. That device shows a notice either way. */
    fun torch(peerId: String, on: Boolean) = scope.launch {
        _state.update { it.copy(torchTapped = it.torchTapped + (peerId to (on to System.currentTimeMillis()))) }
        val r = runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { node?.command(peerId, Cmd.TORCH, mapOf("on" to if (on) "1" else "0")) ?: throw IllegalStateException("Octopus Mesh is off") } }
        r.onFailure { e -> _state.update { it.copy(torchTapped = it.torchTapped - peerId) }; fail(peerId, if (on) "turn on the flashlight on" else "turn off the flashlight on", e) }
        log(r.fold({ "${peerName(peerId)}: flashlight ${if (on) "on" else "off"}" }, { "${peerName(peerId)}: ${it.message}" }))
    }

    /** Rings [peerId] loudly to find it, or stops it ringing. It stops by itself after 30 seconds. */
    fun ring(peerId: String, on: Boolean) = scope.launch {
        _state.update { it.copy(ringing = if (on) it.ringing + peerId else it.ringing - peerId) }
        val r = runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { node?.command(peerId, if (on) Cmd.RING else Cmd.RING_STOP) ?: throw IllegalStateException("Octopus Mesh is off") } }
        r.onFailure { e -> _state.update { it.copy(ringing = it.ringing - peerId) }; fail(peerId, "ring", e) }
        if (on && r.isSuccess) { delay(30_000); _state.update { it.copy(ringing = it.ringing - peerId) } }
    }

    /**
     * Starts [peerId]'s camera if its owner allowed this phone there ("Can start this camera"), then watches it. Otherwise asks: a
     * notification there opens the camera screen.
     */
    fun askCamera(peerId: String) = scope.launch {
        val started = runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { signedCamera(peerId, Cmd.CAM_START) } }
        val st = started.getOrNull()?.get("state")
        if (st == "on" || st == "starting") {
            notice(if (st == "on") "${peerName(peerId)}'s camera is already on." else "Starting ${peerName(peerId)}'s camera…")
            _state.update { it.copy(camNotes = it.camNotes - peerId, camOff = it.camOff - peerId) }
            // The camera takes a few seconds to open; watch once it says it is on (or after 12 s, and let the viewer say why).
            val until = System.currentTimeMillis() + 12_000
            while (System.currentTimeMillis() < until && _state.value.peers.firstOrNull { it.id == peerId }?.profile?.camOn != true) delay(500)
            viewCamera(peerId)
            return@launch
        }
        if (st == "asked") {
            _state.update { it.copy(asked = it.asked + (peerId to System.currentTimeMillis()), camNotes = it.camNotes - peerId) }
            started.getOrNull()?.get("why")?.let { camNote(peerId, it) }
            notice("Asked ${peerName(peerId)}: tap the notification there.")
            return@launch
        }
        // Not allowed to start it (or an older version there): ask instead, and say how to skip asking next time.
        val canAllow = started.exceptionOrNull()?.message?.contains("Can start this camera") == true
        val r = runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { node?.command(peerId, Cmd.CAM_ASK) ?: throw IllegalStateException("Octopus Mesh is off") } }
        val text = r.fold({ if (it["state"] == "on") "${peerName(peerId)}'s camera is already on." else "Asked ${peerName(peerId)}: tap the notification there, then Start camera." },
            { MeshWords.error("ask ${peerName(peerId)}", it.message, peerName(peerId)) })
        if (r.isSuccess) _state.update { it.copy(asked = it.asked + (peerId to System.currentTimeMillis()), camNotes = it.camNotes - peerId) }
        else camNote(peerId, text)
        if (r.isSuccess && canAllow) camNote(peerId, "To start it from here next time without asking, turn on \"Can start this camera\" for this phone in that phone's Camera settings.")
        notice(text)
    }

    /** Sends [text] (your clipboard) to [peerId], where it can be copied. */
    internal fun sampleScene(id: String) = node?.command(id, SceneLink.POLL, emptyMap(), 1200L).orEmpty()

    fun sendClip(peerId: String, text: String) = scope.launch {
        val err = text(peerId, text)
        notice(err?.let { MeshWords.error("send your clipboard to ${peerName(peerId)}", it, peerName(peerId)) } ?: "Sent your clipboard to ${peerName(peerId)}.")
    }

    fun say(peerId: String, text: String) = scope.launch {
        val r = runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { node?.command(peerId, Cmd.SAY, mapOf("text" to text.take(Cmd.SAY_MAX))) } }
        r.onFailure { fail(peerId, "speak on", it) }
        log(r.fold({ "${peerName(peerId)} said it" }, { "${peerName(peerId)}: ${it.message}" }))
    }

    private fun signedCamera(peerId: String, cmd: String, args: Map<String, String> = emptyMap()): Map<String, String> {
        val n = node ?: throw IllegalStateException("Octopus Mesh is off")
        return n.command(peerId, cmd, ViewerAuth.sign(ViewerKeys.signer(), peerId, cmd, args, Build.MODEL, System.currentTimeMillis()), 5_000)
    }

    /** Sets [peerId]'s camera to Low, Standard or High while it runs (you must be one of its approved viewers). */
    fun setCamQuality(peerId: String, q: app.ultimate.mesh.home.CameraQuality) = scope.launch {
        val before = _state.value.camQuality[peerId]
        _state.update { it.copy(camQuality = it.camQuality + (peerId to q)) }
        runCatching { signedCamera(peerId, Cmd.CAM_QUALITY, mapOf("q" to q.name)) }.onFailure { e ->
            _state.update { it.copy(camQuality = if (before == null) it.camQuality - peerId else it.camQuality + (peerId to before)) }
            fail(peerId, "change the quality on", e)
        }
    }

    /** Stops [peerId]'s camera from here. */
    fun stopRemoteCamera(peerId: String) = scope.launch {
        runCatching { signedCamera(peerId, Cmd.CAM_STOP) }
            .onSuccess { stopViewingCamera(peerId); notice("Stopped ${peerName(peerId)}'s camera.") }
            .onFailure { fail(peerId, "stop the camera on", it) }
    }

    /** Asks [peerId] for a Bluetooth signal to feel movement by, or to stop it. */
    internal suspend fun stir(peerId: String, args: Map<String, String>): Map<String, String> = kotlinx.coroutines.withContext(Dispatchers.IO) { (node ?: throw IllegalStateException("Octopus Mesh is off")).command(peerId, Cmd.STIR, args, 4_000) }

    /** One piece of what is said, to [peerId]. Throws with the reason when it didn't arrive. */
    internal suspend fun talk(peerId: String, args: Map<String, String>): Map<String, String> = kotlinx.coroutines.withContext(Dispatchers.IO) { (node ?: throw IllegalStateException("Octopus Mesh is off")).command(peerId, Cmd.TALK, args, 6_000) }

    fun ping(peerId: String) = scope.launch {
        try { node?.command(peerId, Cmd.PING); log("pinged ${peerName(peerId)}") } catch (e: Exception) { log("ping failed: ${e.message}") }
    }

    private fun peerName(id: String) = label(id, node?.peers()?.firstOrNull { it.id == id }?.name ?: id)

    /** What to call device [id] (model [model]) everywhere: your name for it, else "Galaxy Z Flip6" rather than "SM-F741U". */
    fun label(id: String, model: String): String = DeviceNames.label(_state.value.nicknames[id], model)
    fun label(p: MeshNode.Peer): String = label(p.id, p.name)

    /** Names device [id]; a blank name goes back to the model name. */
    fun setNickname(id: String, name: String) {
        val clean = DeviceNames.clean(name)
        _state.update { it.copy(nicknames = if (clean == null) it.nicknames - id else it.nicknames + (id to clean)) }
        store.nicknames = DeviceNames.encode(_state.value.nicknames)
    }

    private fun camNote(peerId: String, text: String?) = _state.update { it.copy(camNotes = if (text == null) it.camNotes - peerId else it.camNotes + (peerId to text)) }

    /** Switches the camera of [peerId] between back and front (an approved viewer only, like watching). */
    fun flipCamera(peerId: String) = scope.launch {
        val r = runCatching { signedCamera(peerId, Cmd.CAM_FLIP) }
        r.onFailure { e -> fail(peerId, "flip the camera on", if (e.message?.contains("not lending") == true) IllegalStateException("unknown command") else e) }
        log(r.fold({ "${peerName(peerId)}: switched lens" }, { "${peerName(peerId)}: ${it.message}" }))
    }

    // ---- watching another device's camera ----

    private val viewJobs = HashMap<String, Job>()
    fun camId(peerId: String) = "mesh-" + peerId.filter { it.isLetterOrDigit() }.take(12)

    private sealed interface Watch {
        /** The session ended or failed; try again after a pause. [ranMs] is how long it worked, so a long good run resets the backoff. */
        data class Retry(val ranMs: Long) : Watch
        /** The camera's owner said no (not approved yet, removed, camera off): retrying cannot help. */
        data class Fatal(val why: String) : Watch
        /** Still pictures have been working for a while on a camera that can do live video: go back and try live again (quietly). */
        data object Upgrade : Watch
    }

    /** A refusal from the camera that waiting will not fix, in words fit to show; null for anything else (a dropped connection, a timeout). */
    private fun fatalReason(e: Exception): String? = e.message?.takeIf { ViewerGate.isFinal(it) }

    /**
     * Shows the camera of [peerId] (a device whose owner has armed it and approved this phone) on this phone, in the camera window and on the
     * Cameras page. Every request is signed with this phone's own key. If contact is lost it tries again with bounded backoff until the owner
     * stops watching; a refusal from the camera (not approved, removed, off) stops it with the reason.
     */
    fun viewCamera(peerId: String) {
        if (node == null) return
        if (viewJobs[peerId]?.isActive == true) return
        val server = (app as? UltimateApp)?.sendServer ?: return
        val name = peerName(peerId); val id = camId(peerId)
        _state.update { it.copy(viewing = it.viewing + peerId, camOff = it.camOff - peerId) }
        viewJobs[peerId] = scope.launch {
            var attempt = 0
            var quiet = false
            val backoff = Backoff()
            try {
                while (isActive) {
                    val n = node ?: break
                    val result = watchOnce(n, peerId, name, id, server, quiet)
                    quiet = result is Watch.Upgrade
                    when (val r = result) {
                        is Watch.Fatal -> {
                            // Said on the device's own card, once; the old banner said the same thing again in the third person.
                            if (ViewerGate.isOff(r.why)) _state.update { it.copy(camOff = it.camOff + peerId, camNotes = it.camNotes - peerId) } else camNote(peerId, r.why)
                            break
                        }
                        Watch.Upgrade -> delay(500)
                        is Watch.Retry -> {
                            attempt = if (r.ranMs > 15_000) 1 else attempt + 1
                            if (attempt == 1) camNote(peerId, "Lost contact; trying again.")
                            delay(backoff.delayMs(attempt))
                        }
                    }
                }
            } finally {
                server.camStop(id)
                _state.update { it.copy(viewing = it.viewing - peerId) }
            }
        }
    }

    private suspend fun watchOnce(n: MeshNode, peerId: String, name: String, id: String, server: app.ultimate.send.SendServer, quiet: Boolean = false): Watch {
        val started = System.currentTimeMillis()
        val canGoLive = _state.value.peers.firstOrNull { it.id == peerId }?.profile?.rtc == true
        val signer = ViewerKeys.signer()
        fun send(cmd: String, args: Map<String, String> = emptyMap(), timeoutMs: Long = 5_000) =
            n.command(peerId, cmd, ViewerAuth.sign(signer, peerId, cmd, args, Build.MODEL, System.currentTimeMillis()), timeoutMs)
        val asm = CamFrames.Assembler(); var have = -1; var misses = 0
        // Live video and sound first, if that device can do it; still pictures if it can't, or if the call won't connect.
        if (canGoLive) {
            val live = LiveViewer(app, { cmd, args -> send(cmd, args) }, peerId, NetworkPolicy.toWatch(n.peers().firstOrNull { it.id == peerId }?.host)) { server.camPut(id, "$name · live", it); seen(peerId) }
            val connected = try { live.start(); true } catch (e: kotlinx.coroutines.CancellationException) { live.stop(); throw e
            } catch (e: Exception) {
                live.stop()
                fatalReason(e)?.let { return Watch.Fatal(it) }
                if (!quiet) log("live video from $name did not connect (${e.message ?: "no reason given"}); trying pictures"); false
            }
            if (connected) {
                try { while (kotlinx.coroutines.currentCoroutineContext().isActive && live.alive()) delay(1_000) } finally { live.stop() }
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) return Watch.Retry(0)
                log("live video from $name stopped; trying pictures")
            }
        }
        val stillsSince = System.currentTimeMillis()
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            // A brief drop of the live call must not leave this viewer on pictures for good: after a while on pictures, try live again.
            if (canGoLive && System.currentTimeMillis() - stillsSince > STILLS_BEFORE_LIVE_RETRY_MS) return Watch.Upgrade
            try {
                var part = 0; var seq = -1; var pause = 80L
                while (true) {
                    val r = send(Cmd.CAM_FRAME, mapOf("have" to have.toString(), "part" to part.toString(), "seq" to seq.toString()))
                    misses = 0
                    when (val st = asm.accept(r)) {
                        is CamFrames.Step.More -> { part = st.next; seq = st.seq; continue }
                        is CamFrames.Step.Done -> { server.camPut(id, "$name · camera", st.jpeg); seen(peerId); have = st.seq; pause = 60L }
                        CamFrames.Step.Same -> pause = 150L
                        CamFrames.Step.None -> pause = 400L
                        CamFrames.Step.Gone -> pause = 30L
                    }
                    delay(pause); break
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                fatalReason(e)?.let { return Watch.Fatal(it) }
                if (++misses >= 6) return Watch.Retry(System.currentTimeMillis() - started)
                delay(700)
            }
        }
        return Watch.Retry(0)
    }

    fun stopViewingCamera(peerId: String) { viewJobs.remove(peerId)?.cancel() }

    /** A picture came from [peerId]: whatever its card said about trouble or the camera being off no longer holds. */
    private fun seen(peerId: String) {
        val s = _state.value
        if (peerId in s.camNotes || peerId in s.camOff || peerId in s.asked) _state.update { it.copy(camNotes = it.camNotes - peerId, camOff = it.camOff - peerId, asked = it.asked - peerId) }
    }

    // ---- remote recording ----

    fun recordOn(peerId: String) {
        val n = node ?: return
        remoteJob?.cancel()
        val name = peerName(peerId)
        _state.update { it.copy(remote = RemoteRecording(peerId, name)) }
        remoteJob = scope.launch {
            try {
                try { n.command(peerId, Cmd.REC_START, mapOf("rate" to "50")) }
                catch (e: Exception) {
                    // Already recording (for this phone, from a moment ago): follow that recording instead of failing.
                    if (e.message?.contains("already recording") != true) throw e
                    log("$name was already recording; following it")
                }
                setRemote { it.copy(phase = RemoteRecording.Phase.Recording) }
                log("recording motion on $name")
                while (isActive && _state.value.remote?.phase == RemoteRecording.Phase.Recording) {
                    delay(1_500)
                    runCatching { n.command(peerId, Cmd.REC_STATUS) }.onSuccess { r -> applyStatus(r) }
                        .onFailure { setRemote { s -> s.copy(error = "lost contact with $name; it keeps recording and you can reconnect") } }
                }
            } catch (e: Exception) { setRemote { it.copy(phase = RemoteRecording.Phase.Failed, error = e.message) } }
        }
    }

    private fun applyStatus(r: Map<String, String>) = setRemote { s ->
        s.copy(error = null, rows = r["rows"]?.toIntOrNull() ?: s.rows, ms = r["ms"]?.toLongOrNull() ?: s.ms, reps = r["reps"]?.toIntOrNull() ?: s.reps,
            activeSeconds = r["active"]?.toDoubleOrNull() ?: s.activeSeconds, rms = r["rms"]?.toDoubleOrNull() ?: s.rms,
            sets = (r["setsDetail"] ?: "").split(';').filter { it.isNotBlank() }.mapNotNull { d ->
                val x = d.split(':'); runCatching { RepCounter.EffortSet(x[0].toDouble(), x[1].toDouble(), x[2].toInt(), x[3].toDouble(), x[4].toDouble()) }.getOrNull()
            })
    }

    private fun setRemote(f: (RemoteRecording) -> RemoteRecording) = _state.update { s -> s.remote?.let { s.copy(remote = f(it)) } ?: s }

    /** Stops the recording on the other device, then pulls the whole recording across in small pieces. */
    fun stopRemoteRecording() {
        val n = node ?: return; val r = _state.value.remote ?: return
        remoteJob?.cancel()
        setRemote { it.copy(phase = RemoteRecording.Phase.Stopping) }
        remoteJob = scope.launch {
            try {
                applyStatus(n.command(r.peerId, Cmd.REC_STOP))
                val total = _state.value.remote?.rows ?: 0
                val copy = MotionLog()
                setRemote { it.copy(phase = RemoteRecording.Phase.Fetching, total = total, fetched = 0) }
                var from = 0
                while (from < total && isActive) {
                    val chunk = n.command(r.peerId, Cmd.REC_FETCH, mapOf("from" to from.toString()), timeoutMs = 8_000)
                    val got = MotionLog.decodeInto(copy, chunk["data"] ?: break)
                    if (got <= 0) break
                    from += got
                    setRemote { it.copy(fetched = from) }
                }
                lastFetched = copy
                val kept = runCatching { MovementStore(app).importMotion(copy, r.peerName) != null }.getOrDefault(false)
                setRemote { it.copy(phase = RemoteRecording.Phase.Done, keptInMovement = kept) }
                log("received ${copy.rows} rows from ${r.peerName}")
            } catch (e: Exception) { setRemote { it.copy(phase = RemoteRecording.Phase.Failed, error = "could not finish: ${e.message}") } }
        }
    }

    fun dismissRemote() { remoteJob?.cancel(); lastFetched = null; _state.update { it.copy(remote = null) } }

    @Volatile private var lastFetched: MotionLog? = null

    /** Saves the pulled recording as CSV in Downloads/Ultimate; returns the file name or null. */
    fun saveRecordingCsv(): String? {
        val log = lastFetched ?: return null
        val name = "motion-${_state.value.remote?.peerName?.filter { it.isLetterOrDigit() } ?: "device"}-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())}.csv"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, "text/csv"); put(MediaStore.Downloads.RELATIVE_PATH, "Download/Ultimate")
        }
        return runCatching {
            app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!.also { u -> app.contentResolver.openOutputStream(u)!!.use { it.write(log.csv().toByteArray()) } }
            name
        }.getOrNull()
    }

    // ---- distance by sound ----

    /** Measures the distance to [peerId] [runs] times and reports the median and how much the runs disagreed. */
    /** One distance between this phone and [peerId]: the median of [runs] sound measurements, or why it failed. */
    sealed interface Ranged {
        data class Ok(val metres: Double, val spread: Double, val runs: Int, val confidence: PeerRange.Confidence, val note: String) : Ranged
        data class Failed(val why: String) : Ranged
    }

    private val rangeLock = kotlinx.coroutines.sync.Mutex()

    /** Measures by sound to [peerId] (blocking the caller for a few seconds per run). One measurement at a time per phone. */
    suspend fun rangeTo(peerId: String, runs: Int = 3, progress: (Int) -> Unit = {}): Ranged = rangeLock.withLock {
        val n = node ?: return@withLock Ranged.Failed("Octopus Mesh is off")
        val name = peerName(peerId)
        val results = mutableListOf<PeerRange.Result>()
        var lastFail: String? = null
        for (i in 1..runs) {
            progress(i)
            try {
                n.command(peerId, Cmd.RANGE_ARM, timeoutMs = 4_000)
                val mine = ranger.run(PeerRange.Role.Caller)
                if (mine is PeerRanger.Outcome.Failed) { lastFail = "this phone: ${mine.why}"; if (i == 1) break else continue }
                val side = (mine as PeerRanger.Outcome.Done).side
                var theirs: Map<String, String>? = null
                for (attempt in 0 until 10) {
                    val r = n.command(peerId, Cmd.RANGE_RESULT)
                    if (r["state"] == "pending") { delay(400); continue }
                    theirs = r; break
                }
                if (theirs == null) { lastFail = "$name did not report in time"; continue }
                if (theirs["state"] != "done") { lastFail = "$name: ${theirs["why"] ?: "no result"}"; continue }
                val other = MeshHost.decodeSide(theirs) ?: run { lastFail = "$name sent an unreadable result"; null } ?: continue
                val r = PeerRange.distance(side, other)
                if (r.confidence == PeerRange.Confidence.None) lastFail = r.note else results += r
            } catch (e: Exception) { lastFail = e.message; if (i == 1) break }
            delay(500)
        }
        val usable = results.map { it.metres }.sorted()
        if (usable.isEmpty()) return@withLock Ranged.Failed(lastFail ?: "no measurement")
        val median = usable[usable.size / 2]
        val spread = usable.last() - usable.first()
        val conf = if (results.all { r -> r.confidence == PeerRange.Confidence.Good } && spread < 0.10) PeerRange.Confidence.Good else PeerRange.Confidence.Doubtful
        Ranged.Ok(median, spread, usable.size, conf,
            if (usable.size < runs) "${usable.size} of $runs runs worked" else if (spread >= 0.10) "the runs disagreed by ${(spread * 100).toInt()} cm: a reflective room, or something in the way" else "the runs agree")
    }

    fun measureDistance(peerId: String, runs: Int = 3) {
        if (node == null || _state.value.range is RangeState.Measuring) return
        val name = peerName(peerId)
        rangeRecord = scope.launch {
            val r = rangeTo(peerId, runs) { i -> _state.update { it.copy(range = RangeState.Measuring(name, i, runs)) } }
            _state.update { it.copy(range = when (r) {
                is Ranged.Failed -> RangeState.Failed(name, r.why)
                is Ranged.Ok -> RangeState.Result(name, r.metres, r.spread, r.runs, r.confidence, r.note)
            }, distances = if (r is Ranged.Ok) it.distances + (peerId to (r.metres to System.currentTimeMillis())) else it.distances) }
        }
    }

    // ---- the map of all the owner's devices ----

    private var houseJob: Job? = null

    /**
     * Measures every pair among this phone and the connected devices that lend themselves, one pair at a time (two chirps
     * at once would confuse each other), then solves the map. Pairs that do not involve this phone are measured by one of
     * the two devices, asked over the mesh.
     */
    fun mapHouse() {
        val n = node ?: return
        if (_state.value.house is HouseState.Measuring) return
        houseJob = scope.launch {
            val me = n.id
            val peers = n.peers().filter { n.alive(it) }
            val names = mapOf(me to "${Build.MODEL} (this phone)") + peers.associate { it.id to it.name }
            val ids = listOf(me) + peers.map { it.id }
            val pairs = ids.flatMapIndexed { i, a -> ids.drop(i + 1).map { b -> a to b } }
            val measured = ArrayList<HouseLayout.Measure>(); val failed = ArrayList<String>()
            pairs.forEachIndexed { k, (a, b) ->
                _state.update { it.copy(house = HouseState.Measuring(names.getValue(a), names.getValue(b), k, pairs.size)) }
                val r: Ranged = try {
                    if (a == me) rangeTo(b, runs = 2) else {
                        n.command(a, Cmd.RANGE_PAIR, mapOf("to" to b), timeoutMs = 4_000)
                        var res: Map<String, String>? = null
                        for (t in 0 until 60) { delay(500); val q = n.command(a, Cmd.RANGE_PAIR_RESULT); if (q["state"] != "pending") { res = q; break } }
                        when (res?.get("state")) {
                            "done" -> Ranged.Ok(res.getValue("metres").toDouble(), 0.0, 2, if (res["good"] == "1") PeerRange.Confidence.Good else PeerRange.Confidence.Doubtful, "")
                            null -> Ranged.Failed("no answer in time")
                            else -> Ranged.Failed(res["why"] ?: "no result")
                        }
                    }
                } catch (e: Exception) { Ranged.Failed(e.message ?: "failed") }
                when (r) {
                    is Ranged.Ok -> measured += HouseLayout.Measure(a, b, r.metres, if (r.confidence == PeerRange.Confidence.Good) 1.0 else 0.35)
                    is Ranged.Failed -> failed += "${names.getValue(a)} ↔ ${names.getValue(b)}: ${r.why}"
                }
                delay(300)
            }
            store.house = HouseStore.encode(names, measured)
            val result = HouseLayout.solve(ids, measured)
            _state.update { it.copy(house = HouseState.Done(result, names, measured, failed, System.currentTimeMillis())) }
            log("device map: ${measured.size} of ${pairs.size} distances measured")
            senses()?.publish(Signal("mesh", "house_mapped", "Mapped ${ids.size} devices", mapOf("devices" to ids.size.toString())))
        }
    }

    private var youJob: Job? = null
    private var lastNearest: String? = null

    /** Keeps placing you on the map every few seconds while [on] (the map card is showing and tracking is switched on). */
    fun trackYou(on: Boolean) { uiTracking = on; ensureYou() }

    /** Keeps tracking for a while without the map card open: the headset view asks every two seconds while it is open. */
    fun keepYouFor(ms: Long) { leaseUntil = System.currentTimeMillis() + ms; ensureYou() }

    @Volatile private var uiTracking = false
    @Volatile private var leaseUntil = 0L
    private fun wantYou() = uiTracking || System.currentTimeMillis() < leaseUntil

    @Synchronized private fun ensureYou() {
        if (!wantYou()) { youJob?.cancel(); youJob = null; _state.update { it.copy(you = null, youNote = null) }; return }
        if (youJob?.isActive == true) return
        youJob = scope.launch {
            while (isActive && wantYou()) {
                val n = node
                val map = ((_state.value.house as? HouseState.Done)?.result as? HouseLayout.Result.Map)?.at
                if (n == null || map == null) { _state.update { it.copy(you = null, youNote = "Map your devices first.") }; delay(3_000); continue }
                fun parse(id: String, r: Map<String, String>): WhereAmI.Heard? {
                    val dbm = r["dbm"]?.toDoubleOrNull() ?: return null
                    return WhereAmI.Heard(id, dbm, r["touch"]?.toDoubleOrNull() ?: -45.0, r["arm"]?.toDoubleOrNull() ?: -70.0, r["age"]?.toLongOrNull() ?: 0)
                }
                val deaf = ArrayList<String>()
                val heard = ArrayList<WhereAmI.Heard>()
                val mine = host.heard()
                parse(n.id, mine)?.let { heard += it } ?: deaf.add(if (mine["running"] == "1") "this phone (not hearing the watch)" else "this phone (Spatial sensing is off)")
                for (p in n.peers().filter { it.id in map && n.alive(it) }) {
                    val r = runCatching { n.command(p.id, Cmd.WATCH_HEARD, timeoutMs = 2_000) }.getOrNull()
                    parse(p.id, r ?: emptyMap())?.let { heard += it } ?: deaf.add(p.name + if (r?.get("running") == "0") " (Spatial sensing is off)" else "")
                }
                val est = WhereAmI.estimate(map, heard)
                // Rules can react to which device you walk up to ("When I'm near the S21…"): once per change, and only
                // when the estimate is sure, so standing between two phones does not flicker back and forth.
                if (est.sure && est.nearest != null && est.nearest != lastNearest) {
                    lastNearest = est.nearest
                    val name = if (est.nearest == n.id) Build.MODEL else peerName(est.nearest)
                    senses()?.publish(Signal("mesh", "you_near", "You're by the $name", mapOf("device" to name)))
                }
                _state.update { it.copy(you = est, youNote = if (deaf.isEmpty()) null else "Not hearing your watch: " + deaf.joinToString()) }
                delay(2_500)
            }
            if (!wantYou()) _state.update { it.copy(you = null, youNote = null) }
        }
    }

    /** The other device you are surely standing at right now, for the wand; null for this phone, or when it can't tell. */
    fun standingAt(): String? = _state.value.you?.takeIf { it.sure }?.nearest?.takeIf { it != node?.id }

    /** Casts a spell at another of your phones; [done] says whether it took it. */
    fun wand(peerId: String, action: String, done: (Boolean) -> Unit) = scope.launch {
        done(runCatching { kotlinx.coroutines.withContext(Dispatchers.IO) { node?.command(peerId, Cmd.WAND, mapOf("do" to action), timeoutMs = 1_500) } }.getOrNull()?.get("ok") == "1")
    }

    /** What a helping phone saw after [since], for Room tracking. Throws when it doesn't help. Not on the screen's thread. */
    fun eyes(peerId: String, since: Long): Map<String, String> = checkNotNull(node) { "Octopus Mesh is off" }.command(peerId, Cmd.EYES, mapOf("since" to "$since"), timeoutMs = 1_500)

    /** The last map, solved again from the distances kept from last time (shown before measuring anew). */
    fun loadHouse() {
        if (_state.value.house !is HouseState.Idle) return
        val (names, measured) = HouseStore.decode(store.house) ?: return
        if (measured.isEmpty()) return
        _state.update { it.copy(house = HouseState.Done(HouseLayout.solve(names.keys.toList(), measured), names, measured, emptyList(), 0L)) }
    }

    fun clearRange() = _state.update { it.copy(range = RangeState.Idle) }

    /** Sends [count] primes tasks through the mesh; each routes itself. */
    fun run(nValue: Int, count: Int = 1) {
        val n = node ?: return
        repeat(count) {
            scope.launch {
                _state.update { it.copy(busy = it.busy + 1) }
                try {
                    val o = n.submit(nValue)
                    _state.update { it.copy(flows = it.flows + Flow(n.id, o.executor, System.currentTimeMillis(), true)) }
                    val where = if (o.executor == n.id) "here (reflex)" else n.peers().firstOrNull { it.id == o.executor }?.name ?: o.executor
                    log("primes<$nValue = ${o.value} on $where in ${o.totalMs} ms" + if (o.attempts > 1) " after ${o.attempts - 1} failover(s)" else "")
                } catch (e: Exception) { log("task failed: ${e.message}") }
                finally { _state.update { it.copy(busy = it.busy - 1) } }
            }
        }
    }

    /** The owner turned the mesh off (its screen or notification). The camera has nothing to serve on without it, so it stops too, instead of quietly starting the mesh again. */
    fun stop() { CameraNode.get(app).onMeshStoppedByOwner(); teardown() }

    /** Closes every socket and forgets every peer. Also used by the camera between link attempts, which must not turn the camera off. */
    fun teardown() {
        startJob?.cancel()
        jobs.forEach { it.cancel() }; jobs = emptyList()
        remoteJob?.cancel(); rangeRecord?.cancel()
        host.stopRecording()
        runCatching { nsd?.stop() }; nsd = null
        runCatching { ble?.stop() }; ble = null
        runCatching { udp?.close() }; udp = null
        runCatching { lock?.release() }; lock = null
        node?.stop(); node = null; key = null
        store.wasOn = false
        runCatching { app.stopService(Intent(app, MeshService::class.java)) }
        _state.update { State(lends = store.lends, accepts = store.accepts, log = it.log, known = roster.known, code = store.loadCode()) }
        log("mesh off: sockets closed, peers forgotten")
    }

    companion object {
        const val PORT = 47801
        /** Fling target ids for screens that joined through the browser. */
        const val WEB = "web:"
        const val BEACON_PORT = 47800
        private const val STILLS_BEFORE_LIVE_RETRY_MS = 30_000L
        private const val ALERTS = "mesh-devices"
        @Volatile private var instance: MeshManager? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: MeshManager(context.applicationContext).also { instance = it } }
    }
}
