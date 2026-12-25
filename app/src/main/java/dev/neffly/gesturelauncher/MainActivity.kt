package dev.neffly.gesturelauncher

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import com.skydoves.balloon.Balloon
import dev.neffly.gesturelauncher.crash.SafeModeActivity
import dev.neffly.gesturelauncher.data.CalendarRepository
import dev.neffly.gesturelauncher.data.DayEvent
import dev.neffly.gesturelauncher.data.GestureMapping
import dev.neffly.gesturelauncher.data.GestureStore
import dev.neffly.gesturelauncher.data.LaunchStyle
import dev.neffly.gesturelauncher.data.PieStore
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.data.anyMultiStroke
import dev.neffly.gesturelauncher.data.maxExpectedSubStrokes
import dev.neffly.gesturelauncher.data.toPt
import dev.neffly.gesturelauncher.data.toTemplates
import dev.neffly.gesturelauncher.drawer.AppInfo
import dev.neffly.gesturelauncher.drawer.AppRepository
import dev.neffly.gesturelauncher.drawer.IconCache
import dev.neffly.gesturelauncher.launch.UnrequestedHomeLaunch
import dev.neffly.gesturelauncher.notes.NotesPage
import dev.neffly.gesturelauncher.onboarding.Backdrop
import dev.neffly.gesturelauncher.onboarding.HomeTour
import dev.neffly.gesturelauncher.onboarding.Placement
import dev.neffly.gesturelauncher.onboarding.TourBalloon
import dev.neffly.gesturelauncher.onboarding.TourCard
import dev.neffly.gesturelauncher.settings.GestureActionChooserActivity
import dev.neffly.gesturelauncher.settings.PieAppsActivity
import dev.neffly.gesturelauncher.settings.isDefaultLauncher
import dev.neffly.gesturelauncher.ui.BaseActivity
import dev.neffly.gesturelauncher.ui.DockStrip
import dev.neffly.gesturelauncher.ui.FontEngine
import dev.neffly.gesturelauncher.ui.GestureCanvasView
import dev.neffly.gesturelauncher.ui.PageDotsView
import dev.neffly.gesturelauncher.ui.PieMenuView
import dev.neffly.gesturelauncher.ui.StaticPagesAdapter
import dev.neffly.gesturelauncher.ui.overrideNextTransition
import dev.neffly.gesturelauncher.unistroke.GestureTemplate
import dev.neffly.gesturelauncher.unistroke.OneDollarRecognizer
import dev.neffly.gesturelauncher.voice.PushToTalk
import dev.neffly.gesturelauncher.widgets.WidgetPage
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home screen: up to three pages over the system wallpaper, under the home page's dock.
 *
 * The middle page is home proper — a gesture canvas confined to its lower ~70%, with a
 * non-drawable clock + today's-events zone above. Left of it is the widgets page, right of it the
 * notes page, each of which the user can turn off. The dock is the search button in one corner and, beside it, a strip that turns the
 * pages when dragged and is push-to-talk when held ([DockStrip], [PushToTalk]); on the two side pages
 * a swipe anywhere turns them, and on the home page a horizontal swipe is a stroke, so the pager
 * takes no touch there. The dock is rendered independently of the recognizer.
 */
