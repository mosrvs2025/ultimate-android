package app.ultimate.pluck.model

import app.ultimate.storage.UnusedApps

/** How completely one of our tools stands in for an installed app. */
enum class Coverage { Full, Mostly }

/**
 * An installed app that one of our tools can stand in for.
 * [missing] lists what the original does that our tool does not, as found in the original's own menus and strings
 * (not by running it), so it is a prompt to double-check rather than a guarantee.
 */
data class Replacement(
    val originalPackage: String,
    val originalName: String,
    val toolId: String,
    val coverage: Coverage,
    val missing: List<String> = emptyList(),
    val note: String? = null,
    /** Other tools that cover some of the original's features, with those features. When a helper is not available they count as missing. */
    val helpers: Map<String, List<String>> = emptyMap(),
)

/** A replaceable app that is installed, with where its replacement is available. [accepted] means the user said they do not need the missing features. */
data class Cleanup(val app: AppItem, val replacement: Replacement, val via: String, val accepted: Boolean) {
    /** Safe to uninstall without losing a feature the user wants. */
    val safe: Boolean get() = replacement.coverage == Coverage.Full || accepted
}

/**
 * The apps we know how to replace. When a new APK is reverse-engineered into a tool, add one entry here.
 * Keep [Replacement.missing] honest: anything the original offers that the tool does not.
 */
object Replacements {
    val known: List<Replacement> = listOf(
        Replacement(
            "com.compress.video.compressor.size.reducer", "Compress Video Size", "squeeze", Coverage.Mostly,
            missing = listOf(
                "Saving as MKV, WebM, AVI or other containers (results are MP4: H.264, HEVC or AV1)",
                "A free-form crop box (crops to a shape you can slide into place)",
            ),
            note = "Squeeze crops, changes speed, converts any playable video to MP4 and takes an exact bitrate and resolution.",
            helpers = mapOf("studio" to listOf("Add music to a video", "Join several videos into one")),
        ),
        Replacement(
            "mp3videoconverter.videotomp3.videotomp3converter", "Video to MP3 Converter", "audio", Coverage.Full,
            note = "Video to audio also cuts, converts (MP3, M4A, WAV), changes the speed of and joins audio files.",
            helpers = mapOf("studio" to listOf("Video merger")),
        ),
        Replacement(
            "com.toralabs.apkextractor", "Apk Extractor", "pluck", Coverage.Full,
            note = "Pluck names saved files with your own pattern. The original also has an Install option; its purpose was not confirmed.",
        ),
        Replacement(
            "com.splendapps.decibel", "Sound Meter", "sound-meter", Coverage.Mostly,
            missing = listOf("Readings in calibrated dB(A): the Sound meter shows unweighted levels unless you calibrate it against a reference meter"),
            note = "The Sound meter shows live level, peak and average, keeps sessions and exports them.",
        ),
        Replacement(
            "com.samsung.android.sidegesturepad", "One Hand Operation +", "edge-gestures", Coverage.Mostly,
            missing = listOf(
                "Per-app exceptions to turn off edge handles inside specific apps or games",
                "Virtual touch pad / floating cursor and Samsung Move screen mode",
                "Built-in Task Switcher popup window (Edge gestures opens Android's Recent apps instead)",
                "Direct Wi-Fi, Bluetooth or screen-recorder toggles (Android restricts third-party apps; Quick tools opens their system panels)",
                "Separate handle position or size overrides per fold posture or landscape orientation",
            ),
            note = "Edge gestures gives left and right edges with 3 zones, 3 directions, swipe & hold, flashlight without camera permission, Quick tools, floating app drawer and Quick note — designed to stay idle at rest.",
        ),
    )

    private data class NameRule(
        val words: List<String>,
        val toolId: String,
        val exactWords: List<String> = emptyList(),
        val missing: List<String>? = null,
        val note: String? = null,
    )

    /**
     * Notes apps must never be offered as replaceable — Quick note is a scratchpad, not a notes archive,
     * and uninstalling a notes app can destroy local notebooks or unsynced drafts.
     */
    private val notesPackages = setOf(
        "com.samsung.android.app.notes",
        "com.google.android.keep",
        "com.microsoft.office.onenote",
        "com.evernote",
        "md.obsidian",
        "notion.id",
        "com.socialnmobile.dictapps.notepad.color.note",
        "com.automattic.simplenote",
        "com.standardnotes",
        "net.cozic.joplin",
        "com.zoho.notebook",
        "com.miui.notes",
        "com.oneplus.note",
    )

    private val notesPattern = Regex(
        "\\b(notes?|notepad|notebook|memos?|keep\\s+notes|onenote|evernote|simplenote|colornote|obsidian|joplin)\\b|samsung\\s+notes|google\\s+keep",
        RegexOption.IGNORE_CASE,
    )

