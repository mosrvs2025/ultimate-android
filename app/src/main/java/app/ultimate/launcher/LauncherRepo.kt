package app.ultimate.launcher

import app.ultimate.orb.Fresh
import app.ultimate.core.orSay
import app.ultimate.moments.DriveFacts
import app.ultimate.moments.MomentFacts
import app.ultimate.moments.MomentReader
import app.ultimate.moments.MomentStore
import app.ultimate.schedule.ScheduleReader
import app.ultimate.schedule.ScheduleSettings
import app.ultimate.timeline.ChargeLog
import app.ultimate.battery.ChargeSpan
import app.ultimate.battery.BatteryDrain
import app.ultimate.battery.BatterySampler
import app.ultimate.battery.BatteryRepository
import android.app.usage.UsageStatsManager
import app.ultimate.UltimateApp
import app.ultimate.health.ActivityGlance
import app.ultimate.health.ActivityRepo
import app.ultimate.health.HeartGlance
import app.ultimate.health.MoodLogMigration
import app.ultimate.health.YouJournalMath
import app.ultimate.mesh.CamNodes
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Telephony
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The installed apps the home screen can open, their icons (drawn once and kept, so scrolling the letters never stutters), and
 * the favourites. Everything is read on a background thread; the screen only ever shows what is already loaded.
 */
class LauncherRepo(context: Context) {
    private val app = context.applicationContext

    companion object {
        @Volatile private var one: LauncherRepo? = null

        /**
         * The one repo for the whole app, so the home screen and Settings opened from inside Ultimate edit the same settings and each sees
         * the other's changes at once. A new one is made if the application itself is new (as in tests, where each gets its own).
         */
        fun shared(context: Context): LauncherRepo = synchronized(this) {
            one?.takeIf { it.app === context.applicationContext && it.who == People.who(context) } ?: LauncherRepo(context).also { one = it }
        }
    }
    /** Whose home this is. */
    val who = People.who(app)
    private val prefs = app.getSharedPreferences(PeopleMath.file("launcher", who), Context.MODE_PRIVATE)
    private val icons = object : LruCache<String, ImageBitmap>(160) {}
    /** Learns which apps you open when, from launches made here, to offer them at the right moment. */
    val habits = LauncherHabits(app)
    private val _recent = MutableStateFlow(prefs.getString("recent", null).orEmpty().split(',').filter { it.isNotBlank() })
    /** Apps opened from here, newest first (the drawer's top row). Kept on the phone; Usage access is never asked for. */
    val recent: StateFlow<List<String>> = _recent

    private val _apps = MutableStateFlow<List<HomeApp>>(emptyList())
    val apps: StateFlow<List<HomeApp>> = _apps
    init {
        // 3.14.0: a swipe up no longer opens search on its own. Every setting is saved together, so the old default is stored for anyone who
        // ever changed one; it is cleared once, and choosing Search in Gestures afterwards sticks.
        if (!prefs.getBoolean("swipeUpAsked", false)) prefs.edit().putBoolean("swipeUpAsked", true)
            .apply { if (prefs.getString("x.swipeUp", null) == GestureAction.Search.name) remove("x.swipeUp") }.apply()
        // 3.15.0: a swipe up pulls up every app, following the finger. "Nothing" was only ever the default before this, so it is cleared once too.
        if (!prefs.getBoolean("swipeUpApps", false)) prefs.edit().putBoolean("swipeUpApps", true)
            .apply { if (prefs.getString("x.swipeUp", null) == GestureAction.None.name) remove("x.swipeUp") }.apply()
    }
    init {
        // 3.57.0: the galaxy is the sky home starts with. Whoever still has the plain one it started with before gets it, once; anything you picked stays.
        if (!prefs.getBoolean("galaxy", false)) prefs.edit().putBoolean("galaxy", true)
            .apply { if (prefs.getString("backdrop", null).let { it == null || it == Backdrop.Aurora.name }) putString("backdrop", Backdrop.Galaxy.name) }.apply()
    }
    private fun readSettings() = SettingsCodec.withExtras(SettingsCodec.decode(prefs.getString("accent", null), prefs.getString("backdrop", null), prefs.getString("clock", null),
        prefs.getBoolean("showDate", true), prefs.getBoolean("railTicks", true), prefs.getInt("favsShown", 5), prefs.getBoolean("suggestions", true), prefs.getString("hidden", null))) { key -> prefs.getString("x.$key", null) }
    private val _settings = MutableStateFlow(readSettings())
    /** The owner's choices about how the launcher looks and behaves (the base look, before any living-look rule). */
    val settings: StateFlow<LauncherSettings> = _settings