open class MainActivity : BaseActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var sidePageBack: OnBackPressedCallback
    private lateinit var dock: View
    private lateinit var dockStrip: PageDotsView
    private lateinit var searchButton: ImageButton
    /** Null while the user has that page turned off. */
    private var widgetPage: WidgetPage? = null

    /** The launch that created this instance, until the first onStart has judged it — see
     *  [declineIfUnrequested]. */
    private var createdWith: Intent? = null
    private var notesPage: NotesPage? = null

    /** Which side pages this screen was built with — compared on resume, see [onResume]. */
    private var builtWithWidgets = false
    private var builtWithNotes = false

    /** Positions in the pager, which depend on which side pages are on. -1 for notes when off. */
    private var pageHome = 0
    private var pageNotes = -1
    private var pageWidgets = -1
    private lateinit var pushToTalk: PushToTalk

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var canvas: GestureCanvasView
    private lateinit var pie: PieMenuView
    /** What [pie] is showing, by ring position — what [PieMenuView.onPick] indexes into. */
    private var pieApps: List<AppInfo> = emptyList()
    /** The load behind [pieApps]; a newer one cancels it, so a slow, stale load can't land last. */
    private var pieLoad: Job? = null
    private lateinit var eventsContainer: LinearLayout

    /** Every view on this screen that draws touch feedback — see [clearFrozenTapFeedback]. */
    private lateinit var tappableWidgets: List<View>
    private lateinit var canvasFrame: View
    private lateinit var tour: HomeTour
    /** The "no gestures yet" pop-up a stroke on an empty canvas brings up; one at a time. */
    private var emptyCanvasHint: Balloon? = null
    private lateinit var recognitionHint: TextView
    private lateinit var batteryIcon: ImageView
    private lateinit var batteryLevel: TextView

    /** Preprocessed templates + id->mapping lookup, rebuilt whenever gestures may have changed. */
    private var templates: List<GestureTemplate> = emptyList()
    private var mappingsById: Map<String, GestureMapping> = emptyMap()

    private val requestCalendar =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // The permission dialog only pauses this screen, so onStart — where the observer is
            // normally hooked up — won't run again until the next Home press; without this the
            // list would show once and then stop following calendar edits.
            if (granted) { watchCalendar(); refreshEvents() } else openCalendar()
        }

    private val heartbeat = Runnable {
        // Ran 10s without crashing -> clear the crash counter so one-offs don't accumulate.
        Prefs.resetCrashCount(this)
    }

    // Today's-events cache: the home screen resumes on every unlock/Home press, and requerying
    // the calendar provider each time is the hottest lifecycle path on the device. Cached with a
    // short TTL + day stamp; the ContentObserver below invalidates on actual calendar changes.
    private var eventsCache: List<DayEvent>? = null
    private var eventsCacheAtMillis = 0L
    private var eventsCacheDay = -1L

    /** The query in flight, cancelled by the next: a slow one finishing after a newer one would
     *  otherwise cache what it read before the change, and serve it for the whole TTL. */
    private var eventsLoad: Job? = null

    /** The lines currently in [eventsContainer], so a resume that would draw the same rows
     *  again doesn't rebuild the views — this runs on every Home press. */
    private var renderedRows: List<String> = emptyList()

    /** Last battery state drawn, as (percent, charging). ACTION_BATTERY_CHANGED also fires for
     *  voltage and temperature, every few seconds on a charger, and none of those move the
     *  indicator. */
    private var renderedBattery: Pair<Int, Boolean>? = null

    /** ACTION_BATTERY_CHANGED is only delivered to receivers registered at runtime, so the
     *  indicator beside the date is driven from here rather than from the manifest. */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = showBattery(intent)
    }

    private var calendarWatched = false

    /** A sync touches the provider once per row it writes, so a burst of these arrives for one
     *  logical change; the forced re-query is coalesced to the end of the burst. */
    private val calendarChanged = Runnable { refreshEvents(force = true) }

    private val calendarObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            handler.removeCallbacks(calendarChanged)
            handler.postDelayed(calendarChanged, CALENDAR_DEBOUNCE_MILLIS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createdWith = intent

        if (handOffToHomeIfDefault()) return

        // Safety net: after repeated crashes, don't render the gesture canvas at all.
        if (Prefs.shouldEnterSafeMode(this)) {
            // Onto the safe-mode screen already in this task, if there is one: every Home press
            // lands here again, and would otherwise stack another for Back to wade through.
            startActivity(
                Intent(this, SafeModeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            finish()
            return
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        // A launcher home screen stays put on Back — but a side page goes back to home first.
        // Opened from the app icon this is an ordinary app, and Back on the home page leaves it,
        // so there the callback stands only while a side page shows (see onPageSelected) and the
        // system's own Back, predictive animation included, handles the home page. Registered
        // via the dispatcher (not an onBackPressed override) so predictive back on Android 14+
        // sees it too.
        sidePageBack = onBackPressedDispatcher.addCallback(this, enabled = this is HomeActivity) {
            if (pager.currentItem != pageHome) pager.setCurrentItem(pageHome, true)
        }

        val inflater = LayoutInflater.from(this)
        pager = findViewById(R.id.homePager)
        dock = findViewById(R.id.homeDock)
        builtWithWidgets = Prefs.widgetsPage(this)
        builtWithNotes = Prefs.notesPage(this)
        val widgets = if (builtWithWidgets) inflater.inflate(R.layout.page_widgets, pager, false) else null
        val home = inflater.inflate(R.layout.page_home, pager, false)
        val notes = if (builtWithNotes) inflater.inflate(R.layout.page_notes, pager, false) else null
        val pages = listOfNotNull(widgets, home, notes)
        pageHome = pages.indexOf(home)
        pageNotes = notes?.let { pages.indexOf(it) } ?: -1
        pageWidgets = widgets?.let { pages.indexOf(it) } ?: -1
        // Built after setContentView, so the pass BaseActivity makes over the content view never
        // saw them; without this the clock, the battery and the notes keep the system font.
        pages.forEach { FontEngine.applyTo(it) }
        setUpPager(pages)
        widgetPage = widgets?.let { WidgetPage(this, it) }
        notesPage = notes?.let { NotesPage(this, it) }

        canvas = home.findViewById(R.id.gestureCanvas)
        canvas.autoClearMillis = 180L
        // The page runs down to the navigation bar, and the dock always sits the dock gap above
        // that edge whatever the navigation mode — so a fixed margin clears it. The extra strip
        // above the dock is room for a sideways swipe to turn the pages without drawing.
        canvasFrame = home.findViewById(R.id.canvasFrame)
        canvasFrame.updateLayoutParams<LinearLayout.LayoutParams> {
            bottomMargin = dp(DOCK_GAP_DP) + dock.layoutParams.height + dp(CANVAS_SWIPE_STRIP_DP)
        }
        canvas.onStroke = { points, subStrokes -> onHomeStroke(points, subStrokes.size) }
        pie = home.findViewById(R.id.pieMenu)
        pie.onPick = { index -> pieApps.getOrNull(index)?.let(::launchFromPie) }
        pie.onEmpty = { showEmptyCanvasHint() }

        recognitionHint = home.findViewById(R.id.recognitionHint)
        eventsContainer = home.findViewById(R.id.eventsContainer)
        batteryIcon = home.findViewById(R.id.batteryIcon)
        batteryLevel = home.findViewById(R.id.batteryLevel)

        // Keep the pages below the status bar and above the navigation bar — or above the
        // keyboard the notes page opens, which is when the note box, and only it, sits on the
        // keyboard: the dock stays put underneath it, and the room the notes page keeps clear
        // for the dock is given back to the list. The dock itself stays clear of the bar by a
        // fixed gap whichever navigation mode the device is in.
        val root = findViewById<View>(R.id.homeRoot)
        val notesDockClearance = notes?.paddingBottom ?: 0
        val voiceCaption = findViewById<TextView>(R.id.voiceCaption)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val keyboard = ime > bars.bottom
            pager.updatePadding(top = bars.top, bottom = if (keyboard) ime else bars.bottom)
            notes?.updatePadding(bottom = if (keyboard) dp(NOTES_KEYBOARD_GAP_DP) else notesDockClearance)
            val dockMargin = bars.bottom + dp(DOCK_GAP_DP)
            val params = dock.layoutParams as FrameLayout.LayoutParams
            if (params.bottomMargin != dockMargin) {
                params.bottomMargin = dockMargin
                dock.layoutParams = params
                voiceCaption.updateLayoutParams<FrameLayout.LayoutParams> {
                    bottomMargin = dockMargin + params.height + dp(VOICE_CAPTION_GAP_DP)
                }
            }
            insets
        }

        // The two lines of the clock widget go to the two apps they are actually about: the date
        // (and the events under it) to the calendar, the time to the clock. The column that stacks
        // them is no longer a single target — see the layout.
        val dateRow = home.findViewById<View>(R.id.dateRow)
        val clockTime = home.findViewById<View>(R.id.clockTime)
        // The date opens the calendar outright. The events list below it is the one that asks for
        // the permission, because the permission is what fills *it* — being made to grant calendar
        // access just to open the calendar app would be a toll on the wrong gate.
        dateRow.setOnClickListener { openCalendar() }
        clockTime.setOnClickListener { openClock() }
        eventsContainer.setOnClickListener {
            if (hasCalendarPermission()) openCalendar()
            else requestCalendar.launch(Manifest.permission.READ_CALENDAR)
        }

        // Tap searches, long-press browses. The compact floating window is the same one the power
        // button opens, so search behaves identically wherever it's reached from; the full drawer
        // stays one long-press away for browsing A-Z and for the per-app actions (alias, uninstall,
        // shortcuts) that only live there. The drawer is also the guaranteed way in when the
        // overlay is switched off, which is why that case falls back to it rather than doing
        // nothing — this button must never be a dead end.
        searchButton = findViewById(R.id.searchButton)
        searchButton.setOnClickListener {
            GestureActionDispatcher.openSearch(this)
        }
        searchButton.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            GestureActionDispatcher.openDrawer(this)
            true
        }
        dockStrip = findViewById(R.id.dockStrip)
        // A lone home page has nothing to tell apart, so no dots.
        dockStrip.count = if (pages.size > 1) pages.size else 0
        dockStrip.position = pageHome.toFloat()
        pushToTalk = PushToTalk(this, voiceCaption)
        DockStrip(
            dockStrip, pager,
            canHold = { Prefs.voiceEnabled(this) },
            onHold = pushToTalk::press,
            onRelease = pushToTalk::lift
        )
        placeSearch()
        showDock(pager.currentItem, animate = false)
        // Only for a new screen: a recreated one still holds the intent it was first opened with.
        // After the dock is set up, which the page change touches.
        if (savedInstanceState == null) pager.setCurrentItem(requestedPage(intent), false)

        tappableWidgets = listOf(dateRow, clockTime, eventsContainer, searchButton)

        tour = HomeTour(
            this,
            canvasFrame = canvasFrame,
            searchButton = searchButton,
            dockStrip = dockStrip,
            clockPanel = home.findViewById(R.id.widgetPanel),
            showHomePage = { if (pager.currentItem != pageHome) pager.setCurrentItem(pageHome, false) },
        )
    }

    /** Rotation and window resizes don't recreate this screen (see the manifest), so a tour step
     *  open over the old layout has to be moved to where its control now is. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::tour.isInitialized) return
        tour.relayout()
        widgetPage?.relayoutTour()
        notesPage?.relayoutTour()
    }

    /**
     * Puts the search disc in the corner the setting names. The strip runs the whole dock
     * underneath it, so its dots stay centred on the screen — over the home button — whichever
     * corner the disc is in; the disc takes the touches that land on it, and the rest of the
     * strip is the drag-and-hold area. Applied on every resume: the setting is changed on
     * a screen over this one.
     */
    private fun placeSearch() {
        val gravity = if (Prefs.searchOnLeft(this)) Gravity.START else Gravity.END
        val params = searchButton.layoutParams as FrameLayout.LayoutParams
        if (params.gravity == gravity) return
        params.gravity = gravity
        searchButton.layoutParams = params
    }

    /**
     * The pages, all kept alive: the widgets keep updating and the note box keeps its draft
     * while another page is in front. A swipe turns the pages anywhere but on the gesture canvas,
     * which keeps its strokes from the pager itself (see GestureCanvasView).
     */
    private fun setUpPager(pages: List<View>) {
        pager.adapter = StaticPagesAdapter(pages)
        // ViewPager2 takes no limit below 1, and a lone home page has no neighbours to keep.
        if (pages.size > 1) pager.offscreenPageLimit = pages.size - 1
        pager.setCurrentItem(pageHome, false)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                dockStrip.position = position + positionOffset
            }

            override fun onPageSelected(position: Int) {
                sidePageBack.isEnabled = this@MainActivity is HomeActivity || position != pageHome
                showDock(position, animate = true)
                if (position != pageNotes) hideKeyboard()
            }

            // Once the page has come to rest, not on selection: a tip measures where its control
            // is, and mid-settle that is still sliding.
            override fun onPageScrollStateChanged(state: Int) {
                if (state != ViewPager2.SCROLL_STATE_IDLE) return
                when (pager.currentItem) {
                    pageWidgets -> widgetPage?.showTourIfDue()
                    pageNotes -> notesPage?.showTourIfDue()
                }
            }
        })
    }

    /**
     * The strip and its dots stay on every page — they are how the pages are told apart. The
     * search disc belongs to the home page: on a side page it would only sit over the widgets
     * and notes, so it fades out — and stops taking touches — there and comes back on return.
     */
    private fun showDock(page: Int, animate: Boolean) {
        val home = page == pageHome
        searchButton.animate().cancel()
        if (!animate) {
            searchButton.alpha = if (home) 1f else 0f
            searchButton.visibility = if (home) View.VISIBLE else View.INVISIBLE
            return
        }
        if (home) searchButton.visibility = View.VISIBLE
        searchButton.animate()
            .alpha(if (home) 1f else 0f)
            .setDuration(DOCK_FADE_MS)
            .withEndAction { if (!home) searchButton.visibility = View.INVISIBLE }
            .start()
    }

    /** Asked of the window, not of the focused view: by the time a page change reports in, the
     *  note box can already have lost focus while the keyboard it opened is still up. */
    private fun hideKeyboard() {
        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        currentFocus?.clearFocus()
    }

    /** Home, pressed while on a side page, comes back to the home page — as any launcher does. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (declineIfUnrequested(intent)) return
        if (!::pager.isInitialized) return
        val page = requestedPage(intent)
        if (pager.currentItem != page) pager.setCurrentItem(page, true)
    }

    /** The notes page for a tap on a pinned note's notification, home for anything else. */
    private fun requestedPage(intent: Intent): Int {
        val notes = notesRequested || intent.getBooleanExtra(EXTRA_SHOW_NOTES, false)
        notesRequested = false
        return if (notes && pageNotes >= 0) pageNotes else pageHome
    }

    /**
     * The system launcher starts HOME right after a floating window opens; when it does, give the
     * app underneath its screen back. See UnrequestedHomeLaunch.
     *
     * Judged on the launch's own intent, which is what tells a Home key press apart — so from
     * onNewIntent when this screen is brought back (onStart runs before the new intent arrives),
     * and from the first onStart when it was created by the launch.
     */
    private fun declineIfUnrequested(launch: Intent): Boolean {
        val unrequested = UnrequestedHomeLaunch.consume(launch)
        if (unrequested) moveTaskToBack(true)
        return unrequested
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        // A widget's configuration screen can only report back this way — see WidgetPage.
        widgetPage?.onActivityResult(requestCode, resultCode)
    }


    /**
     * Drops any touch feedback that the tap which left this screen froze part-way.
     *
     * A ripple's exit is a RenderThread animation. When the tap starts another activity, this
     * window is hidden before that animation can finish, and coming back through recents shows the
     * drawable still parked in its pressed state — which is why a tap on the clock left a disc
     * sitting over the widget until something else was tapped to clear it. Clearing the pressed
     * flag and jumping the drawables to their current state is exactly what that extra tap did.
     *
     * Run on resume and again when the window takes focus, rather than on pause: those are the two
     * moments before the frame the artifact would otherwise be visible in, and they are not the
     * same moment. onResume can land while the window is still focusless — coming back from the
     * quick-search overlay is the case that showed it — and feedback that settles in that gap
     * outlives the clear there. Doing both is idempotent and costs a walk of four views.
     */
    private fun clearFrozenTapFeedback() {
        for (view in tappableWidgets) {
            view.isPressed = false
            view.jumpDrawablesToCurrentState()
        }
    }

    override fun onStart() {
        super.onStart()
        createdWith?.let { declineIfUnrequested(it) }
        createdWith = null
        // Sticky broadcast: registering hands back the current battery state immediately, so the
        // indicator is already correct on the first frame instead of blank until the next change.
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.let { showBattery(it) }
        watchCalendar()
        widgetPage?.onStart()
    }

    override fun onStop() {
        super.onStop()
        pushToTalk.cancel()
        widgetPage?.onStop()
        unwatchCalendar()
        runCatching { unregisterReceiver(batteryReceiver) }
    }

    /** Refreshes when an event is added/changed from another app while home is visible. A no-op
     *  without the permission, and idempotent, so it can be called from onStart and from the
     *  permission grant alike. */
    private fun watchCalendar() {
        if (calendarWatched || !hasCalendarPermission()) return
        contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, calendarObserver)
        calendarWatched = true
    }

    private fun unwatchCalendar() {
        handler.removeCallbacks(calendarChanged)
        if (!calendarWatched) return
        runCatching { contentResolver.unregisterContentObserver(calendarObserver) }
        calendarWatched = false
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) clearFrozenTapFeedback()
    }

    /**
     * When opened through the app icon ([MainActivity]) while this app is already the default
     * launcher, hand off to [HomeActivity] in the system HOME task and drop this standard task
     * from recents so the user doesn't end up with two live copies of the home screen.
     */
    private fun handOffToHomeIfDefault(): Boolean {
        if (this is HomeActivity || !isDefaultLauncher()) return false
        notesRequested = intent.getBooleanExtra(EXTRA_SHOW_NOTES, false)
        startActivity(homeIntent(this))
        finishAndRemoveTask()
        return true
    }

    override fun onResume() {
        super.onResume()
        if (handOffToHomeIfDefault()) return
        // The pages are switched on and off in settings, over this screen. Rebuilding is rare
        // enough that recreating is simpler than adding and removing pages in place.
        if (Prefs.widgetsPage(this) != builtWithWidgets || Prefs.notesPage(this) != builtWithNotes) {
            recreate()
            return
        }
        clearFrozenTapFeedback()
        placeSearch()
        applyLaunchStyle()
        refreshEvents()
        widgetPage?.refresh()
        notesPage?.refresh()
        tour.onResume()
        // Start (or restart) the "healthy" heartbeat.
        handler.removeCallbacks(heartbeat)
        handler.postDelayed(heartbeat, 10_000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(heartbeat)
    }

    override fun onDestroy() {
        // Safe mode finishes from onCreate before anything below was built.
        if (::pushToTalk.isInitialized) pushToTalk.destroy()
        super.onDestroy()
    }

    // --- launching ---------------------------------------------------------

    /** Shows the surface for the chosen launch style and loads what it launches. Run on every
     *  resume: the style, the gestures and the pie are all edited in settings, over this screen. */
    private fun applyLaunchStyle() {
        val usePie = Prefs.launchStyle(this) == LaunchStyle.PIE
        canvas.isVisible = !usePie
        pie.isVisible = usePie
        if (usePie) {
            hideRecognitionHint()
            canvas.clearStroke()
            refreshPie()
        } else {
            rebuildTemplates()
        }
    }

    private fun refreshPie() {
        pie.haptics = Prefs.hapticFeedback(this)
        pie.iconDp = Prefs.pieIconDp(this)
        val components = PieStore.all(this)
        pieLoad?.cancel()
        pieLoad = lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) {
                val apps = PieStore.resolve(components, AppRepository.load(this@MainActivity))
                apps to apps.map { PieMenuView.Item(it.label, IconCache.load(this@MainActivity, it)) }
            }
            pieApps = items.first
            pie.items = items.second
        }
    }

    private fun launchFromPie(app: AppInfo) {
        confirmLaunchHaptic(pie)
        AppRepository.launch(this, app)
    }

    /** Instant confirmation that something is happening — the app window (or whatever else the
     *  gesture does) can take a beat to appear. */
    private fun confirmLaunchHaptic(view: View) {
        if (!Prefs.hapticFeedback(this)) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.VIRTUAL_KEY
        )
    }

    // --- gestures ---------------------------------------------------------

    private fun rebuildTemplates() {
        val mappings = GestureStore.all(this)
        mappingsById = mappings.associateBy { it.id }
        templates = mappings.toTemplates()
        // Only pay the pen-lift gap-timeout once a multi-stroke gesture actually exists, and
        // finalize early once a session reaches the largest trained sub-stroke count — there's
        // nothing more to wait for beyond it.
        canvas.multiStrokeGapMillis =
            if (mappings.anyMultiStroke()) GestureCanvasView.MULTI_STROKE_GAP_MILLIS else 0L
        canvas.maxExpectedSubStrokes = mappings.maxExpectedSubStrokes()
    }

    private fun onHomeStroke(points: List<android.graphics.PointF>, subStrokeCount: Int) {
        val pts = points.toPt()
        // Not long/deliberate enough to be a real attempt — stay silent (no hint, no haptic), the
        // trail just auto-clears. Only strokes past this floor are treated as "the user tried to
        // draw something" for the purposes of the hints below.
        if (!OneDollarRecognizer.isStrokeUsable(pts)) return
        if (templates.isEmpty()) {
            showEmptyCanvasHint()
            return
        }

        val result = OneDollarRecognizer.recognize(pts, templates, subStrokeCount)
        val threshold = Prefs.matchThreshold(this)
        val mapping = result.name?.let { mappingsById[it] }
        if (mapping != null && result.score >= threshold) {
            hideRecognitionHint()
            confirmLaunchHaptic(canvas)
            GestureActionDispatcher.perform(this, mapping)
        } else {
            showRecognitionHint()
        }
    }

    /**
     * Someone drew with nothing to match, or touched an empty pie: rather than a sentence parked on
     * the home screen for good, a pop-up at the moment it matters, with the way to fill it.
     */
    private fun showEmptyCanvasHint() {
        if (tour.isShowing || emptyCanvasHint?.isShowing == true) return
        val usePie = Prefs.launchStyle(this) == LaunchStyle.PIE
        emptyCanvasHint = TourBalloon.show(
            this,
            canvasFrame,
            Placement.CENTER,
            Backdrop.NONE,
            TourCard(
                title = getText(if (usePie) R.string.empty_pie_title else R.string.empty_canvas_title),
                body = getText(if (usePie) R.string.empty_pie_body else R.string.empty_canvas_body),
                primary = TourCard.Action(getText(if (usePie) R.string.pie_add_apps else R.string.tour_add_gesture)) {
                    if (usePie) {
                        startActivity(Intent(this, PieAppsActivity::class.java))
                    } else {
                        startActivity(Intent(this, GestureActionChooserActivity::class.java))
                        overrideNextTransition()
                    }
                },
                secondary = TourCard.Action(getText(R.string.tour_not_now)) {},
            ),
        )
    }

    private fun showRecognitionHint() {
        recognitionHint.text = getString(R.string.gesture_not_recognized)
        recognitionHint.visibility = View.VISIBLE
        handler.removeCallbacks(hideHintRunnable)
        handler.postDelayed(hideHintRunnable, RECOGNITION_HINT_MILLIS)
    }

    private fun hideRecognitionHint() {
        handler.removeCallbacks(hideHintRunnable)
        recognitionHint.visibility = View.GONE
    }

    private val hideHintRunnable = Runnable { recognitionHint.visibility = View.GONE }

    // --- calendar widget --------------------------------------------------

    private fun hasCalendarPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    private fun refreshEvents(force: Boolean = false) {
        if (!hasCalendarPermission()) {
            renderRows(listOf(getString(R.string.enable_calendar)))
            return
        }
        val now = System.currentTimeMillis()
        val today = dayStamp()
        val cached = eventsCache
        if (!force && cached != null && eventsCacheDay == today &&
            now - eventsCacheAtMillis < EVENTS_TTL_MILLIS
        ) {
            renderEvents(cached)
            return
        }
        eventsLoad?.cancel()
        eventsLoad = lifecycleScope.launch {
            val events = withContext(Dispatchers.IO) { CalendarRepository.todaysEvents(this@MainActivity) }
            eventsCache = events
            eventsCacheAtMillis = System.currentTimeMillis()
            eventsCacheDay = today
            renderEvents(events)
        }
    }

    /** Year*1000 + day-of-year — cheap "is it still the same day" stamp for the events cache. */
    private fun dayStamp(): Long {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR)
    }

    /**
     * Shows what is left of the day, not the whole of it.
     *
     * The widget is a fixed-height zone, so without this an afternoon glance is a screenful of
     * things that already happened while the next meeting sits below the fold. An event still
     * running counts as ahead — it is the one most worth seeing — and an all-day event spans the day by definition, so
     * neither is filtered out.
     *
     * Filtered here rather than in the query so the five-minute cache stays useful: every resume
     * re-renders against the current time without going back to the calendar provider.
     */
    private fun renderEvents(events: List<DayEvent>) {
        val now = System.currentTimeMillis()
        val remaining = events.filter { it.allDay || it.end > now }
        if (remaining.isEmpty()) {
            // A day whose events are all behind us isn't a day with no events — saying so would be
            // wrong for anyone checking after their last meeting.
            val empty = if (events.isEmpty()) R.string.no_events_today else R.string.no_events_left
            renderRows(listOf(getString(empty)))
            return
        }
        val timeFmt = DateFormat.getTimeFormat(this)
        renderRows(remaining.map { e ->
            val time = if (e.allDay) getString(R.string.all_day) else timeFmt.format(Date(e.begin))
            "$time   ${e.title}"
        })
    }

    /**
     * Builds the today's-events rows: an accent tick, then the line itself. The first row is the
     * next thing happening and is drawn brightest, with the rest stepped back — the same ordering
     * cue the clock design uses, and cheaper to read at a glance than identical lines.
     */
    private fun renderRows(lines: List<String>) {
        if (lines == renderedRows && eventsContainer.childCount == lines.size) return
        renderedRows = lines
        eventsContainer.removeAllViews()
        lines.forEachIndexed { index, line ->
            val leading = index == 0
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(3), 0, dp(3))
            }
            val tick = View(this).apply {
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_event_bar)
                alpha = if (leading) 0.7f else 0.4f
            }
            row.addView(tick, LinearLayout.LayoutParams(dp(3), dp(14)))

            val tv = TextView(this).apply {
                text = line
                // White-on-shadow in both themes, matching the clock above — these rows are
                // drawn straight over the wallpaper, so they can't follow the app theme.
                // See the note on wallpaper_overlay_text in res/values/colors.xml.
                setTextColor(
                    ContextCompat.getColor(this@MainActivity, R.color.wallpaper_overlay_text)
                )
                alpha = if (leading) 0.82f else 0.62f
                textSize = 13f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setShadowLayer(
                    10f, 0f, 0f,
                    ContextCompat.getColor(this@MainActivity, R.color.wallpaper_overlay_shadow)
                )
                gravity = Gravity.CENTER_VERTICAL
                // Built in code, so it never passes through the activity's pass over its content
                // view — without this the event rows keep the system font while the clock above
                // them changes.
                FontEngine.applyToSelf(this)
            }
            row.addView(
                tv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(10) }
            )

            eventsContainer.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // --- battery indicator ------------------------------------------------

    /** Renders the charge from an ACTION_BATTERY_CHANGED intent; hides the pair if it has none. */
    private fun showBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) {
            renderedBattery = null
            batteryIcon.visibility = View.GONE
            batteryLevel.visibility = View.GONE
            return
        }
        val percent = (level * 100f / scale).roundToInt().coerceIn(0, 100)
        // EXTRA_STATUS rather than EXTRA_PLUGGED: a phone can be plugged in and not charging
        // (dock, full battery, charge-limit modes), and the bolt should mean "current is going
        // in". FULL counts — that is what a charger reports once it stops topping up.
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val state = percent to charging
        // setText always relayouts the row, even for the same text — so unchanged is skipped here.
        if (state == renderedBattery) return
        renderedBattery = state

        batteryIcon.visibility = View.VISIBLE
        batteryLevel.visibility = View.VISIBLE
        // The fill layer is clipped horizontally over the battery's cavity: level 10000 = full.
        // setImageResource is a no-op when the drawable is already the one asked for, so this
        // runs on every battery broadcast without re-inflating anything. The level goes on after,
        // since swapping the drawable is what the level applies to.
        batteryIcon.setImageResource(
            if (charging) R.drawable.battery_indicator_charging else R.drawable.battery_indicator
        )
        batteryIcon.setImageLevel(percent * 100)
        batteryLevel.text = getString(R.string.battery_level, percent)
        // The icon is decorative (see the layout), so the state it carries has to reach a screen
        // reader through the label beside it.
        batteryLevel.contentDescription =
            if (charging) getString(R.string.battery_level_charging, percent) else null
    }

    private fun openClock() {
        // 1) Standard "show alarms" intent (works on most devices).
        val showAlarms = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(showAlarms); true }.getOrDefault(false)) return

        // 2) Fallback: launch a known clock package directly (visible via the LAUNCHER query).
        //    Covers OEMs (e.g. Xiaomi/HyperOS "com.android.deskclock") where the intent above is
        //    blocked by package visibility.
        for (pkg in CLOCK_PACKAGES) {
            val launch = packageManager.getLaunchIntentForPackage(pkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch != null && runCatching { startActivity(launch); true }.getOrDefault(false)) return
        }
        Toast.makeText(this, R.string.no_clock_app, Toast.LENGTH_SHORT).show()
    }

    private fun openCalendar() {
        val uri = ContentUris.appendId(
            CalendarContract.CONTENT_URI.buildUpon().appendPath("time"),
            System.currentTimeMillis()
        ).build()
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(intent) }.isFailure) {
            Toast.makeText(this, R.string.calendar_app_missing, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        /** Set on the launch from a pinned note's notification, to land on the notes page. */
        const val EXTRA_SHOW_NOTES = "show_notes"

        /** Carries that across the hand-off to the home task: Android takes the extras off a
         *  HOME intent sent by an app. */
        private var notesRequested = false

        /**
         * Returns to whichever entry point owns the current session: the system HOME task
         * ([HomeActivity]) when this app is the default launcher, or the app-icon task
         * ([MainActivity]) otherwise.
         */
        fun homeIntent(context: Context): Intent =
            if (context.isDefaultLauncher()) {
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } else {
                Intent(context, MainActivity::class.java)
            }

        private const val DOCK_FADE_MS = 180L
        /** Between the dock and the navigation bar (or the gesture strip). */
        private const val DOCK_GAP_DP = 24
        /** Between the note box and the keyboard, while the keyboard is up. */
        private const val NOTES_KEYBOARD_GAP_DP = 8
        /** Between the gesture canvas and the dock: room for a sideways swipe to turn the pages. */
        private const val CANVAS_SWIPE_STRIP_DP = 32
        /** Between the dock and the push-to-talk caption above it. */
        private const val VOICE_CAPTION_GAP_DP = 12

        private const val EVENTS_TTL_MILLIS = 5 * 60_000L
        private const val CALENDAR_DEBOUNCE_MILLIS = 500L
        private const val RECOGNITION_HINT_MILLIS = 1200L

        /** Known clock/alarm packages, tried in order when ACTION_SHOW_ALARMS can't be dispatched. */
        private val CLOCK_PACKAGES = listOf(
            "com.android.deskclock",        // AOSP / Xiaomi HyperOS
            "com.google.android.deskclock", // Google Clock
            "com.sec.android.app.clockpackage", // Samsung
            "com.oneplus.deskclock",
            "com.coloros.alarmclock",       // Oppo/Realme
            "com.miui.clock"
        )
    }
}
