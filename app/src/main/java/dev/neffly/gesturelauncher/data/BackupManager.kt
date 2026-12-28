package dev.neffly.gesturelauncher.data

import android.content.Context
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import dev.neffly.gesturelauncher.drawer.AppRepository
import dev.neffly.gesturelauncher.notes.Note
import dev.neffly.gesturelauncher.notes.NoteStore
import dev.neffly.gesturelauncher.search.CommandKind
import dev.neffly.gesturelauncher.search.MapSearch
import dev.neffly.gesturelauncher.search.WebSearch
import dev.neffly.gesturelauncher.ui.PieMenuView
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Whole-app backup: every gesture, every app alias, and every setting that means the same thing on
 * another device.
 *
 * Each field carries the same default [Prefs] uses, which does double duty: a file written before
 * a field existed still decodes, and it decodes to the behaviour it was actually taken with.
 *
 * The one setting deliberately left out is the name of the imported font. The font *file* lives in
 * filesDir and can't travel inside a JSON backup, so restoring the name would leave the settings
 * row claiming a typeface that isn't loaded. [Prefs.fontScale] is here because it is a plain
 * multiplier that means the same thing whatever font it lands on.
 */
@Serializable
data class BackupData(
    val exportedAt: Long = System.currentTimeMillis(),
    val matchThreshold: Float,
    val autoKeyboard: Boolean,
    val gestures: List<GestureMapping>,
    val appTags: Map<String, String> = emptyMap(),
    val quickSearch: Boolean = false,
    val hapticFeedback: Boolean = true,
    /** The raw AppCompatDelegate.MODE_NIGHT_* constant, exactly as [Prefs.themeMode] stores it. */
    val themeMode: Int = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
    val fontScale: Float = 1f,
    /** A [WebSearch.Engine] name, exactly as [Prefs.searchEngine] stores it. */
    val searchEngine: String = WebSearch.Engine.DEFAULT.name,
    /** A [MapSearch.App] name, exactly as [Prefs.mapsApp] stores it. */
    val mapsApp: String = MapSearch.App.DEFAULT.name,
    /** [CommandKind] names of the commands turned off. */
    val commandsOff: List<String> = emptyList(),
    /** Voice search's own vocabulary, as [Prefs.voiceWords] keeps it. */
    val voiceWords: List<String> = emptyList(),
    val learnedNames: List<LearnedName> = emptyList(),
    val voice: Boolean = true,
    val voiceOnAssist: Boolean = true,
    val widgetsPage: Boolean = true,
    val notesPage: Boolean = true,
    /** The notes page, oldest first. Widgets are left out: an app-widget id only means
     *  something to the device that allocated it. */
    val notes: List<Note> = emptyList(),
    val quicklinks: List<Quicklink> = emptyList(),
    /** A [LaunchStyle] name, exactly as [Prefs.launchStyle] stores it. */
    val launchStyle: String = LaunchStyle.DEFAULT.name,
    /** The pie's apps as flattened component names, in ring order (see [PieStore]). */
    val pieApps: List<String> = emptyList(),
    val pieIconDp: Int = PieMenuView.DEFAULT_ICON_DP
)

/** The parts of a backup that point to apps not installed here. */
class MissingApps(val gestures: List<GestureMapping>, val pieApps: List<String>) {
    fun isEmpty() = gestures.isEmpty() && pieApps.isEmpty()
}

object BackupManager {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun buildBackup(context: Context): BackupData = BackupData(
        matchThreshold = Prefs.matchThreshold(context),
        autoKeyboard = Prefs.autoKeyboard(context),
        gestures = GestureStore.all(context),
        appTags = AppTagStore.allTags(context),
        quickSearch = Prefs.quickSearchEnabled(context),
        notes = NoteStore.load(context),
        hapticFeedback = Prefs.hapticFeedback(context),
        themeMode = Prefs.themeMode(context),
        fontScale = Prefs.fontScale(context),
        searchEngine = Prefs.searchEngine(context).name,
        mapsApp = Prefs.mapsApp(context).name,
        commandsOff = (CommandKind.ALL - Prefs.commands(context)).map { it.name },
        voiceWords = Prefs.voiceWords(context),
        learnedNames = LearnedNameStore.all(context),
        voice = Prefs.voiceEnabled(context),
        voiceOnAssist = Prefs.voiceOnAssist(context),
        widgetsPage = Prefs.widgetsPage(context),
        notesPage = Prefs.notesPage(context),
        quicklinks = QuicklinkStore.all(context),
        launchStyle = Prefs.launchStyle(context).name,
        pieApps = PieStore.all(context),
        pieIconDp = Prefs.pieIconDp(context)
    )

