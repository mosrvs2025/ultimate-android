package app.ultimate.identities

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.location.LocationManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.ultimate.health.HealthReader
import app.ultimate.health.LiveHeart
import app.ultimate.spatial.ProximityZones
import app.ultimate.spatial.SpatialEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.util.Calendar
import java.util.Collections

/**
 * Hardware-honest, permission-honest, duty-cycled Android signal collector for Identities.
 *
 * Design rules:
 *  - Every signal is optional and degrades gracefully when a permission is denied or hardware is absent.
 *  - Reuses existing permissions and Spatial's Wi-Fi/watch state where active; never adds new permissions.
 *  - Immediately hashes all Wi-Fi BSSIDs/SSIDs, Bluetooth MACs and coarse location cells with [RadioHasher]
 *    before returning a [SignalFrame].
 *  - Never prompts for Health Connect ("launcher never asks" rule): only reads what was already granted.
 *  - Mic spectrum bands default OFF, never run with screen off, and immediately zero their tiny PCM buffer.
 *  - Measures actual burst durations for [BurstTelemetry] so power cost is measured rather than guessed.
 */
class IdentityCollector(
    private val context: Context,
    private val spatialProvider: () -> SpatialEngine?,
) {
    private val appContext = context.applicationContext
    private val sensorManager: SensorManager? = appContext.getSystemService(SensorManager::class.java)
    private val powerManager: PowerManager? = appContext.getSystemService(PowerManager::class.java)

    private val _micSamplingActive = MutableStateFlow(false)
    val micSamplingActive: StateFlow<Boolean> = _micSamplingActive.asStateFlow()

    private var healthCache: Pair<Long, Pair<HealthSnapshot, SignalStatus>>? = null
    private var receiverRegistered = false
    private var triggerCallback: ((WakeTrigger) -> Unit)? = null
    private var screenCallback: ((Boolean) -> Unit)? = null

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> screenCallback?.invoke(true)
                Intent.ACTION_SCREEN_OFF -> screenCallback?.invoke(false)
                Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED ->
                    triggerCallback?.invoke(WakeTrigger.ChargerChanged)
                WifiManager.NETWORK_STATE_CHANGED_ACTION,
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED,
                -> triggerCallback?.invoke(WakeTrigger.RadioChanged)
            }
        }
    }

    private val sigMotionListener = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) {
            triggerCallback?.invoke(WakeTrigger.SignificantMotion)
            armSignificantMotion()
        }
    }

    fun hasPermission(permission: String): Boolean =
        appContext.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** True when [permission] is declared in this edition's merged manifest. */
    fun isDeclaredInManifest(permission: String): Boolean = runCatching {
        val pm = appContext.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(appContext.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(appContext.packageName, PackageManager.GET_PERMISSIONS)
        }
        info.requestedPermissions?.contains(permission) == true
    }.getOrDefault(false)

    /** Optional runtime permissions Identities can ask for when the user opts in (only those declared in this edition). */
    fun optionalRuntimePermissions(): List<String> = buildList {
        if (isDeclaredInManifest(Manifest.permission.ACTIVITY_RECOGNITION)) {
            add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (isDeclaredInManifest(Manifest.permission.ACCESS_FINE_LOCATION)) {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= 31 && isDeclaredInManifest(Manifest.permission.BLUETOOTH_CONNECT)) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= 31 && isDeclaredInManifest(Manifest.permission.BLUETOOTH_SCAN)) {
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
    }

    fun isScreenOn(): Boolean = runCatching { powerManager?.isInteractive }.getOrNull() ?: true

    /** Reads actual reported hardware sensor currents (mA) for [IdentityPowerMeter]. */
    fun readHardwarePowerProfile(): HardwarePowerProfile {
        val sm = sensorManager ?: return HardwarePowerProfile()
        val imuSensors = listOfNotNull(
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
            sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE),
            sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD),
        )
        val envSensors = listOfNotNull(
            sm.getDefaultSensor(Sensor.TYPE_LIGHT),
            sm.getDefaultSensor(Sensor.TYPE_PROXIMITY),
            sm.getDefaultSensor(Sensor.TYPE_PRESSURE),
        )
        val imuReported = imuSensors.sumOf { it.power.toDouble().coerceAtLeast(0.0) }
        val envReported = envSensors.sumOf { it.power.toDouble().coerceAtLeast(0.0) }
        val reported = imuReported > 0.0
        return HardwarePowerProfile(
            imuMa = if (imuReported > 0.05) imuReported else 0.9,
            lightProxBaroMa = if (envReported > 0.01) envReported else 0.25,
            hardwareSensorPowerReported = reported,
        )
    }

    /**
     * Estimates full battery capacity in mAh from Android's `BATTERY_PROPERTY_CHARGE_COUNTER` (µAh)
     * and `BATTERY_PROPERTY_CAPACITY` (%) when the hardware exposes both; returns null otherwise.
     */
    fun measureBatteryCapacityMah(): Double? = runCatching {
        val bm = appContext.getSystemService(BatteryManager::class.java) ?: return null
        val chargeUah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val capacityPct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (chargeUah <= 0 || capacityPct !in 5..100) return null
        val fullMah = (chargeUah / 1_000.0) / (capacityPct / 100.0)
        fullMah.takeIf { it in 500.0..20_000.0 }
    }.getOrNull()

    fun startPassiveTriggers(
        onTrigger: (WakeTrigger) -> Unit,
        onScreenChanged: (Boolean) -> Unit,
    ) {
        triggerCallback = onTrigger
        screenCallback = onScreenChanged
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                @Suppress("DEPRECATION")
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    appContext.registerReceiver(systemReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    appContext.registerReceiver(systemReceiver, filter)
                }
                receiverRegistered = true
            }
        }
        armSignificantMotion()
    }

    fun stopPassiveTriggers() {
        triggerCallback = null
        screenCallback = null
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(systemReceiver) }
            receiverRegistered = false
        }
        runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let {
                sensorManager.cancelTriggerSensor(sigMotionListener, it)
            }
        }
    }

    private fun armSignificantMotion() {
        runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let {
                sensorManager.requestTriggerSensor(sigMotionListener, it)
            }
        }
    }

    /** Reports current permission/availability status without running a hardware burst (e.g. while OFF). */
    fun probeSignalStatuses(config: IdentityConfig): Map<SignalKind, SignalStatus> {
        val sm = sensorManager
        val out = LinkedHashMap<SignalKind, SignalStatus>()
        fun offOr(avail: SignalAvailability, detail: String): Pair<SignalAvailability, String> =
            if (!config.enabled) SignalAvailability.DisabledByUser to "Identities is off" else avail to detail

        val hasImu = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        out[SignalKind.Motion] = offOr(
            if (hasImu) SignalAvailability.Quiet else SignalAvailability.Unavailable,
            if (hasImu) "Ready for short IMU bursts" else "No accelerometer on this device",
        ).let { SignalStatus(SignalKind.Motion, it.first, it.second) }

        val hasLight = sm?.getDefaultSensor(Sensor.TYPE_LIGHT) != null
        out[SignalKind.Light] = offOr(
            if (hasLight) SignalAvailability.Quiet else SignalAvailability.Unavailable,
            if (hasLight) "On-change ambient light sensor" else "No light sensor on this device",
        ).let { SignalStatus(SignalKind.Light, it.first, it.second) }

        val hasProx = sm?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
        out[SignalKind.Proximity] = offOr(
            if (hasProx) SignalAvailability.Quiet else SignalAvailability.Unavailable,
            if (hasProx) "Pocket & face-down check" else "No proximity sensor",
        ).let { SignalStatus(SignalKind.Proximity, it.first, it.second) }

        val hasBaro = sm?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
        out[SignalKind.Barometer] = offOr(
            if (hasBaro) SignalAvailability.Quiet else SignalAvailability.Unavailable,
            if (hasBaro) "Floor-change pressure prior" else "No barometer on this device",
        ).let { SignalStatus(SignalKind.Barometer, it.first, it.second) }

        val stepsPerm = hasPermission(Manifest.permission.ACTIVITY_RECOGNITION)
        val hasStepHw = sm?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null || sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        out[SignalKind.Steps] = when {
            !hasStepHw -> SignalStatus(SignalKind.Steps, SignalAvailability.Unavailable, "No hardware step sensor")
            !stepsPerm -> SignalStatus(SignalKind.Steps, SignalAvailability.PermissionDenied, "Physical activity permission denied")
            !config.enabled -> SignalStatus(SignalKind.Steps, SignalAvailability.DisabledByUser, "Identities is off")
            else -> SignalStatus(SignalKind.Steps, SignalAvailability.Quiet, "Ready for step cadence")
        }

        out[SignalKind.Charging] = SignalStatus(
            SignalKind.Charging,
            if (config.enabled) SignalAvailability.Active else SignalAvailability.DisabledByUser,
            if (config.enabled) "Battery & plug state" else "Identities is off",
        )
        out[SignalKind.Time] = SignalStatus(
            SignalKind.Time,
            if (config.enabled) SignalAvailability.Active else SignalAvailability.DisabledByUser,
            if (config.enabled) "Local hour & weekday prior" else "Identities is off",
        )

        out[SignalKind.Wifi] = wifiStatus(config)
        out[SignalKind.Bluetooth] = bluetoothStatus(config)
        out[SignalKind.Health] = SignalStatus(
            SignalKind.Health,
            if (config.enabled) SignalAvailability.Quiet else SignalAvailability.DisabledByUser,
            if (config.enabled) "Reads sleep & HR only if already allowed in Health" else "Identities is off",
        )
        out[SignalKind.MicBands] = when {
            !config.micBandsEnabled -> SignalStatus(SignalKind.MicBands, SignalAvailability.DisabledByUser, "Off by default · bands only, no recordings")
            !hasPermission(Manifest.permission.RECORD_AUDIO) -> SignalStatus(SignalKind.MicBands, SignalAvailability.PermissionDenied, "Microphone permission denied")
            !config.enabled -> SignalStatus(SignalKind.MicBands, SignalAvailability.DisabledByUser, "Identities is off")
            else -> SignalStatus(SignalKind.MicBands, SignalAvailability.Quiet, "Screen-on short bands burst only")
        }
        out[SignalKind.CoarseGps] = when {
            !config.coarseGpsEnabled -> SignalStatus(SignalKind.CoarseGps, SignalAvailability.DisabledByUser, "Off by default · never needed for Home/Work")
            !hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION) -> SignalStatus(SignalKind.CoarseGps, SignalAvailability.PermissionDenied, "Coarse location permission denied")
            !config.enabled -> SignalStatus(SignalKind.CoarseGps, SignalAvailability.DisabledByUser, "Identities is off")
            else -> SignalStatus(SignalKind.CoarseGps, SignalAvailability.Quiet, "Coarse ~550 m hashed cell only")
        }
        return out
    }

    data class CollectedBurst(
        val frame: SignalFrame,
        val telemetry: BurstTelemetry,
        val didActiveWifiScan: Boolean,
        val didCoarseGps: Boolean,
    )

    /** Executes one bounded sensing burst according to [plan] and returns the hashed [SignalFrame] + measured [BurstTelemetry]. */
    suspend fun collectBurst(
        plan: SensingPlan,
        config: IdentityConfig,
        hasher: RadioHasher,
        priorStillDurationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): CollectedBurst = withContext(Dispatchers.Default) {
        val startedMs = nowMs
        val burstStartMono = SystemClock.elapsedRealtime()
        val screenOn = isScreenOn()
        val statuses = LinkedHashMap<SignalKind, SignalStatus>()

        // 1. Short bounded hardware sensor burst (IMU + light + proximity + barometer + optional steps).
        val imuStart = SystemClock.elapsedRealtime()
        val rawSamples = sampleSensorsForBurst(plan, statuses, nowMs)
        val imuDurationMs = (SystemClock.elapsedRealtime() - imuStart).coerceAtLeast(0L)
        val extracted = MotionFeatureExtractor.extract(rawSamples, stillDurationMs = priorStillDurationMs)

        statuses[SignalKind.Motion] = if (extracted.motion.sampleCount > 0) {
            SignalStatus(SignalKind.Motion, SignalAvailability.Active, "${extracted.motion.regime.label} (${extracted.motion.sampleCount} samples)", nowMs)
        } else {
            statuses[SignalKind.Motion] ?: SignalStatus(SignalKind.Motion, SignalAvailability.Quiet, "No IMU samples in burst", nowMs)
        }
        statuses[SignalKind.Light] = if (extracted.light.lux != null) {
            SignalStatus(SignalKind.Light, SignalAvailability.Active, "${extracted.light.lux.toInt()} lux", nowMs)
        } else {
            statuses[SignalKind.Light] ?: SignalStatus(SignalKind.Light, SignalAvailability.Quiet, "Waiting for light change")
        }
        statuses[SignalKind.Proximity] = if (extracted.light.near != null) {
            SignalStatus(SignalKind.Proximity, SignalAvailability.Active, if (extracted.light.near) "Near (covered)" else "Open", nowMs)
        } else {
            statuses[SignalKind.Proximity] ?: SignalStatus(SignalKind.Proximity, SignalAvailability.Quiet, "Waiting for proximity change")
        }
        statuses[SignalKind.Barometer] = if (extracted.barometer.pressureHpa != null) {
            SignalStatus(SignalKind.Barometer, SignalAvailability.Active, String.format(java.util.Locale.US, "%.1f hPa", extracted.barometer.pressureHpa), nowMs)
        } else {
            statuses[SignalKind.Barometer] ?: SignalStatus(SignalKind.Barometer, SignalAvailability.Quiet, "Quiet")
        }

        // 2. Charging & time (zero-cost, no permissions).
        val power = readPowerSnapshot()
        statuses[SignalKind.Charging] = SignalStatus(
            SignalKind.Charging,
            if (power.hasObservation) SignalAvailability.Active else SignalAvailability.Quiet,
            if (power.charging == true) "Charging (${power.plugType.label})" else power.plugType.label,
            nowMs,
        )
        val time = readTimeSnapshot(nowMs)
        statuses[SignalKind.Time] = SignalStatus(
            SignalKind.Time,
            SignalAvailability.Active,
            String.format(java.util.Locale.US, "%02d:00 · %s", time.hourOfDay, if (time.isWeekend) "Weekend" else "Weekday"),
            nowMs,
        )

        // 3. Wi-Fi (salted hashes only, reuses Spatial state if active, NEVER active-scans with screen off).
        val wifiStart = SystemClock.elapsedRealtime()
        val (wifiPart, didActiveWifiScan, wifiStat) = readWifiHashed(plan, config, hasher, nowMs)
        val wifiElapsed = (SystemClock.elapsedRealtime() - wifiStart).coerceAtLeast(0L)
        statuses[SignalKind.Wifi] = wifiStat

        // 4. Bluetooth (salted hashes + categorical device hints only).
        val btStart = SystemClock.elapsedRealtime()
        val (btHashes, btHints, watchNear, btStat) = readBluetoothHashed(config, hasher, nowMs)
        val btElapsed = (SystemClock.elapsedRealtime() - btStart).coerceAtLeast(0L)
        statuses[SignalKind.Bluetooth] = btStat

        val radio = RadioSnapshot(
            connectedWifiHash = wifiPart.connectedHash,
            connectedWifiRssiDbm = wifiPart.connectedRssi,
            wifiScanHashes = wifiPart.scanHashes,
            connectedBluetoothHashes = btHashes,
            bluetoothHints = btHints,
            watchNearby = watchNear,
        )

        // 5. Health Connect (ONLY if already granted in Health tool; never requests permissions).
        val (health, healthStat) = readHealthIfAlreadyGranted(nowMs)
        statuses[SignalKind.Health] = healthStat

        // 6. Optional Mic spectrum bands (DEFAULT OFF, screen-on only, immediate buffer scrub).
        val micStart = SystemClock.elapsedRealtime()
        val (audioBands, micStat) = readMicBandsIfOptedIn(plan, config, nowMs)
        val micElapsed = if (audioBands != null) (SystemClock.elapsedRealtime() - micStart).coerceAtLeast(1L) else 0L
        statuses[SignalKind.MicBands] = micStat

        // 7. Optional Coarse GPS (DEFAULT OFF, coarse hashed cell only).
        val gpsStart = SystemClock.elapsedRealtime()
        val (coarseGps, didCoarseGps, gpsStat) = readCoarseGpsIfOptedIn(plan, config, hasher, nowMs)
        val gpsElapsed = if (didCoarseGps) (SystemClock.elapsedRealtime() - gpsStart).coerceAtLeast(1L) else 0L
        statuses[SignalKind.CoarseGps] = gpsStat

        val completedMs = startedMs + (SystemClock.elapsedRealtime() - burstStartMono).coerceAtLeast(1L)
        val frame = SignalFrame(
            timestampMs = completedMs,
            screenOn = screenOn,
            motion = extracted.motion,
            light = extracted.light,
            barometer = extracted.barometer,
            power = power,
            time = time,
            radio = radio,
            health = health,
            audioBands = audioBands,
            coarseGps = coarseGps,
            statuses = statuses,
        )
        val telemetry = BurstTelemetry(
            startedAtMs = startedMs,
            completedAtMs = completedMs,
            imuActiveMs = imuDurationMs,
            envActiveMs = imuDurationMs,
            wifiActiveScanMs = if (didActiveWifiScan) wifiElapsed.coerceAtLeast(250L) else 0L,
            wifiPassiveMs = if (!didActiveWifiScan && radio.hasWifi) wifiElapsed.coerceAtLeast(5L) else 0L,
            btActiveMs = if (radio.hasBluetooth) btElapsed.coerceAtLeast(5L) else 0L,
            micActiveMs = micElapsed,
            gpsActiveMs = gpsElapsed,
            cpuEvalMs = 0L, // filled by IdentityManager with exact scorer evaluation time
            screenOn = screenOn,
        )
        CollectedBurst(frame, telemetry, didActiveWifiScan, didCoarseGps)
    }

    private suspend fun sampleSensorsForBurst(
        plan: SensingPlan,
        statuses: MutableMap<SignalKind, SignalStatus>,
        nowMs: Long,
    ): List<SensorSample> {
        val sm = sensorManager ?: return emptyList()
        val collected = Collections.synchronizedList(ArrayList<SensorSample>())
        val startMono = SystemClock.elapsedRealtime()
        val samplingPeriodUs = if (plan.allowHighRateImu) 40_000 else 100_000 // 25 Hz screen-on burst vs 10 Hz screen-off batch
        val batchLatencyUs = if (plan.allowHighRateImu) 0 else 1_000_000

        val stepsPermitted = hasPermission(Manifest.permission.ACTIVITY_RECOGNITION)
        val sensorsToListen = buildList {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let(::add)
            sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let(::add)
            sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let(::add)
            sm.getDefaultSensor(Sensor.TYPE_LIGHT)?.let(::add)
            sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let(::add)
            sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let(::add)
            if (stepsPermitted) {
                sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.let(::add)
                sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)?.let(::add)
            }
        }

        if (!stepsPermitted) {
            statuses[SignalKind.Steps] = SignalStatus(SignalKind.Steps, SignalAvailability.PermissionDenied, "Physical activity permission denied")
        } else if (sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) == null && sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) == null) {
            statuses[SignalKind.Steps] = SignalStatus(SignalKind.Steps, SignalAvailability.Unavailable, "No hardware step sensor")
        } else {
            statuses[SignalKind.Steps] = SignalStatus(SignalKind.Steps, SignalAvailability.Active, "Listening in burst", nowMs)
        }

        if (sensorsToListen.isEmpty()) return emptyList()

        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) {
                val label = when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> "Accelerometer"
                    Sensor.TYPE_GYROSCOPE -> "Gyroscope"
                    Sensor.TYPE_MAGNETIC_FIELD -> "Magnetic field"
                    Sensor.TYPE_LIGHT -> "Light"
                    Sensor.TYPE_PROXIMITY -> "Proximity"
                    Sensor.TYPE_PRESSURE -> "Pressure"
                    Sensor.TYPE_STEP_DETECTOR -> "Step detector"
                    Sensor.TYPE_STEP_COUNTER -> "Step counter"
                    else -> event.sensor.name
                }
                collected += SensorSample(
                    ms = (SystemClock.elapsedRealtime() - startMono).coerceAtLeast(0L),
                    sensor = label,
                    values = event.values.copyOf(),
                )
            }
        }

        try {
            sensorsToListen.forEach { sensor ->
                runCatching { sm.registerListener(listener, sensor, samplingPeriodUs, batchLatencyUs) }
            }
            delay(plan.burstDurationMs.coerceIn(500L, 6_000L))
        } finally {
            runCatching { sm.unregisterListener(listener) }
        }
        return ArrayList(collected)
    }

    private fun readPowerSnapshot(): PowerSnapshot {
        val intent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return PowerSnapshot()

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100 / scale).coerceIn(0, 100) else null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status.takeIf { it != -1 }?.let {
            it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL
        }
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1).let { code ->
            when {
                code < 0 -> PlugKind.Unknown
                code == 0 -> PlugKind.Unplugged
                (code and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> PlugKind.Wireless
                (code and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> PlugKind.Ac
                (code and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> PlugKind.Usb
                else -> PlugKind.Unknown
            }
        }
        return PowerSnapshot(charging = charging, plugType = plugged, batteryPct = pct)
    }

    private fun readTimeSnapshot(nowMs: Long): TimeSnapshot {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
        // Calendar: Sunday=1..Saturday=7 -> ISO Monday=1..Sunday=7.
        val calDow = cal.get(Calendar.DAY_OF_WEEK)
        val isoDow = if (calDow == Calendar.SUNDAY) 7 else calDow - 1
        return TimeSnapshot(hourOfDay = hour, dayOfWeek = isoDow.coerceIn(1, 7))
    }

    private data class WifiReadPart(
        val connectedHash: String?,
        val connectedRssi: Int?,
        val scanHashes: Map<String, Int>,
    )

    private fun wifiStatus(config: IdentityConfig): SignalStatus = when {
        !isDeclaredInManifest(Manifest.permission.ACCESS_WIFI_STATE) ->
            SignalStatus(SignalKind.Wifi, SignalAvailability.Unavailable, "Not declared in offline Ultimate edition")
        !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION) ->
            SignalStatus(SignalKind.Wifi, SignalAvailability.PermissionDenied, "Location permission needed for Wi-Fi fingerprints")
        !config.enabled ->
            SignalStatus(SignalKind.Wifi, SignalAvailability.DisabledByUser, "Identities is off")
        else ->
            SignalStatus(SignalKind.Wifi, SignalAvailability.Quiet, "Salted Wi-Fi fingerprint ready")
    }

    @SuppressLint("MissingPermission")
    private fun readWifiHashed(
        plan: SensingPlan,
        config: IdentityConfig,
        hasher: RadioHasher,
        nowMs: Long,
    ): Triple<WifiReadPart, Boolean, SignalStatus> {
        // Reuse SpatialEngine's live scan when already running so we never duplicate Wi-Fi scans.
        val spatialState = runCatching { spatialProvider()?.state?.value }.getOrNull()
        if (spatialState != null && spatialState.running && (spatialState.networks.isNotEmpty() || spatialState.wifiName != null)) {
            val hashedScan = hasher.hashWifiScan(spatialState.networks.associate { it.bssid to it.dbm })
            val connHash = hasher.hashWifiSsid(spatialState.wifiName)
            val status = SignalStatus(SignalKind.Wifi, SignalAvailability.Active, "Reusing Spatial (${hashedScan.size} hashed APs)", nowMs)
            return Triple(WifiReadPart(connHash, spatialState.wifiDbm, hashedScan), false, status)
        }

        if (!isDeclaredInManifest(Manifest.permission.ACCESS_WIFI_STATE)) {
            return Triple(
                WifiReadPart(null, null, emptyMap()),
                false,
                SignalStatus(SignalKind.Wifi, SignalAvailability.Unavailable, "Not declared in offline Ultimate edition"),
            )
        }
        if (!hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            return Triple(
                WifiReadPart(null, null, emptyMap()),
                false,
                SignalStatus(SignalKind.Wifi, SignalAvailability.PermissionDenied, "Location permission denied — Wi-Fi off"),
            )
        }

        val wm = appContext.getSystemService(WifiManager::class.java)
            ?: return Triple(WifiReadPart(null, null, emptyMap()), false, SignalStatus(SignalKind.Wifi, SignalAvailability.Unavailable, "No Wi-Fi hardware"))

        var didActiveScan = false
        if (plan.allowActiveWifiScan) {
            @Suppress("DEPRECATION")
            didActiveScan = runCatching { wm.startScan() }.getOrDefault(false)
        }

        @Suppress("DEPRECATION")
        val connInfo = runCatching { wm.connectionInfo }.getOrNull()
        val connHash = connInfo?.let { info ->
            hasher.hashWifiBssid(info.bssid) ?: hasher.hashWifiSsid(info.ssid)
        }
        val connRssi = connInfo?.rssi?.takeIf { it in -110..-1 }

        val rawScan = runCatching { wm.scanResults.orEmpty() }.getOrDefault(emptyList())
            .filter { !it.BSSID.isNullOrEmpty() }
            .associate { it.BSSID to it.level }
        val hashedScan = hasher.hashWifiScan(rawScan)

        val detail = when {
            hashedScan.isNotEmpty() -> "${hashedScan.size} hashed APs" + if (didActiveScan) " (active scan)" else " (cached)"
            connHash != null -> "Connected AP hashed"
            else -> "No Wi-Fi networks heard"
        }
        val avail = if (hashedScan.isNotEmpty() || connHash != null) SignalAvailability.Active else SignalAvailability.Quiet
        return Triple(WifiReadPart(connHash, connRssi, hashedScan), didActiveScan, SignalStatus(SignalKind.Wifi, avail, detail, nowMs))
    }

    private fun bluetoothStatus(config: IdentityConfig): SignalStatus {
        val needsConnect = Build.VERSION.SDK_INT >= 31
        return when {
            needsConnect && !isDeclaredInManifest(Manifest.permission.BLUETOOTH_CONNECT) ->
                SignalStatus(SignalKind.Bluetooth, SignalAvailability.Unavailable, "Bonded BT not declared in offline edition")
            needsConnect && !hasPermission(Manifest.permission.BLUETOOTH_CONNECT) ->
                SignalStatus(SignalKind.Bluetooth, SignalAvailability.PermissionDenied, "Nearby devices permission denied")
            !config.enabled ->
                SignalStatus(SignalKind.Bluetooth, SignalAvailability.DisabledByUser, "Identities is off")
            else ->
                SignalStatus(SignalKind.Bluetooth, SignalAvailability.Quiet, "Bonded/connected BT hashes ready")
        }
    }

    private data class BtReadPart(
        val hashes: Set<String>,
        val hints: Map<String, BtHint>,
        val watchNear: Boolean,
        val status: SignalStatus,
    )

    @SuppressLint("MissingPermission")
    private fun readBluetoothHashed(
        config: IdentityConfig,
        hasher: RadioHasher,
        nowMs: Long,
    ): BtReadPart {
        val spatialState = runCatching { spatialProvider()?.state?.value }.getOrNull()
        val watchNear = spatialState != null && spatialState.running &&
            (spatialState.watchZone == ProximityZones.Zone.Near || spatialState.watchZone == ProximityZones.Zone.Mid)

        val needsConnect = Build.VERSION.SDK_INT >= 31
        if (needsConnect && !isDeclaredInManifest(Manifest.permission.BLUETOOTH_CONNECT)) {
            return BtReadPart(
                emptySet(),
                emptyMap(),
                watchNear,
                SignalStatus(
                    SignalKind.Bluetooth,
                    if (watchNear) SignalAvailability.Active else SignalAvailability.Unavailable,
                    if (watchNear) "Watch nearby via Spatial" else "Bonded BT not declared in offline edition",
                    if (watchNear) nowMs else null,
                ),
            )
        }
        if (needsConnect && !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
            return BtReadPart(
                emptySet(),
                emptyMap(),
                watchNear,
                SignalStatus(SignalKind.Bluetooth, SignalAvailability.PermissionDenied, "Nearby devices permission denied"),
            )
        }

        val bm = appContext.getSystemService(BluetoothManager::class.java)
        val adapter = bm?.adapter
        if (adapter == null || !runCatching { adapter.isEnabled }.getOrDefault(false)) {
            return BtReadPart(
                emptySet(),
                emptyMap(),
                watchNear,
                SignalStatus(SignalKind.Bluetooth, SignalAvailability.Quiet, "Bluetooth is off"),
            )
        }

        val hashes = LinkedHashSet<String>()
        val hints = LinkedHashMap<String, BtHint>()

        // Check active connected GATT devices and active A2DP/Headset connection state without scanning.
        val audioConnected = runCatching {
            adapter.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothAdapter.STATE_CONNECTED ||
                adapter.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothAdapter.STATE_CONNECTED
        }.getOrDefault(false)

        runCatching { bm.getConnectedDevices(BluetoothProfile.GATT) }.getOrDefault(emptyList()).forEach { dev ->
            val h = hasher.hashBluetoothAddress(dev.address) ?: return@forEach
            hashes += h
            hints[h] = classifyBtDevice(dev)
        }

        // If A2DP/Handsfree audio is connected, include bonded audio/car devices (hashed only).
        if (audioConnected) {
            runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet()).forEach { dev ->
                val hint = classifyBtDevice(dev)
                if (hint == BtHint.CarAudio || hint == BtHint.Audio) {
                    val isConn = isBondedDeviceConnected(dev)
                    if (isConn) {
                        val h = hasher.hashBluetoothAddress(dev.address) ?: return@forEach
                        hashes += h
                        hints[h] = hint
                    }
                }
            }
        }

        val detail = when {
            hints.values.any { it == BtHint.CarAudio } -> "Car Bluetooth connected (hashed)"
            hashes.isNotEmpty() -> "${hashes.size} connected BT device(s) hashed"
            watchNear -> "Watch beacon nearby"
            else -> "No connected Bluetooth audio/car devices"
        }
        val avail = if (hashes.isNotEmpty() || watchNear) SignalAvailability.Active else SignalAvailability.Quiet
        return BtReadPart(hashes, hints, watchNear, SignalStatus(SignalKind.Bluetooth, avail, detail, nowMs))
    }

    @SuppressLint("MissingPermission")
    private fun classifyBtDevice(device: BluetoothDevice): BtHint {
        val btClass = runCatching { device.bluetoothClass }.getOrNull() ?: return BtHint.Other
        return when (btClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
            -> BtHint.CarAudio
            BluetoothClass.Device.WEARABLE_WRIST_WATCH,
            BluetoothClass.Device.WEARABLE_GLASSES,
            -> BtHint.Wearable
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            -> BtHint.Audio
            else -> BtHint.Other
        }
    }

    /** Uses Android's hidden-free heuristic fallback: checks GATT/connection without fabricating connected state. */
    private fun isBondedDeviceConnected(device: BluetoothDevice): Boolean = runCatching {
        val m = device.javaClass.getMethod("isConnected")
        (m.invoke(device) as? Boolean) == true
    }.getOrDefault(false)

    /**
     * Reads Health Connect sleep/heart-rate/exercise ONLY if permissions were already granted in Health.
     * Obeys the "launcher never asks" rule strictly: never prompts for Health Connect permissions.
     */
    private suspend fun readHealthIfAlreadyGranted(nowMs: Long): Pair<HealthSnapshot, SignalStatus> {
        // Also fold in live watch heart rate if fresh (< 3 minutes).
        val liveWatchHr = LiveHeart.bpm.value?.takeIf { (_, at) -> nowMs - at <= 180_000L }?.first

        healthCache?.let { (cachedAt, cached) ->
            if (nowMs - cachedAt < 120_000L) {
                val merged = if (liveWatchHr != null && cached.first.recentHeartRateBpm == null) {
                    cached.first.copy(recentHeartRateBpm = liveWatchHr)
                } else {
                    cached.first
                }
                return merged to cached.second
            }
        }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (!HealthReader.available(appContext)) {
                    val snap = HealthSnapshot(recentHeartRateBpm = liveWatchHr)
                    val stat = SignalStatus(
                        SignalKind.Health,
                        if (liveWatchHr != null) SignalAvailability.Active else SignalAvailability.Unavailable,
                        if (liveWatchHr != null) "Live watch HR ($liveWatchHr bpm)" else "Health Connect not installed",
                        if (liveWatchHr != null) nowMs else null,
                    )
                    return@runCatching snap to stat
                }
                val client = HealthConnectClient.getOrCreate(appContext)
                val granted = client.permissionController.getGrantedPermissions()
                val canSleep = HealthPermission.getReadPermission(SleepSessionRecord::class) in granted
                val canHr = HealthPermission.getReadPermission(HeartRateRecord::class) in granted
                val canRest = HealthPermission.getReadPermission(RestingHeartRateRecord::class) in granted
                val canEx = HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted

                if (!canSleep && !canHr && !canRest && !canEx) {
                    val snap = HealthSnapshot(recentHeartRateBpm = liveWatchHr)
                    return@runCatching snap to SignalStatus(
                        SignalKind.Health,
                        if (liveWatchHr != null) SignalAvailability.Active else SignalAvailability.PermissionDenied,
                        if (liveWatchHr != null) "Watch HR ($liveWatchHr bpm) · Health Connect not granted" else "Not granted in Health tool (never prompted here)",
                        if (liveWatchHr != null) nowMs else null,
                    )
                }

                val nowInstant = Instant.ofEpochMilli(nowMs)
                val recentRange = TimeRangeFilter.between(nowInstant.minusSeconds(30 * 60L), nowInstant)
                val sleepRange = TimeRangeFilter.between(nowInstant.minusSeconds(12 * 3600L), nowInstant)

                val inSleep = if (canSleep) {
                    runCatching {
                        client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, sleepRange, pageSize = 10))
                            .records.any { !nowInstant.isBefore(it.startTime) && !nowInstant.isAfter(it.endTime.plusSeconds(300L)) }
                    }.getOrNull()
                } else null

                val hrBpm = liveWatchHr ?: if (canHr) {
                    runCatching {
                        client.readRecords(ReadRecordsRequest(HeartRateRecord::class, recentRange, pageSize = 50))
                            .records.flatMap { it.samples }.maxByOrNull { it.time }?.beatsPerMinute?.toInt()
                    }.getOrNull()
                } else null

                val restBpm = if (canRest) {
                    runCatching {
                        val weekRange = TimeRangeFilter.between(nowInstant.minusSeconds(7 * 86_400L), nowInstant)
                        client.readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, weekRange, pageSize = 20))
                            .records.maxByOrNull { it.time }?.beatsPerMinute?.toInt()
                    }.getOrNull()
                } else null

                val activeWorkout = if (canEx) {
                    runCatching {
                        client.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, recentRange, pageSize = 10))
                            .records.any { !nowInstant.isBefore(it.startTime) && !nowInstant.isAfter(it.endTime.plusSeconds(120L)) }
                    }.getOrNull()
                } else null

                val snap = HealthSnapshot(
                    inSleepSession = inSleep,
                    recentHeartRateBpm = hrBpm,
                    restingHeartRateBpm = restBpm,
                    activeWorkout = activeWorkout,
                )
                val detail = buildList {
                    if (inSleep == true) add("Sleep active")
                    if (activeWorkout == true) add("Workout active")
                    if (hrBpm != null) add("$hrBpm bpm")
                }.joinToString(" · ").ifEmpty { "Granted, no recent records" }

                snap to SignalStatus(
                    SignalKind.Health,
                    if (snap.hasObservation) SignalAvailability.Active else SignalAvailability.Quiet,
                    detail,
                    nowMs,
                )
            }.getOrElse {
                HealthSnapshot(recentHeartRateBpm = liveWatchHr) to SignalStatus(
                    SignalKind.Health,
                    SignalAvailability.Quiet,
                    "Health Connect unavailable",
                )
            }
        }
        healthCache = nowMs to result
        return result
    }

    /**
     * Opt-in (default OFF) ultra-short mic spectrum bands check.
     * NEVER runs with screen off, NEVER writes files, and immediately zeros its tiny PCM buffer.
     */
    @SuppressLint("MissingPermission")
    private suspend fun readMicBandsIfOptedIn(
        plan: SensingPlan,
        config: IdentityConfig,
        nowMs: Long,
    ): Pair<AudioBands?, SignalStatus> {
        if (!config.micBandsEnabled) {
            return null to SignalStatus(SignalKind.MicBands, SignalAvailability.DisabledByUser, "Off by default · bands only, zero buffers kept")
        }
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            return null to SignalStatus(SignalKind.MicBands, SignalAvailability.PermissionDenied, "Microphone permission denied")
        }
        if (!plan.allowMicBurst) {
            return null to SignalStatus(SignalKind.MicBands, SignalAvailability.Quiet, "Paused while screen is off")
        }

        val bands = withContext(Dispatchers.IO) {
            _micSamplingActive.value = true
            val sampleRate = 16_000
            val frameSamples = 2_048 // 128 ms
            val buf = ShortArray(frameSamples)
            var recorder: AudioRecord? = null
            try {
                val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuf <= 0) return@withContext null
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, frameSamples * 2),
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) return@withContext null
                recorder.startRecording()
                val read = recorder.read(buf, 0, frameSamples)
                runCatching { recorder.stop() }
                if (read >= 256) {
                    MicBandAnalyzer.extractAndScrub(buf.copyOf(read), sampleRate)
                } else {
                    null
                }
            } catch (_: Throwable) {
                null
            } finally {
                buf.fill(0)
                runCatching { recorder?.release() }
                _micSamplingActive.value = false
            }
        }

        val status = if (bands != null) {
            SignalStatus(
                SignalKind.MicBands,
                SignalAvailability.Active,
                String.format(java.util.Locale.US, "%.0f dBFS · low %.0f%% (buffer scrubbed)", bands.rmsDb, bands.lowBand * 100.0),
                nowMs,
            )
        } else {
            SignalStatus(SignalKind.MicBands, SignalAvailability.Quiet, "Mic busy or unavailable")
        }
        return bands to status
    }

    /**
     * Opt-in (default OFF) coarse location check. Uses passive/network coarse last-known location
     * only (no GPS radio spin-up) and immediately hashes coordinates to a ~550 m grid cell.
     */
    @SuppressLint("MissingPermission")
    private fun readCoarseGpsIfOptedIn(
        plan: SensingPlan,
        config: IdentityConfig,
        hasher: RadioHasher,
        nowMs: Long,
    ): Triple<CoarseLocationSnapshot?, Boolean, SignalStatus> {
        if (!config.coarseGpsEnabled) {
            return Triple(null, false, SignalStatus(SignalKind.CoarseGps, SignalAvailability.DisabledByUser, "Off by default · never needed for Home/Work"))
        }
        if (!hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            return Triple(null, false, SignalStatus(SignalKind.CoarseGps, SignalAvailability.PermissionDenied, "Coarse location permission denied"))
        }
        if (!plan.allowCoarseGps) {
            return Triple(null, false, SignalStatus(SignalKind.CoarseGps, SignalAvailability.Quiet, "Rate-limited (5 min cooldown)"))
        }

        val lm = appContext.getSystemService(LocationManager::class.java)
            ?: return Triple(null, false, SignalStatus(SignalKind.CoarseGps, SignalAvailability.Unavailable, "No location service"))

        val loc = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .filter { nowMs - it.time <= 10 * 60_000L }
            .maxByOrNull { it.time }

        if (loc == null) {
            return Triple(null, true, SignalStatus(SignalKind.CoarseGps, SignalAvailability.Quiet, "No recent coarse fix"))
        }
        val cellHash = hasher.hashCoarseCell(loc.latitude, loc.longitude)
        val speed = if (loc.hasSpeed() && loc.speed >= 0f) loc.speed.toDouble() else null
        val acc = if (loc.hasAccuracy()) loc.accuracy.toDouble() else null
        val snap = CoarseLocationSnapshot(speedMps = speed, cellHash = cellHash, accuracyM = acc)
        return Triple(
            snap,
            true,
            SignalStatus(SignalKind.CoarseGps, SignalAvailability.Active, "Coarse cell hashed (no raw GPS stored)", nowMs),
        )
    }
}
