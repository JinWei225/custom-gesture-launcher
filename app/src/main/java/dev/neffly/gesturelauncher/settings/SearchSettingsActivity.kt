package dev.neffly.gesturelauncher.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import com.skydoves.balloon.Balloon
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.data.QuicklinkStore
import dev.neffly.gesturelauncher.onboarding.Backdrop
import dev.neffly.gesturelauncher.onboarding.Placement
import dev.neffly.gesturelauncher.onboarding.TourBalloon
import dev.neffly.gesturelauncher.onboarding.TourCard
import dev.neffly.gesturelauncher.search.CommandKind
import dev.neffly.gesturelauncher.search.MapSearch
import dev.neffly.gesturelauncher.search.WebSearch

/** What search answers and where it opens. */
class SearchSettingsActivity : SettingsPageActivity(R.layout.settings_search) {

    private val commandsRow by row(R.id.commandsRow)
    private val quicklinksRow by row(R.id.quicklinksRow)
    private val searchEngineRow by row(R.id.searchEngineRow)
    private val mapsAppRow by row(R.id.mapsAppRow)
    private val quickSearchRow by row(R.id.quickSearchRow)
    private val quickSearchTriggerRow by row(R.id.quickSearchTriggerRow)

    /** The guide pop-up open over a row, if any — see [pointAtQuickSearch]. */
    private var guide: Balloon? = null

    /** Back closes a modal guide rather than the screen under it: its spotlight blocks the screen,
     *  and the pop-up's own contract leaves Back to the caller (see TourBalloon). */
    private val closeGuideOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            guide?.dismiss()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, closeGuideOnBack)

        commandsRow.setOnClickListener { startActivity(Intent(this, CommandsActivity::class.java)) }
        quicklinksRow.setOnClickListener { startActivity(Intent(this, QuicklinksActivity::class.java)) }
        searchEngineRow.setOnClickListener { showSearchEngineDialog() }
        mapsAppRow.setOnClickListener { showMapsAppDialog() }
        bindToggle(R.id.autoKeyboardRow, Prefs::autoKeyboard, Prefs::setAutoKeyboard)
        bindToggle(R.id.quickSearchRow, Prefs::quickSearchEnabled, Prefs::setQuickSearchEnabled) { enabled ->
            updateQuickSearchTrigger()
            if (enabled) explainSettingsAfterQuickSearch()
        }
        quickSearchTriggerRow.setOnClickListener { openAssistantSettings() }
    }

    override fun refreshRows() {
        super.refreshRows()
        val links = QuicklinkStore.all(this).size
        quicklinksRow.subtitle.text = resources.getQuantityString(R.plurals.quicklinks_row_subtitle, links, links)
        val commands = Prefs.commands(this)
        commandsRow.subtitle.text =
            if (commands.size == CommandKind.ALL.size) getString(R.string.commands_all_on)
            else getString(R.string.commands_some_on, commands.size, CommandKind.ALL.size)
        // Greyed while the one command that uses them is off.
        searchEngineRow.isEnabled = CommandKind.WEB in commands
        mapsAppRow.isEnabled = CommandKind.MAP in commands
        searchEngineRow.subtitle.setText(Prefs.searchEngine(this).label)
        // Re-read on every resume: Waze can be installed or removed while this screen is away.
        mapsAppRow.isVisible = MapSearch.isInstalled(this, MapSearch.App.WAZE)
        mapsAppRow.subtitle.setText(MapSearch.app(this).label)
        updateQuickSearchTrigger()
    }

    /** Opened from the home tour's floating-search step: show where that switch is. */
    override fun onSlidIn() {
        if (intent.getStringExtra(EXTRA_HIGHLIGHT) == HIGHLIGHT_QUICK_SEARCH) pointAtQuickSearch()
    }

    /** Scrolls the floating-search row into view and points at it. Nothing is dimmed, so the row
     *  itself can be tapped straight away; a touch anywhere closes the pop-up. */
    private fun pointAtQuickSearch() {
        val scroll = findViewById<NestedScrollView>(R.id.settingsScroll)
        scroll.scrollTo(0, (quickSearchRow.top - scroll.height / 4).coerceAtLeast(0))
        quickSearchRow.post {
            guide?.dismiss()
            guide = TourBalloon.show(
                this, quickSearchRow, Placement.BELOW, Backdrop.NONE,
                TourCard(
                    title = getText(R.string.quick_search_setup_title),
                    body = getText(R.string.quick_search_setup_body),
                    primary = TourCard.Action(getText(R.string.tour_got_it)) {},
                ),
            )
        }
    }

    /**
     * Turning the floating search on takes the drawer — and the ⚙ in it, the way into this
     * screen — off a plain tap on the home screen's dock. Said every time the switch goes
     * on, so nobody is left without a way back here.
     */
    private fun explainSettingsAfterQuickSearch() {
        guide?.dismiss()
        guide = TourBalloon.show(
            this, quickSearchRow, Placement.BELOW, Backdrop.SPOT_ROUND_RECT,
            TourCard(
                title = getText(R.string.quick_search_on_title),
                body = getText(R.string.quick_search_on_body),
                primary = TourCard.Action(getText(R.string.tour_got_it)) {},
            ),
        ).also { balloon ->
            closeGuideOnBack.isEnabled = true
            balloon.setOnBalloonDismissListener { closeGuideOnBack.isEnabled = false }
        }
    }

    /** Where the `web` command searches. Read when the row is built, so nothing needs refreshing
     *  beyond this screen's own subtitle. */
    private fun showSearchEngineDialog() =
        chooseOne(R.string.menu_search_engine, WebSearch.Engine.entries, Prefs.searchEngine(this), { getString(it.label) }) {
            Prefs.setSearchEngine(this, it)
            searchEngineRow.subtitle.setText(it.label)
        }

    /** Where the `map` command searches and routes. */
    private fun showMapsAppDialog() =
        chooseOne(R.string.menu_maps_app, MapSearch.App.entries, MapSearch.app(this), { getString(it.label) }) {
            Prefs.setMapsApp(this, it)
            mapsAppRow.subtitle.setText(it.label)
        }

    /** Greys the trigger row out while the overlay is off, and reports whether the role is held. */
    private fun updateQuickSearchTrigger() {
        quickSearchTriggerRow.isEnabled = Prefs.quickSearchEnabled(this)
        quickSearchTriggerRow.subtitle.setText(
            if (isAssistantRoleHeld()) R.string.quick_search_trigger_granted
            else R.string.quick_search_trigger_missing
        )
    }

    companion object {
        /** Which row to point at once the screen has slid in; see [onSlidIn]. */
        const val EXTRA_HIGHLIGHT = "highlight"
        const val HIGHLIGHT_QUICK_SEARCH = "quick_search"
    }
}