    fun writeTo(context: Context, uri: Uri, data: BackupData): Result<Unit> = runCatching {
        val text = json.encodeToString(data)
        // "wt", not the default "w": some document providers don't truncate on "w", and writing
        // over a longer backup would leave its tail behind as unreadable JSON.
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            ?: error("Couldn't open destination for writing")
    }

    fun readFrom(context: Context, uri: Uri): Result<BackupData> = runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Couldn't open backup file for reading")
        json.decodeFromString<BackupData>(text)
    }

    /** What in [data] has no app here, the realistic "switched phones" case. The user picks which
     *  of it to import, since the app may be installed later. Scans the installed apps: call off
     *  the main thread. */
    fun missingApps(context: Context, data: BackupData) = MissingApps(
        gestures = data.gestures.filter {
            it.action == GestureAction.LAUNCH_APP &&
                runCatching { context.packageManager.getApplicationInfo(it.packageName, 0) }.isFailure
        },
        pieApps = PieStore.entries(data.pieApps, AppRepository.load(context))
            .filter { it.app == null }.map { it.component }
    )

    /**
     * Applies an imported backup, and returns how many pie apps didn't fit in the ring.
     *
     * [replace] makes this launcher what the backup was: everything the user has made is swapped
     * for the backup's, settings included. Without it the backup's items join the ones here, the
     * backup's copy winning where both have the same one, and the settings are left alone.
     */
    fun apply(context: Context, data: BackupData, replace: Boolean): Int {
        val pieApps = ((if (replace) emptyList() else PieStore.all(context)) + data.pieApps).distinct()
        if (replace) {
            GestureStore.replaceAll(context, data.gestures)
            AppTagStore.replaceAll(context, data.appTags)
            NoteStore.save(context, data.notes)
            Prefs.setVoiceWords(context, data.voiceWords)
            LearnedNameStore.replaceAll(context, data.learnedNames)
            applySettings(context, data)
        } else {
            // Upsert by id, not append: a gesture's id is its identity everywhere else (the home
            // screen looks mappings up by it, and update/remove key on it), so merging a backup
            // that shares ids with what is already here — re-importing one taken from this device
            // is the obvious case — must replace those gestures rather than store a second copy
            // under the same id. Matches how mergeAll overlays tags below.
            GestureStore.upsertAll(context, data.gestures)
            AppTagStore.mergeAll(context, data.appTags)
            NoteStore.merge(context, data.notes)
            Prefs.setVoiceWords(context, Prefs.voiceWords(context) + data.voiceWords)
            LearnedNameStore.add(context, data.learnedNames)
        }
        // Added apps join the end of the ring.
        PieStore.replaceAll(context, pieApps)
        QuicklinkStore.import(context, data.quicklinks, replace)

        return (pieApps.size - PieStore.MAX_APPS).coerceAtLeast(0)
    }

    /**
     * Theme and font size are written here but not *applied* here — this is the data layer, and
     * making them visible means recreating activities. The importing screen does that once the
     * user has read the summary; see BackupSettingsActivity.applyImportedAppearance.
     */
    private fun applySettings(context: Context, data: BackupData) {
        Prefs.setLaunchStyle(context, LaunchStyle.fromName(data.launchStyle))
        Prefs.setPieIconDp(context, data.pieIconDp)
        Prefs.setMatchThreshold(context, data.matchThreshold)
        Prefs.setAutoKeyboard(context, data.autoKeyboard)
        Prefs.setHapticFeedback(context, data.hapticFeedback)
        Prefs.setQuickSearchEnabled(context, data.quickSearch)
        Prefs.setThemeMode(context, data.themeMode)
        Prefs.setFontScale(context, data.fontScale)
        Prefs.setSearchEngine(context, WebSearch.Engine.fromName(data.searchEngine))
        Prefs.setMapsApp(context, MapSearch.App.fromName(data.mapsApp))
        Prefs.setCommands(context, CommandKind.entries.filterNotTo(HashSet()) { it.name in data.commandsOff })
        Prefs.setVoiceEnabled(context, data.voice)
        Prefs.setVoiceOnAssist(context, data.voiceOnAssist)
        Prefs.setWidgetsPage(context, data.widgetsPage)
        Prefs.setNotesPage(context, data.notesPage)
    }
}