    /** True for notes and memo apps (Samsung Notes, Google Keep, and apps named notes/memo), which must never be offered as replaceable. */
    fun isNotesApp(label: String, pkg: String): Boolean =
        pkg.lowercase() in notesPackages || notesPattern.containsMatchIn(label) ||
            compoundNotes.containsMatchIn(label) || notesPattern.containsMatchIn(pkg) || compoundNotes.containsMatchIn(pkg)

    private val compoundNotes = Regex("notes|notepad|notebook|memo(?!ry|ries|rial)", RegexOption.IGNORE_CASE)

    /**
     * Apps we have no entry for, recognised by what their name says they do. These were not checked feature by
     * feature, so they are only ever offered as "check first", never as safe.
     */
    private val byName: List<NameRule> = listOf(
        NameRule(listOf("sound meter", "decibel", "db meter", "noise meter", "sound level"), "sound-meter"),
        NameRule(listOf("voice recorder", "audio recorder", "sound recorder"), "recorder"),
        NameRule(listOf("teleprompter", "prompter"), "prompter"),
        NameRule(listOf("clipboard"), "clips"),
        NameRule(listOf("notification history", "notification log", "notifications history"), "inbox"),
        NameRule(listOf("video compressor", "compress video", "video compress", "reduce video"), "squeeze"),
        NameRule(listOf("video to mp3", "video to audio", "mp3 converter", "audio extractor"), "audio"),
        NameRule(listOf("apk extractor", "apk export", "apk backup"), "pluck"),
        NameRule(listOf("video editor", "video maker"), "studio"),
        NameRule(listOf("screen time", "app usage tracker", "usage tracker"), "screentime"),
        NameRule(listOf("network scanner", "wifi scanner", "lan scanner", "ip scanner"), "network"),
        NameRule(listOf("sensor test", "phone sensors", "sensors toolbox", "bubble level", "spirit level"), "sensors"),
        NameRule(listOf("storage analyzer", "disk usage", "storage analyser"), "storage"),
        NameRule(listOf("duplicate photo", "photo cleaner", "gallery cleaner"), "cleanup"),
        NameRule(
            words = listOf("one hand operation"),
            toolId = "edge-gestures",
            missing = listOf(
                "Per-app exceptions, virtual touch pad, and direct Wi-Fi/Bluetooth toggles",
                "Not checked feature by feature: try Edge gestures first to make sure your favourite actions are covered.",
            ),
            note = "Edge gestures handles left/right edge swipes and holds, flashlight, Quick tools and floating app drawer.",
        ),
        NameRule(
            words = listOf("flashlight", "flash light", "torchlight", "torch light", "led torch", "super bright led"),
            exactWords = listOf("torch"),
            toolId = "edge-gestures",
            missing = listOf(
                "SOS / strobe blink patterns, screen-as-light mode, or brightness levels (Edge gestures toggles the rear LED torch on and off)",
                "Not checked feature by feature: try Edge gestures' flashlight swipe or Quick tools toggle first.",
            ),
            note = "Edge gestures includes a one-swipe flashlight and Quick tools toggle — no camera permission needed.",
        ),
        NameRule(
            words = listOf("launcher", "lawnchair"),
            toolId = "launcher",
            missing = listOf(
                "Uninstalling a third-party launcher deletes its saved home layout, folders, icon packs and widget setup",
                "Not checked feature by feature: try Ultimate's Home screen first and make sure it has every gesture and widget style you rely on.",
            ),
            note = "Launchers hold your home layout. Try Ultimate's Home screen before removing your current launcher.",
        ),
    )

    /** A guess from the app's name, for apps not in [known]. */
    fun guess(a: AppItem): Replacement? = guessByName(a.packageName, a.label, a.isSystem)

    /** Pure name-based guess without requiring a full [AppItem]. Never matches system apps, our own packages, the current default launcher, notes/memo apps or precious apps. */
    fun guessByName(
        packageName: String,
        label: String,
        isSystem: Boolean = false,
        defaultHomePackage: String? = null,
    ): Replacement? {
        if (isSystem) return null
        if (packageName in ours) return null
        if (defaultHomePackage != null && packageName == defaultHomePackage) return null
        if (isNotesApp(label, packageName)) return null
        if (UnusedApps.careful(label, packageName)) return null
        val name = label.lowercase().trim()
        val rule = byName.firstOrNull { r -> r.exactWords.any { name == it } || r.words.any { it in name } } ?: return null
        val missing = rule.missing ?: listOf(
            "Not checked feature by feature: going by its name, ${toolName(rule.toolId)} does the same job. Open it once and make sure you don't rely on anything extra.",
        )
        return Replacement(packageName, label, rule.toolId, Coverage.Mostly, missing = missing, note = rule.note)
    }

    private val byPackage = known.associateBy { it.originalPackage }

    /** Our own editions must never be offered for cleanup, even if someone marks them by hand. */
    val ours = setOf(
        "app.ultimate", "app.ultimate.plus", "app.ultimate.orbitpreview", "app.ultimate.companion",
        "app.squeeze", "app.ultimate.audio", "app.pluck", "app.ultimate.traffic", "app.ultimate.studio",
    )

