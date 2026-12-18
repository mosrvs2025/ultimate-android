package app.ultimate.mesh

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import app.ultimate.mesh.home.CarNet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.Inet4Address

/**
 * The car network on this phone: either it makes one (Android's local-only hotspot: no internet, only your phones) or it joins one
 * another phone made. While joined, the mesh talks to the other phones over that network only for addresses on it; everything else
 * (the internet over mobile data) carries on as before. Both stop when you tap Stop or leave Octopus Mesh's car network.
 */
class CarNetwork private constructor(private val app: Context) {
    sealed interface State {
        data object Off : State
        data object Starting : State
        data class Hosting(val join: CarNet.Join) : State
        data class Joining(val ssid: String) : State
        data class Joined(val ssid: String, val host: String?) : State
        data class Failed(val why: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state
    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile var network: Network? = null; private set
    @Volatile private var ourAddress: String? = null
    private val main = Handler(Looper.getMainLooper())
    private val cm get() = app.getSystemService(ConnectivityManager::class.java)

    /** Makes a car network here. Needs "Nearby devices" (Android 13+) or location (older), which the screen asks for first. */
    fun host() {
        stop()
        if (app.checkSelfPermission(carNetPermission()) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            _state.value = State.Failed(if (Build.VERSION.SDK_INT >= 33) "Allow Nearby devices for Ultimate+ first." else "Allow location for Ultimate+ first (Android needs it to make a network).")
            return
        }
        _state.value = State.Starting
        val wm = app.getSystemService(WifiManager::class.java)
        runCatching {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(r: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = r
                    val join = if (Build.VERSION.SDK_INT >= 30) r.softApConfiguration.let { c ->
                        @Suppress("DEPRECATION") val name = if (Build.VERSION.SDK_INT >= 33) c.wifiSsid?.toString() else c.ssid
                        CarNet.Join(name.orEmpty().trim('"'), c.passphrase.orEmpty())
                    }
                    else @Suppress("DEPRECATION") r.wifiConfiguration?.let { CarNet.Join(it.SSID.orEmpty().trim('"'), it.preSharedKey.orEmpty().trim('"')) } ?: CarNet.Join("", "")
                    _state.value = if (join.ssid.isBlank() || join.pass.length < 8) State.Failed("Android made the network but didn't say its name and password.").also { r.close(); reservation = null } else State.Hosting(join)
                }
                override fun onStopped() { reservation = null; if (_state.value is State.Hosting) _state.value = State.Off }
                override fun onFailed(reason: Int) {
                    reservation = null
                    _state.value = State.Failed(when (reason) {
                        ERROR_TETHERING_DISALLOWED -> "This phone doesn't allow making a network (a work profile or carrier setting)."
                        ERROR_INCOMPATIBLE_MODE -> "Turn off this phone's own Wi-Fi hotspot first, then try again."
                        else -> "Android couldn't make the network right now. Check Wi-Fi is on and try again."
                    })
                }
            }, main)
        }.onFailure { e -> _state.value = State.Failed(if (e is SecurityException) "Allow Nearby devices for Ultimate+ first." else "Android couldn't make the network: ${e.message ?: e.javaClass.simpleName}") }
    }

    /** Joins the car network another phone made. Android shows its own "Connect to device" prompt the first time. */
    fun join(j: CarNet.Join) {
        stop()
        _state.value = State.Joining(j.ssid)
        val spec = WifiNetworkSpecifier.Builder().setSsid(j.ssid).setWpa2Passphrase(j.pass).build()
        val req = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) {
                network = n
                val lp = cm.getLinkProperties(n)
                ourAddress = lp?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress
                val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress
                val dhcp = if (Build.VERSION.SDK_INT >= 30) lp?.dhcpServerAddress?.hostAddress else null
                val host = CarNet.hostOf(gw, dhcp)
                _state.value = State.Joined(j.ssid, host)
                MeshManager.get(app).useCarNetwork(this@CarNetwork, host)
            }
            override fun onLost(n: Network) { if (network == n) { network = null; ourAddress = null; _state.value = State.Failed("Lost the car network. Is the other phone still making it?"); MeshManager.get(app).useCarNetwork(null, null) } }
            override fun onUnavailable() { _state.value = State.Failed("Couldn't join ${j.ssid}. Check the other phone is still making it and close by.") }
        }
        callback = cb
        runCatching { cm.requestNetwork(req, cb, main, 60_000) }.onFailure { e -> callback = null; _state.value = State.Failed("Couldn't join: ${e.message ?: e.javaClass.simpleName}") }
    }

    /** Sends a mesh socket to [host] over the car network when that address is on it. */
    fun bind(socket: java.net.Socket, host: String) {
        val n = network ?: return
        if (CarNet.sameSubnet(host, ourAddress)) runCatching { n.bindSocket(socket) }
    }

    fun stop() {
        runCatching { reservation?.close() }; reservation = null
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }; callback = null
        if (network != null) { network = null; ourAddress = null; MeshManager.get(app).useCarNetwork(null, null) }
        _state.value = State.Off
    }

    companion object {
        @Volatile private var instance: CarNetwork? = null
        fun get(c: Context): CarNetwork = instance ?: synchronized(this) { instance ?: CarNetwork(c.applicationContext).also { instance = it } }
    }
}
