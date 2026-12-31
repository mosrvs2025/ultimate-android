package app.ultimate.mesh

/** What a device in the mesh is able to do for the others. Reported by the device itself; never guessed by its peers. */
enum class Cap(val key: String, val label: String) {
    Compute("compute", "compute"),
    Motion("motion", "motion sensors"),
    Mic("mic", "microphone"),
    Speaker("spk", "speaker"),
    NearUltrasound("nus", "near-ultrasound"),
    Camera("cam", "camera"),
    Bluetooth("ble", "Bluetooth"),
}

enum class Kind(val key: String, val label: String) {
    Phone("phone", "phone"), Foldable("fold", "foldable"), Tablet("tab", "tablet"), Computer("pc", "computer"), Other("other", "device");
    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Other }
}

/**
 * Who a device says it is and what it can do. [lends] is the owner's separate choice to let their other devices
 * use this one's sensors and speaker; it is off until they switch it on, and a device that is not lending is
 * never asked to record or play a sound however capable it is.
 */
data class DeviceProfile(
    val model: String, val kind: Kind, val caps: Set<Cap>, val lends: Boolean, val app: String = "", val camOn: Boolean = false, val rtc: Boolean = false,
    /** Where else this device can be reached (its address on Tailscale or another VPN, then its Wi-Fi one), best first; see [Reach]. */
    val addrs: List<String> = emptyList(),
    /** How this device's camera is doing (battery, heat, link, uptime, last error), sent to viewers while the camera is on; null otherwise. */
    val health: app.ultimate.mesh.home.CameraHealth? = null,
    /** Whether its flashlight is on right now (whoever turned it on), so the other phones can show the button lit. */
    val torch: Boolean = false,
) {
    val canRecordMotion get() = lends && Cap.Motion in caps
    /** Distance by sound needs a speaker, a microphone, and both able to reach near-ultrasound (the phone's own report). */
    val canRange get() = lends && Cap.Mic in caps && Cap.Speaker in caps && Cap.NearUltrasound in caps

    fun toPayload(): Map<String, String> = buildMap {
        put("model", model); put("kind", kind.key); put("caps", caps.joinToString(",") { it.key }); put("lends", if (lends) "1" else "0")
        if (app.isNotEmpty()) put("app", app)
        if (camOn) put("camon", "1")
        if (rtc) put("rtc", "1")
        if (torch) put("torch", "1")
        if (addrs.isNotEmpty()) put("addrs", Reach.encode(addrs))
        health?.let { putAll(it.toPayload()) }
    }

    /** One line for people: "foldable · motion sensors, microphone, speaker". */
    fun describe(): String = kind.label + (if (caps.isEmpty()) "" else " · " + caps.sortedBy { it.ordinal }.joinToString(", ") { it.label })

    companion object {
        val Unknown = DeviceProfile("?", Kind.Other, emptySet(), false)
        fun fromPayload(p: Map<String, String>) = DeviceProfile(
            model = p["model"] ?: "?", kind = Kind.of(p["kind"]),
            caps = (p["caps"] ?: "").split(',').mapNotNull { k -> Cap.entries.firstOrNull { it.key == k } }.toSet(),
            lends = p["lends"] == "1", app = p["app"] ?: "", camOn = p["camon"] == "1", rtc = p["rtc"] == "1", torch = p["torch"] == "1", addrs = Reach.decode(p["addrs"]), health = app.ultimate.mesh.home.CameraHealth.fromPayload(p),
        )
    }
}

/** Commands one device can send another, over the signed mesh channel. A device refuses any of these it has not been told to lend. */
object Cmd {
    const val PING = "ping"
    const val REC_START = "rec.start"
    const val REC_STOP = "rec.stop"
    const val REC_STATUS = "rec.status"
    const val REC_FETCH = "rec.fetch"
    const val RANGE_ARM = "range.arm"
    const val RANGE_RESULT = "range.result"
    /** Asks a device to measure its own distance to another device ("to"), for mapping devices that are not this phone. */
    const val RANGE_PAIR = "range.pair"
    const val RANGE_PAIR_RESULT = "range.pairResult"
    /** How strongly this device hears the owner's watch beacon right now (for placing them on the device map). */
    const val WATCH_HEARD = "watch.heard"
    const val FLING_APP = "fling.app"
    const val FLING_TEXT = "fling.text"
    const val FLING_BEGIN = "fling.begin"
    const val FLING_CHUNK = "fling.chunk"
    const val FLING_END = "fling.end"
    /** Asks a device whose owner has shared its camera for its newest picture, a piece at a time (see [CamFrames]). */
    const val CAM_FRAME = "cam.frame"
    /** Live video and sound: a viewer's offer in pieces, then the answer fetched in pieces, then goodbye (see [RtcSignal]). */
    const val RTC_OFFER = "rtc.offer"
    const val RTC_ANSWER = "rtc.answer"
    const val RTC_BYE = "rtc.bye"
    /** Switches the camera between back and front. A camera request like the others: only an approved viewer of a camera that is on. */
    const val CAM_FLIP = "cam.flip"
    /** Changes the picture quality ("q" = LOW, STANDARD or HIGH) while the camera runs. A camera request: approved viewers only. */
    const val CAM_QUALITY = "cam.quality"
    /** Stops the camera. A camera request: approved viewers only. */
    const val CAM_STOP = "cam.stop"
    /**
     * Starts the camera of one of the owner's own phones. Refused unless the asker is an approved viewer AND the owner turned on "Can start
     * this camera" for it on the camera phone (once, remembered, removable). The camera's notification is always shown while it runs.
     */
    const val CAM_START = "cam.start"
    val FLING = setOf(FLING_APP, FLING_TEXT, FLING_BEGIN, FLING_CHUNK, FLING_END)
    /** Turns the device's flashlight on ("on" = "1") or off. Only on a device that lends itself. */
    const val TORCH = "torch"
    /** Says "text" out loud on the device (a short message across the house, or to someone near it). Only on a device that lends itself. */
    /** Asks for a Bluetooth signal to feel movement by ([app.ultimate.stir.Stir]). Follows "Accept what my devices send". */
    const val STIR = "stir"
    /** What someone says while they hold the button ([app.ultimate.talk.TalkWire]), or a message in Morse under "m". Follows "Accept what my devices send". */
    const val TALK = "talk"
    const val SAY = "say"
    /** Rings the device loudly (even on silent) for up to 30 seconds so you can find it; [RING_STOP] stops it. Only on a device that lends itself. */
    const val RING = "ring"
    const val RING_STOP = "ring.stop"
    /** Asks the device's owner to start its camera: it shows a notification that opens the camera screen there. It never starts the camera itself. */
    const val CAM_ASK = "cam.ask"
    /** The helper comes over from one of the owner's phones, or is called back. Follows "Accept what my devices send". */
    const val BUDDY = "buddy"
    /** A spell from the wand on the owner's wrist, cast at this device ("do" is one of AirActions.CHOICES). Follows "Accept what my devices send". */
    const val WAND = "wand"
    /** The joints this phone sees, while its own Room tracking page is open and helping. Never a picture. */
    const val EYES = "eyes"
    /** The longest message [SAY] will speak. */
    const val SAY_MAX = 300
}