    private var signals = Signals(minuteOfDay = minuteOfDay())
    private val _living = MutableStateFlow(LivingLook.effective(_settings.value, signals))
    /** What is drawn: [settings] with the look a rule is wearing on top, and that rule. Same as [settings] when no rule applies. */
    val living: StateFlow<Living> = _living

    private fun minuteOfDay(): Int = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }

    /** Reads what the rules look at (the time, a running focus session, today's step goal) and redraws if the look changes. Cheap; call it every minute. */
    fun tick() {
        val focus = (app as? UltimateApp)?.focus?.current?.value?.let { it.running && !it.paused } ?: false
        val goal = _settings.value.rules.any { it.whenever == When.GoalReached } && runCatching { ActivityGlance.goalReached(app) }.getOrDefault(false)
        signals = Signals(minuteOfDay(), focus, goal)
        _living.value = LivingLook.effective(_settings.value, signals)
    }

    /** [tick], after freshening the step count when a rule needs it. Off the main thread. */
    suspend fun refreshSignals() {
        if (_settings.value.rules.any { it.whenever == When.GoalReached }) runCatching { ActivityGlance.refresh(app) }
        tick(); withContext(Dispatchers.IO) { notePast() }
    }

    private val _cards = MutableStateFlow(CardData())
    /** What the home cards show. Filled by [refreshCards] for the cards that are switched on. */
    val cards: StateFlow<CardData> = _cards

    /** Reads what the switched-on cards need (activity, heart, shared cameras). Each read is throttled by its own source; call about every minute. */
    suspend fun refreshCards() {
        if (cardsFixed) return
        // Desktop's Today page shows its own cards; the others show the ones switched on in Settings.
        val on = if (_settings.value.homeStyle == HomeStyle.Desktop) HomeWidgets.get(app).let { w -> (w.board.value?.let { HomeBoard.cards(it) } ?: _settings.value.cards) + DeskPages.cards(w.desk.value) } else _settings.value.cards
        if (on.isEmpty()) { if (_cards.value != CardData()) _cards.value = CardData(); return }
        val activity = if (HomeCard.Activity in on) runCatching { ActivityRepo.load(app, history = false) }.getOrNull() else null
        val heart = if (HomeCard.Heart in on) runCatching { HeartGlance.read(app) }.getOrNull() else null
        val cams = if (HomeCard.Cameras in on) runCatching { CamNodes.list() }.getOrDefault(emptyList()) else emptyList()
        val battery = if (HomeCard.Battery in on) withContext(Dispatchers.IO) { runCatching { batteryGlance() }.getOrNull() } else null
        val you = if (HomeCard.You in on) withContext(Dispatchers.IO) { runCatching { youGlance() }.getOrNull() } else null
        val schedule = if (HomeCard.Schedule in on) withContext(Dispatchers.IO) {
            runCatching {
                val ev = ScheduleReader.events(app)
                ScheduleGlance(ev != null, ev.orEmpty(), ScheduleSettings.rule(app))
            }.getOrNull()
        } else null
        _cards.value = CardData(activity, heart, cams, System.currentTimeMillis(), battery, you, schedule)
    }

    private fun youGlance(): YouGlance {
        val uApp = app as? UltimateApp ?: return YouGlance(0, null)
        if (uApp.youLock.locked) return YouGlance(0, null)
        MoodLogMigration.migrateIfNeeded(app, uApp.youJournal)
        val today = java.time.LocalDate.now().toEpochDay()
        val entries = uApp.youJournal.read().entries
        val todayEntries = YouJournalMath.forDayNewestFirst(entries, today)
        val latestMood = YouJournalMath.latestMoodForDay(entries, today)
        return YouGlance(todayEntries.size, latestMood)
    }

    /** Reads the battery card from the shared battery log (taking a throttled reading first; no wakeups of its own). */
    private fun batteryGlance(): BatteryGlance {
        val now = System.currentTimeMillis()
        runCatching { BatterySampler.sampleNow(app, "home-card", now) }
        val samples = BatteryRepository.get(app).samples()
        val charges = (ChargeLog.sessions(app) + listOfNotNull(ChargeLog.current(app, now)))
            .map { ChargeSpan(it.start, it.end, it.inferred) }
        val live = BatterySampler.read(app, now)
        return BatteryGlance(live?.levelPct, live?.charging, BatteryDrain.latest(samples, charges), samples.lastOrNull()?.atMs ?: 0L)
    }

    /** For previews and tests: cards with fixed contents. */
    internal fun seedCards(data: CardData) { cardsFixed = true; _cards.value = data }
    private var cardsFixed = false
    /** For previews and tests: what the dial shows. */
    internal var toysFixed: ToyFacts? = null
    internal var sideFixed: SideFacts? = null
    /** For previews and tests: the day the clock slides through. */
    internal var dayFixed: DayFacts? = null
    /** Dark or light for pictures, whatever the room is. */ var darkFixed: Boolean? = null
    internal val hints = HomeHints(app)
    /** For previews and tests: what the home that adapts sees. */
    internal var sceneFixed: SceneFacts? = null
    /** Something playing, for tests. */
    internal var playingFixed: LiveLine.Playing? = null
    private val _sceneMemory = MutableStateFlow(SceneMemory.decode(prefs.getString("scene.memory", null)))
    /** What you undid of the home that adapts. */
    internal val sceneMemory: StateFlow<SceneMemory> = _sceneMemory
    private fun keepScenes(m: SceneMemory) { if (m != _sceneMemory.value) { _sceneMemory.value = m; prefs.edit().putString("scene.memory", m.encode()).apply() } }
    internal fun sceneShown(s: Scene) = keepScenes(_sceneMemory.value.shown(s))
    /** Its card goes for this once, and comes back the next time. */
    internal fun putAwayScene(s: Scene) = keepScenes(_sceneMemory.value.putAway(s))
    /** Folded up or opened by you: it comes that way from now on. */
    internal fun foldScene(k: SceneKind, small: Boolean) = keepScenes(_sceneMemory.value.fold(k, small))
    /** Puts home back for this occasion. True when it was the second in a row, which switches that kind off. */
    internal fun undoScene(s: Scene): Boolean {
        val (m, stop) = _sceneMemory.value.undo(s)
        keepScenes(m); if (stop) update { it.copy(scenes = it.scenes - s.kind) }
        return stop
    }
    /** The card the dial was left on. */
    internal var dialAt: SideFace?
        get() = prefs.getString("dialAt", null)?.let { n -> SideFace.entries.firstOrNull { it.name == n } }
        set(v) { prefs.edit().putString("dialAt", v?.name).apply() }

    private var inkWatcher: Any? = null
    /** Keeps [WallpaperInk] in step with the phone's wallpaper colours, for the "match my wallpaper" accent. */
    fun watchWallpaper() {
        runCatching {
            val wm = android.app.WallpaperManager.getInstance(app)
            fun read() { WallpaperInk.set(wm.getWallpaperColors(android.app.WallpaperManager.FLAG_SYSTEM)?.let { c -> listOfNotNull(c.primaryColor, c.secondaryColor, c.tertiaryColor).map { it.toArgb() } }.orEmpty()) }
            read()
            if (inkWatcher == null) {
                val l = android.app.WallpaperManager.OnColorsChangedListener { _, _ -> read() }
                wm.addOnColorsChangedListener(l, android.os.Handler(android.os.Looper.getMainLooper())); inkWatcher = l
            }
        }
    }

    fun update(change: (LauncherSettings) -> LauncherSettings) {
        val s = change(_settings.value).clamped(); _settings.value = s
        _living.value = LivingLook.effective(s, signals)
        prefs.edit().putString("accent", s.accent.name).putString("backdrop", s.backdrop.name).putString("clock", s.clock.name).putBoolean("showDate", s.showDate)
            .putBoolean("railTicks", s.railTicks).putInt("favsShown", s.favouritesShown).putBoolean("suggestions", s.suggestions).putString("hidden", SettingsCodec.encodeHidden(s.hidden))
            .also { e -> SettingsCodec.extras(s).forEach { (k, v) -> e.putString("x.$k", v) } }.apply()
    }
    /** Starts the favourites over from what the phone would suggest. */
    suspend fun resetFavourites() { prefs.edit().remove("favs").apply(); load() }

    private val _favourites = MutableStateFlow<List<String>>(emptyList())
    val favourites: StateFlow<List<String>> = _favourites

    /** Second copies of apps, which live in a profile of their own. */
    private val twins = TwinApps(app)

    suspend fun load() = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        val list = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { HomeApp(it.activityInfo.packageName, it.loadLabel(pm).toString(), runCatching { pm.getPackageInfo(it.activityInfo.packageName, 0).firstInstallTime }.getOrDefault(0L), it.activityInfo.applicationInfo?.category ?: -1) }
            .distinctBy { it.pkg }.plus(twins.all()).distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
        _apps.value = list
        withContext(Dispatchers.Main) { watchWallpaper() }
        val saved = prefs.getString("favs", null)
        _favourites.value = if (saved != null) saved.split(',').filter { it.isNotBlank() && list.any { a -> a.pkg == it } }
            else LauncherMath.defaultFavourites(usage(), phoneDefaults(), list.map { it.pkg }.toSet(), app.packageName)
    }

    /** What is worth offering right now (see [NowSuggest]); read off the main thread. [shown]: apps already on the home screen, which are not offered again. */
    suspend fun now(shown: Set<String> = emptySet()): List<Now> = withContext(Dispatchers.IO) {
        val list = _apps.value
        val installed = list.map { it.pkg }.toSet()
        val labels = list.associate { it.pkg to it.label }
        runCatching { NowSuggest.suggest(NowReader.read(app, installed, habits), labels::get, shown) }.getOrDefault(emptyList())
    }

    fun act(id: String) = NowReader.act(app, id)

    /** What you did with earlier moments, and the facts the current one is picked from. */
    val moments = MomentStore(app)
    private val _momentFacts = MutableStateFlow<MomentFacts?>(null)
    val momentFacts: StateFlow<MomentFacts?> = _momentFacts
    private var momentsSeeded = false

    /** Reads what you're in the middle of, off the main thread. [drive] is what the home screen itself has noticed. */
    suspend fun refreshMoments(drive: DriveFacts?) {
        if (momentsSeeded) return
        val labels = _apps.value.associate { it.pkg to it.label }
        _momentFacts.value = withContext(Dispatchers.IO) { runCatching { MomentReader.read(app, labels, drive) }.getOrNull() }
    }

    internal fun seedMoments(facts: MomentFacts) { momentsSeeded = true; _momentFacts.value = facts }

    /** For previews and tests: a fixed set of apps instead of the phone's. */
    internal fun seed(apps: List<HomeApp>, favourites: List<String>) { _apps.value = apps; _favourites.value = favourites }

    /** How home was before (see [PastMath]). */
    internal val past = HomePast(app, who)
    /** Your home screens, when you have more than one. */
    internal val spaces = HomeSpaces(app, who).also { past.turn(it.book.value.now) }
    /** Which space came by itself just now, until it has been said. */
    internal val spaceCame = MutableStateFlow<String?>(null)
    internal fun spaceSigns() = java.time.LocalTime.now().let { SpaceSigns(it.hour * 60 + it.minute, spaces.car, if (People.guest(app)) null else (app as? app.ultimate.UltimateApp)?.takeIf { _ -> spaces.book.value.all.any { it.comes is Comes.At } }?.identitiesManager?.placeNow()) }
    internal fun addSpace(name: String): String? = synchronized(past) { SpaceMath.add(spaces.book.value, name, pastState())?.let { spaces.keep(it); Fresh.did(app, "spaces"); it.all.last().id } }
    /** Steps into another home: the one you leave is kept as it is now, and everything of the other comes at once. */
    internal fun goSpace(id: String): Boolean = synchronized(past) {
        past.see(pastState()); val b = SpaceMath.go(spaces.book.value, id, pastState()) ?: return@synchronized false
        spaces.keep(b); past.turn(id); wear(b.current!!.state); past.see(pastState()); tick(); true }
    internal fun removeSpace(id: String) = synchronized(past) { val b = spaces.book.value; val s = b.all.firstOrNull { it.id == id && id != b.now } ?: return@synchronized
        spaces.keep(SpaceMath.remove(b, id)); past.forget(id); HomeWidgets.get(app).letGo(SpaceMath.widgets(s.state) - spaces.book.value.all.filter { it.id != b.now }.flatMap { SpaceMath.widgets(it.state) }.toSet() - SpaceMath.widgets(pastState())) }
    /** Whether a space's moment began or ended. */
    internal fun lookSpaces() { val (b, to) = synchronized(past) { SpaceMath.look(spaces.book.value, spaceSigns()).also { spaces.keep(it.first) } }; if (to != null && goSpace(to)) spaceCame.value = b.all.first { it.id == to }.name }
    /** Everything that makes home what it is, as the strings it is kept as. Saved looks are left out: going back never takes one away. */
    internal fun pastState(): Map<String, String> { val s = _settings.value
        return mapOf("accent" to s.accent.name, "backdrop" to s.backdrop.name, "clock" to s.clock.name, "showDate" to "${s.showDate}", "railTicks" to "${s.railTicks}", "favsShown" to "${s.favouritesShown}", "suggestions" to "${s.suggestions}", "hidden" to SettingsCodec.encodeHidden(s.hidden)) +
            (SettingsCodec.extras(s) - "slots") + mapOf("favs" to (prefs.getString("favs", null) ?: HomePast.GUESSED), "dockPinned" to DockOrder.encode(_dockPinned.value), "dockHidden" to _dockHidden.value.sorted().joinToString(",")) + HomeWidgets.get(app).pastState() }
    /** Looks whether home changed. Never half way through [goBack]. */
    internal fun notePast() = synchronized(past) { past.see(pastState()) }
    /** The settings in [state]; what it doesn't know about stays as it is now. */
    internal fun settingsOf(state: Map<String, String>): LauncherSettings { val s = _settings.value
        val d = SettingsCodec.decode(state["accent"], state["backdrop"], state["clock"], state["showDate"] != "false", state["railTicks"] != "false", state["favsShown"]?.toIntOrNull() ?: s.favouritesShown, state["suggestions"] != "false", state["hidden"])
        return SettingsCodec.withExtras(s.copy(accent = d.accent, backdrop = d.backdrop, clock = d.clock, showDate = d.showDate, railTicks = d.railTicks, favouritesShown = d.favouritesShown, suggestions = d.suggestions, hidden = d.hidden)) { state[it] } }
    internal fun favouritesOf(state: Map<String, String>): List<String> = state["favs"]?.takeIf { it != HomePast.GUESSED }?.split(',')?.filter { it.isNotBlank() } ?: _favourites.value
    /** Puts home back how it was. How it is now goes on the list first. Returns how many widgets are gone for good. */
    internal fun goBack(p: PastHome): Int = synchronized(past) {
        past.see(pastState()); val lost = wear(p.state); past.see(pastState(), keep = true); Fresh.did(app, "past"); tick(); lost
    }
    /** Makes home be [old]. Returns how many of its widgets are gone. */
    private fun wear(old: Map<String, String>): Int {
        update { settingsOf(old) }
        old["favs"]?.takeIf { it != HomePast.GUESSED }?.let { f -> val have = _apps.value.mapTo(HashSet()) { it.pkg }; prefs.edit().putString("favs", f).apply(); _favourites.value = f.split(',').filter { it in have } }
        old["dockPinned"]?.let { setDockPinned(DockOrder.decode(it)) }
        old["dockHidden"]?.let { h -> _dockHidden.value = h.split(',').filter { it.isNotBlank() }.toSet(); prefs.edit().putString("dockHidden", h).apply() }
        return HomeWidgets.get(app).goBack(old)
    }

    fun setFavourites(pkgs: List<String>) { if (!prefs.contains("favs")) past.guessed(_favourites.value)
         _favourites.value = pkgs; prefs.edit().putString("favs", pkgs.joinToString(",")).apply() }
    fun toggleFavourite(pkg: String) = setFavourites(if (pkg in _favourites.value) _favourites.value - pkg else (_favourites.value + pkg).take(8))

    /** The icon, drawn at [px] once and cached. Null while it has not been drawn yet (call [loadIcon] off the main thread). */
    fun icon(pkg: String): ImageBitmap? = icons.get(pkg)
    suspend fun loadIcon(pkg: String, px: Int = 108): ImageBitmap? = icons.get(pkg) ?: withContext(Dispatchers.IO) {
        runCatching { (if (TwinMath.parse(pkg) != null) twins.icon(pkg, px)!! else app.packageManager.getApplicationIcon(pkg).toBitmap(px, px)).asImageBitmap() }.getOrNull()?.also { icons.put(pkg, it) }
    }

    /** "Not now" on a suggestion, or taking that back. */
    fun notNow(pkg: String, undo: Boolean = false) { habits.notNow(pkg, undo); if (!undo) Fresh.did(app, "notnow") }

    /** Where the finger was, so the app opens out of what you tapped. */
    internal val touched = TouchedAt()

    fun launch(pkg: String): Boolean {
        val twin = TwinMath.parse(pkg) != null
        val i = if (twin) Intent() else app.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        val ok = if (twin) twins.open(pkg, touched.opening()) else runCatching { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), touched.opening()); true }.getOrDefault(false)
        if (ok) runCatching { habits.record(pkg) }
        if (ok) runCatching { logOpen(pkg) }
        if (ok) { _recent.value = DesktopMath.pushRecent(_recent.value, pkg); prefs.edit().putString("recent", _recent.value.joinToString(",")).apply() }
        return ok
    }

    private fun start(i: Intent): Boolean = runCatching { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)

    /** The system's own picker for a new wallpaper (photos, live wallpapers, the phone's gallery). */
    fun changeWallpaper(): Boolean = start(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Change wallpaper"))

    /** Android's own settings app. */
    fun openSystemSettings(): Boolean = start(Intent(android.provider.Settings.ACTION_SETTINGS))

    /** Hands [query] to the phone's browser or search app. */
    fun webSearch(query: String, engine: SearchEngine = SearchEngine.Google): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        // For Google, the phone's own web-search handler first (the Google app shows its own results); not every phone has one, so anything else, or
        // that failing, opens the engine's results page in the browser, and if there is no browser either the owner is told rather than left wondering.
        if (engine == SearchEngine.Google && start(Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, q))) return true
        if (start(Intent(Intent.ACTION_VIEW, Uri.parse(engine.url(q))))) return true
        runCatching { android.widget.Toast.makeText(app, "Couldn't find a browser to search for \"$q\"", android.widget.Toast.LENGTH_LONG).show() }
        return false
    }

    /**
     * Pulls down the notification shade or quick settings, the way other launchers do: there is no public call for it, so this asks the
     * status bar service directly and does nothing if the phone's version doesn't allow it. Returns whether it worked.
     */
    fun pullShade(quickSettings: Boolean): Boolean = runCatching {
        val bar = app.getSystemService("statusbar")
        Class.forName("android.app.StatusBarManager").getMethod(if (quickSettings) "expandSettingsPanel" else "expandNotificationsPanel").invoke(bar)
        true
    }.getOrDefault(false)

    fun appInfo(pkg: String) { if (TwinMath.parse(pkg) != null) { twins.info(pkg); return }; runCatching { app.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.orSay(app) }

    /** Minutes of use over the last 14 days, when Usage access is allowed; empty otherwise (it is never asked for here). */
    private fun usage(): List<Pair<String, Long>> = runCatching {
        val um = app.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        um.queryAndAggregateUsageStats(now - 14L * 86_400_000, now).map { (k, v) -> k to v.totalTimeInForeground / 60_000 }
    }.getOrDefault(emptyList())

    // ---- the smart dock

    private val _dockHidden = MutableStateFlow(prefs.getString("dockHidden", null).orEmpty().split(',').filter { it.isNotBlank() }.toSet())
    /** Apps you asked the dock not to offer. */
    val dockHidden: StateFlow<Set<String>> = _dockHidden
    fun hideFromDock(pkg: String) { _dockHidden.value = _dockHidden.value + pkg; prefs.edit().putString("dockHidden", _dockHidden.value.joinToString(",")).apply() }
    private val _dockPinned = MutableStateFlow(DockOrder.decode(prefs.getString("dockPinned", null)))
    /** The apps you put in the dock yourself, in your order, ahead of the learned ones. */
    val dockPinned: StateFlow<List<String>> = _dockPinned
    fun setDockPinned(pkgs: List<String>) {
        val list = DockOrder.decode(DockOrder.encode(pkgs))
        _dockPinned.value = list; prefs.edit().putString("dockPinned", DockOrder.encode(list)).apply()
        if (list.any { it in _dockHidden.value }) { _dockHidden.value = _dockHidden.value - list.toSet(); prefs.edit().putString("dockHidden", _dockHidden.value.joinToString(",")).apply() }
    }
    fun pinToDock(pkg: String, at: Int = Int.MAX_VALUE) {
        val rest = _dockPinned.value - pkg
        setDockPinned(rest.toMutableList().apply { add(at.coerceIn(0, rest.size), pkg) })
    }
    fun unpinFromDock(pkg: String) = setDockPinned(_dockPinned.value - pkg)
    /** Into the dock and out of the favourites list, so it's in one place. */
    fun moveToDock(pkg: String) { pinToDock(pkg); if (pkg in _favourites.value) setFavourites(_favourites.value - pkg) }
    /** Whether the dock was left grown (icons with names and the search bar) or shrunk to a slim row. */
    fun dockOpen(): Boolean = prefs.getBoolean("dockOpen", true)
    fun setDockOpen(open: Boolean) { prefs.edit().putBoolean("dockOpen", open).apply() }
    fun resetDockHidden() { _dockHidden.value = emptySet(); prefs.edit().remove("dockHidden").apply() }

    @Synchronized private fun logOpen(pkg: String) {
        val log = DockRank.decodeLog(prefs.getString("dockLog", null)) + (pkg to System.currentTimeMillis())
        prefs.edit().putString("dockLog", DockRank.encodeLog(log)).apply()
    }

    /** Whether Usage access is allowed (then the dock also learns from apps opened elsewhere: the side key, notifications, recents). Never asked for here. */
    fun usageAllowed(): Boolean = usageForTests ?: runCatching {
        val ops = app.getSystemService(android.app.AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), app.packageName) == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** For previews and tests: pretend Usage access is (or isn't) allowed. */
    internal var usageForTests: Boolean? = null

    /** Android's page for Usage access, opened only from a tap. */
    fun openUsageAccess() { start(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

    private var eventsCache: Pair<Long, Map<String, List<Long>>>? = null
    /** When each app came to the front over the last two weeks, from Usage access; cached for five minutes. */
    private fun opensElsewhere(now: Long): Map<String, List<Long>>? {
        if (!usageAllowed()) return null
        eventsCache?.takeIf { now - it.first < 5 * 60_000L }?.let { return it.second }
        val um = app.getSystemService(UsageStatsManager::class.java) ?: return null
        val events = um.queryEvents(now - 14L * 86_400_000L, now)
        val list = ArrayList<Pair<String, Long>>()
        val e = android.app.usage.UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) list += e.packageName to e.timeStamp
        }
        val homes = runCatching { app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName } }.getOrDefault(emptyList())
        val opens = DockRank.opensFromEvents(list, (homes + app.packageName + "com.android.systemui").toSet())
        eventsCache = now to opens
        return opens
    }

    /** The smart dock: apps you open, best first, leaving out [exclude] (the favourites already on screen). Off the main thread. */
    suspend fun dock(exclude: Set<String>): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val own = DockRank.decodeLog(prefs.getString("dockLog", null)).groupBy({ it.first }, { it.second })
            // Usage history when it has something; our own record of opens otherwise (fresh access, or a quiet phone).
            val opens = opensElsewhere(now)?.takeIf { it.isNotEmpty() } ?: own
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val installed = _apps.value.map { it.pkg }.toSet() - _settings.value.hidden
            DockRank.rank(opens, installed, exclude + _dockHidden.value + app.packageName, now, hour)
        }.getOrDefault(emptyList())
    }

    /** The phone's own dialer, messages, camera and browser, whichever apps those are on this phone. */
    private fun phoneDefaults(): List<String> {
        val pm = app.packageManager
        fun of(i: Intent) = runCatching { pm.resolveActivity(i, 0)?.activityInfo?.packageName }.getOrNull()?.takeIf { it != "android" }
        return listOfNotNull(
            of(Intent(Intent.ACTION_DIAL)),
            runCatching { Telephony.Sms.getDefaultSmsPackage(app) }.getOrNull(),
            of(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
            of(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))),
            of(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)),
        )
    }
}