    fun forPackage(pkg: String): Replacement? = byPackage[pkg]

    private val names = mapOf(
        "squeeze" to "Squeeze", "audio" to "Video to audio", "pluck" to "Pluck", "studio" to "Studio",
        "sound-meter" to "Sound meter", "recorder" to "Recorder", "prompter" to "Teleprompter", "clips" to "Clipboard", "inbox" to "Notification history",
        "screentime" to "Screen time", "network" to "Network scanner", "sensors" to "Sensors", "storage" to "Storage", "cleanup" to "Clean up",
        "edge-gestures" to "Edge gestures", "launcher" to "Home screen",
    )
    private val homes = mapOf(
        "squeeze" to listOf("app.squeeze", "app.ultimate", "app.ultimate.plus"),
        "audio" to listOf("app.ultimate.audio", "app.ultimate", "app.ultimate.plus"),
        "pluck" to listOf("app.pluck", "app.ultimate", "app.ultimate.plus"),
        "studio" to listOf("app.ultimate.studio", "app.ultimate", "app.ultimate.plus"),
    )

    fun toolName(id: String) = names[id] ?: id

    /** Package IDs of standalone or full editions that include [toolId], when not built into this app. */
    fun homePackages(toolId: String): List<String> = homes[toolId].orEmpty()

    /**
     * Which tools can actually be used right now, and where: a tool built into this app, or an installed edition that has it.
     * A replacement that is not installed anywhere is not offered, since uninstalling the original would leave nothing.
     */
    fun availability(ownTools: Set<String>, installed: Set<String>): Map<String, String> =
        names.keys.mapNotNull { id ->
            when {
                id in ownTools -> id to "${names.getValue(id)} in this app"
                else -> homes[id].orEmpty().firstOrNull { it in installed }?.let { id to "${names.getValue(id)} ($it)" }
            }
        }.toMap()

    /**
     * Single source of truth for whether an installed app is replaceable by an available Ultimate tool.
     * Shared across Declutter, Pluck Cleanup, and Storage so all three agree on eligibility:
     * - Excludes system apps, Ultimate's own packages, and the current default Home (launcher) app.
     * - Excludes notes/memo apps and precious apps (authenticators, wallets, banks, Signal, etc.).
     * - When [launchable] is supplied, name-based guesses apply only to launchable apps while known/custom entries still match.
     */
    fun resolveReplacement(
        packageName: String,
        label: String,
        isSystem: Boolean,
        available: Map<String, String>,
        custom: Map<String, Replacement> = emptyMap(),
        defaultHomePackage: String? = null,
        launchable: Set<String>? = null,
        ownPackageName: String? = null,
    ): Replacement? {
        if (isSystem) return null
        if (packageName in ours || (ownPackageName != null && packageName == ownPackageName)) return null
        if (defaultHomePackage != null && packageName == defaultHomePackage) return null
        if (isNotesApp(label, packageName) || UnusedApps.careful(label, packageName)) return null
        val raw = custom[packageName]
            ?: byPackage[packageName]
            ?: (if (launchable == null || packageName in launchable) guessByName(packageName, label, isSystem, defaultHomePackage) else null)
            ?: return null
        if (raw.toolId !in available) return null
        return effective(raw, available)
    }

    fun find(
        apps: List<AppItem>,
        available: Map<String, String>,
        custom: Map<String, Replacement>,
        accepted: Set<String>,
        keptPackages: Set<String> = emptySet(),
        defaultHomePackage: String? = null,
        launchable: Set<String>? = null,
        ownPackageName: String? = null,
    ): List<Cleanup> =
        apps.mapNotNull { a ->
            if (a.packageName in keptPackages) return@mapNotNull null
            val eff = resolveReplacement(
                packageName = a.packageName,
                label = a.label,
                isSystem = a.isSystem,
                available = available,
                custom = custom,
                defaultHomePackage = defaultHomePackage,
                launchable = launchable,
                ownPackageName = ownPackageName,
            ) ?: return@mapNotNull null
            Cleanup(a, eff, via(eff, available), a.packageName in accepted)
        }

    /** A helper that is not available here leaves its features missing, so the cleanup advice matches what is actually installed. */
    fun effective(r: Replacement, available: Map<String, String>): Replacement {
        val absent = r.helpers.filterKeys { it !in available }
        return if (absent.isEmpty()) r else r.copy(coverage = Coverage.Mostly, missing = absent.values.flatten() + r.missing)
    }

    /** "Squeeze + Studio in this app", or each tool's own place when they live in different apps. */
    fun via(r: Replacement, available: Map<String, String>): String {
        val ids = listOf(r.toolId) + r.helpers.keys.filter { it in available }
        val places = ids.map { available.getValue(it) }
        return if (places.all { it.endsWith(" in this app") }) ids.joinToString(" + ") { toolName(it) } + " in this app" else places.joinToString(" and ")
    }
}
