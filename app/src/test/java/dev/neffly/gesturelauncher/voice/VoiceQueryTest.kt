package dev.neffly.gesturelauncher.voice

import android.content.ComponentName
import android.os.Process
import dev.neffly.gesturelauncher.data.LearnedName
import dev.neffly.gesturelauncher.drawer.AppInfo
import dev.neffly.gesturelauncher.search.Command
import dev.neffly.gesturelauncher.search.CommandKind
import dev.neffly.gesturelauncher.voice.VoiceQuery.Resolution
import dev.neffly.gesturelauncher.voice.VoiceQuery.Spoken
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceQueryTest {

    private fun app(label: String, tag: String? = null) = AppInfo(
        label = label,
        packageName = "pkg.${label.filter { it.isLetter() }.lowercase()}",
        componentName = ComponentName("pkg", "pkg.$label"),
        user = Process.myUserHandle(),
        tag = tag
    )

    private val whatsApp = app("WhatsApp")
    private val keep = app("Keep Notes")
    private val calendar = app("Google Calendar")
    private val camera = app("Camera")
    private val cameraRaw = app("Camera Raw")
    private val bank = app("银行", tag = "bank")
    private val hok = app("Hong Kong Observatory", tag = "hok")
    private val myPb = app("My\uFEFFPB")
    private val microsoftAuth = app("Authenticator")
    private val bitwardenAuth = app("Authenticator")
    private val protonAuth = app("Proton Authenticator")
    private val apps = listOf(whatsApp, keep, calendar, camera, cameraRaw, bank, hok, myPb)
    private val withAuthenticators = apps + listOf(microsoftAuth, bitwardenAuth, protonAuth)

    @Test
    fun `open names an app to launch`() {
        assertEquals(Spoken("Spotify", open = true), VoiceQuery.read("Open Spotify"))
        assertEquals(Spoken("camera", open = true), VoiceQuery.read("launch the camera app."))
    }

    @Test
    fun `spoken requests are rewritten onto the command keywords`() {
        assertEquals("timer 10 minutes", VoiceQuery.read("Set a timer for 10 minutes").query)
        assertEquals("timer ", VoiceQuery.read("start a timer").query)
        assertEquals("alarm 7:30 am tomorrow", VoiceQuery.read("Set an alarm for 7:30 a.m. tomorrow").query)
        assertEquals("event dinner friday 7 pm", VoiceQuery.read("Add an event dinner friday 7 p.m.").query)
        assertEquals("web how tall is k2", VoiceQuery.read("Search for how tall is k2?").query)
        assertEquals("map petrol station", VoiceQuery.read("Navigate to petrol station").query)
    }

    @Test
    fun `anything else is searched as heard`() {
        assertEquals(Spoken("Timer 10 min", open = false), VoiceQuery.read("Timer 10 min"))
        assertEquals(Spoken("12 times 12", open = false), VoiceQuery.read("12 times 12"))
    }

    @Test
    fun `app names match without spaces or punctuation`() {
        assertEquals(listOf(whatsApp), VoiceQuery.matchingApps(apps, "what's app"))
    }

    @Test
    fun `a label with an invisible character in it matches what it looks like`() {
        assertEquals(listOf(myPb), VoiceQuery.matchingApps(apps, "my PB"))
    }

    @Test
    fun `an exact name beats a longer one that starts the same`() {
        assertEquals(listOf(camera), VoiceQuery.matchingApps(apps, "camera"))
    }

    @Test
    fun `a name can match its first words or a later one`() {
        assertEquals(listOf(keep), VoiceQuery.matchingApps(apps, "keep"))
        assertEquals(listOf(calendar), VoiceQuery.matchingApps(apps, "calendar"))
    }

    @Test
    fun `an alias counts like a label, spelled out or not`() {
        assertEquals(listOf(bank), VoiceQuery.matchingApps(apps, "bank"))
        assertEquals(listOf(hok), VoiceQuery.matchingApps(apps, "H O K"))
        assertEquals(Resolution.Launch(hok), VoiceQuery.resolve(listOf("Open h.o.k."), apps))
    }

    @Test
    fun `scattered letters are not a match`() {
        // The search bar's fuzzy matcher would find WhatsApp in this; launching it would be wrong.
        assertEquals(emptyList<AppInfo>(), VoiceQuery.matchingApps(apps, "wasp"))
    }

    @Test
    fun `a name several apps share is searched so the user picks`() {
        assertEquals(
            Resolution.Search("authenticator"),
            VoiceQuery.resolve(listOf("open authenticator"), withAuthenticators)
        )
    }

    @Test
    fun `a fuller name picks one of the apps that share a word`() {
        assertEquals(
            Resolution.Launch(protonAuth),
            VoiceQuery.resolve(listOf("open Proton Authenticator"), withAuthenticators)
        )
    }

    @Test
    fun `the vocabulary carries labels and aliases without invisible characters`() {
        assertEquals(
            listOf("WhatsApp", "MyPB", "Hong Kong Observatory", "hok"),
            VoiceQuery.vocabulary(listOf(whatsApp, myPb, hok))
        )
    }

    @Test
    fun `a hypothesis with one of the user's words beats the recognizer's first guess`() {
        assertEquals(
            Resolution.Search("web Ollama"),
            VoiceQuery.resolve(listOf("search for Obama", "search for Ollama"), apps, words = listOf("ollama"))
        )
    }

    @Test
    fun `without the user's words the first guess stands`() {
        assertEquals(
            Resolution.Search("web Obama"),
            VoiceQuery.resolve(listOf("search for Obama", "search for Ollama"), apps)
        )
    }

    @Test
    fun `the user's words lead the vocabulary`() {
        assertEquals(
            listOf("Ollama", "WhatsApp"),
            VoiceQuery.vocabulary(listOf(whatsApp), words = listOf("Ollama"))
        )
    }

    @Test
    fun `a later hypothesis can supply the app name`() {
        assertEquals(
            Resolution.Launch(whatsApp),
            VoiceQuery.resolve(listOf("open what sap", "open whatsapp"), apps)
        )
    }

    @Test
    fun `a lower guess cannot turn a plain name into an open request`() {
        val amazon = app("Amazon")
        assertEquals(
            Resolution.Search("Opera"),
            VoiceQuery.resolve(listOf("Opera", "open a"), apps + amazon)
        )
    }

    @Test
    fun `a letter or two is not the start of an app's name`() {
        val amazon = app("Amazon")
        assertEquals(Resolution.Search("a", "a"), VoiceQuery.resolve(listOf("open a"), apps + amazon))
        assertEquals(Resolution.Launch(amazon), VoiceQuery.resolve(listOf("open ama"), apps + amazon))
    }

    @Test
    fun `an unknown app is searched for instead`() {
        assertEquals(Resolution.Search("Strava", "strava"), VoiceQuery.resolve(listOf("open Strava"), apps))
    }

    @Test
    fun `a command is searched so its row can be confirmed`() {
        assertEquals(Resolution.Search("timer 5 minutes"), VoiceQuery.resolve(listOf("set a timer for 5 minutes"), apps))
    }

    @Test
    fun `going home or to work is read as the map command`() {
        assertEquals("map home", VoiceQuery.read("Take me home").query)
        assertEquals("map home", VoiceQuery.read("navigate to home").query)
        assertEquals("map my work", VoiceQuery.read("Navigate to my work.").query)
        assertEquals("map home", VoiceQuery.read("go home").query)
    }

    @Test
    fun `a saved place is routed to straight away`() {
        assertEquals(
            Resolution.Perform(Command.Map("home")),
            VoiceQuery.resolve(listOf("take me home"), apps)
        )
        assertEquals(
            Resolution.Perform(Command.Map("work")),
            VoiceQuery.resolve(listOf("navigate to work"), apps)
        )
    }

    @Test
    fun `any other place goes straight to the maps app`() {
        assertEquals(
            Resolution.Perform(Command.Map("home depot")),
            VoiceQuery.resolve(listOf("navigate to home depot"), apps)
        )
    }

    @Test
    fun `an app's own name is searched as heard, whatever word it starts with`() {
        val maps = app("Google Maps")
        assertEquals(Spoken("Google Maps", open = false), VoiceQuery.read("Google Maps", apps + maps))
        assertEquals(Resolution.Search("Google Maps"), VoiceQuery.resolve(listOf("Google Maps"), apps + maps))
        // Still a web search when no app is called that.
        assertEquals(Spoken("web tall buildings", open = false), VoiceQuery.read("google tall buildings", apps + maps))
    }

    @Test
    fun `a close name launches the app it is closest to`() {
        val ghostty = app("Ghostty")
        assertEquals(Resolution.Launch(ghostty), VoiceQuery.resolve(listOf("open ghostie"), apps + ghostty))
        assertEquals(Resolution.Launch(calendar), VoiceQuery.resolve(listOf("open calender"), apps))
        assertEquals(Resolution.Launch(calendar), VoiceQuery.resolve(listOf("open Google calender"), apps))
    }

    @Test
    fun `a name spelled another way launches when it sounds the same`() {
        val ekspres = app("KLIA Ekspres")
        val installed = apps + listOf(ekspres, app("KLIA Transit"), app("AliExpress"))
        assertEquals(Resolution.Launch(ekspres), VoiceQuery.resolve(listOf("open KLIA Express"), installed))
    }

    @Test
    fun `a name heard as everyday words launches the app it sounds like`() {
        val names = listOf(
            "Obtainium", "Komi Store", "Orion Store", "Aurora Store", "Play Store", "Bitwarden",
            "Jellyfin", "Kodi", "Shizuku", "Symfonium", "Immich", "Threema", "Calculator", "Komoot"
        ).map { app(it) }
        fun opens(heard: String, name: String) = assertEquals(
            heard, Resolution.Launch(names.single { it.label == name }), VoiceQuery.resolve(listOf("open $heard"), apps + names)
        )
        opens("up tanium", "Obtainium")
        opens("call me store", "Komi Store")
        opens("coma store", "Komi Store")
        opens("o Ryan store", "Orion Store")
        opens("bit warden", "Bitwarden")
        opens("jelly finn", "Jellyfin")
        opens("Cody", "Kodi")
        opens("she zoo coo", "Shizuku")
        opens("symphony um", "Symfonium")
        opens("three ma", "Threema")
    }

    @Test
    fun `a learned name opens its app, but not over an app really called that`() {
        val obtainium = app("Obtainium")
        val learned = listOf(LearnedName("opinion", obtainium.packageName))
        fun resolve(said: List<String>, installed: List<AppInfo>) =
            VoiceQuery.resolve(said, installed, learned = learned)
        assertEquals(Resolution.Launch(obtainium), resolve(listOf("Open Opinion."), apps + obtainium))
        assertEquals(Resolution.Launch(obtainium), resolve(listOf("open onion", "open opinion"), apps + obtainium))
        val opinion = app("Opinion")
        assertEquals(Resolution.Launch(opinion), resolve(listOf("open opinion"), apps + obtainium + opinion))
        // Uninstalled since, or not asked to be opened.
        assertEquals(Resolution.Search("opinion", "opinion"), resolve(listOf("open opinion"), apps))
        assertEquals(Resolution.Search("opinion"), resolve(listOf("opinion"), apps + obtainium))
    }

    @Test
    fun `a misheard name offers the apps it sounds most like`() {
        val installed = apps + listOf(app("Obtainium"), app("Rakuten Trade"), app("Spotify"))
        assertEquals("Obtainium", VoiceQuery.suggestions(installed, "opinion").first().label)
        assert(VoiceQuery.suggestions(installed, "octane").any { it.label == "Obtainium" })
    }

    @Test
    fun `ordinary speech that sounds like an app is still searched as heard`() {
        val installed = apps + listOf(app("Calculator"), app("Komi Store"), app("Obtainium"), app("Claude"))
        fun searches(said: String) =
            assertEquals(Resolution.Search(said), VoiceQuery.resolve(listOf(said), installed))
        searches("call me later")
        searches("call me store")
        searches("cloud")
        assertEquals(Resolution.Search("web up tanium"), VoiceQuery.resolve(listOf("search for up tanium"), installed))
    }

    @Test
    fun `a lower guess that is an app's whole name is searched when the best makes no sense`() {
        val obtainium = app("Obtainium")
        assertEquals(
            Resolution.Search("Obtainium"),
            VoiceQuery.resolve(listOf("up tanium", "up titanium", "Obtainium"), apps + obtainium)
        )
        // Only the start of a name is not enough to overrule what was heard.
        assertEquals(
            Resolution.Search("up tanium"),
            VoiceQuery.resolve(listOf("up tanium", "obtain"), apps + obtainium)
        )
    }

    @Test
    fun `an exact name in any open guess beats a close one in the best`() {
        val slacker = app("Slacker")
        val slack = app("Slack")
        assertEquals(
            Resolution.Launch(slack),
            VoiceQuery.resolve(listOf("open slackes", "open slack"), listOf(slacker, slack))
        )
    }

    @Test
    fun `different apps are not close`() {
        fun search(name: String, vararg installed: String) = assertEquals(
            Resolution.Search(name, name.lowercase()), VoiceQuery.resolve(listOf("open $name"), installed.map { app(it) })
        )
        search("Google Maps", "Google Meet", "Google Chat")
        search("Microsoft Word", "Microsoft Edge")
        search("YouTube Music", "YouTube")
        search("Teams", "Steam")
        search("Lime", "Line")
        search("Strava", "Stripe")
    }

    @Test
    fun `a name about as close to two apps is searched`() {
        assertEquals(
            Resolution.Search("authenticater", "authenticater"),
            VoiceQuery.resolve(listOf("open authenticater"), withAuthenticators)
        )
    }

    @Test
    fun `a close name in a lower guess is not launched`() {
        val stripe = app("Stripe")
        assertEquals(
            Resolution.Search("Strava", "strava"),
            VoiceQuery.resolve(listOf("open Strava", "open stripes"), listOf(stripe))
        )
    }

    @Test
    fun `a lower guess supplies the command the best one missed`() {
        assertEquals(
            Resolution.Launch(camera),
            VoiceQuery.resolve(listOf("opera camera", "open camera"), apps)
        )
        assertEquals(
            Resolution.Search("timer 10 minutes"),
            VoiceQuery.resolve(listOf("satay timer for ten minutes", "set a timer for ten minutes"), apps)
        )
        assertEquals(
            Resolution.Perform(Command.Map("home")),
            VoiceQuery.resolve(listOf("take my comb", "take me home"), apps)
        )
    }

    @Test
    fun `a lower guess supplies the time the best one missed`() {
        assertEquals(
            Resolution.Search("timer 10 minutes"),
            VoiceQuery.resolve(listOf("set a timer for tin minutes", "set a timer for ten minutes"), apps)
        )
        // Nothing was left unread here, so nothing was missed.
        assertEquals(
            Resolution.Search("timer "),
            VoiceQuery.resolve(listOf("set a timer", "set a timer 2"), apps)
        )
    }

    @Test
    fun `a best guess that is understood stands`() {
        assertEquals(Resolution.Search("camera"), VoiceQuery.resolve(listOf("camera", "open keep notes"), apps))
        assertEquals(
            Resolution.Search("web camera"),
            VoiceQuery.resolve(listOf("search for camera", "open camera"), apps)
        )
    }

    @Test
    fun `number words are left alone outside timers, alarms and events`() {
        assertEquals("web three body problem", VoiceQuery.read("search for three body problem").query)
        assertEquals(Spoken("Two Dots", open = true), VoiceQuery.read("open Two Dots"))
    }

    @Test
    fun `a command that is off is searched as heard`() {
        val on = CommandKind.ALL - CommandKind.TIMER - CommandKind.MAP
        fun resolve(said: String) = VoiceQuery.resolve(listOf(said), apps, commands = on)
        assertEquals(Resolution.Search("set a timer for 5 minutes"), resolve("set a timer for 5 minutes"))
        assertEquals(Resolution.Search("take me home"), resolve("take me home"))
        assertEquals(Resolution.Search("alarm 7am"), resolve("set an alarm for 7am"))
    }
}
