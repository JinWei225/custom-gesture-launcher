# Gessearch Launcher

A minimal, speed-focused Android home-screen replacement. The home screen is your system wallpaper
plus a clock, date, battery and today's calendar over an invisible canvas: draw a letter or shape
and the mapped app launches instantly, or switch to the pie and slide to an app in a ring that
opens under your finger. The space below the canvas always opens search on a tap, or the full app
drawer on a swipe up, as a guaranteed fallback. A widgets page sits to the left of home and a notes
page to the right.

Built from [`gesture-launcher-spec.md`](gesture-launcher-spec.md). Kotlin, classic Views/XML, JSON
persistence, min SDK 26 (Android 8.0+).

> **Status:** actively developed as a personal daily-driver project, shared in case it's useful to
> others. Core functionality (gesture recognition, the pie, app drawer, unified search, backup/restore,
> work-profile support) is solid, but some areas are still being polished — see [Known limitations](#known-limitations)
> below and the repo's issues for what's tracked.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="screenshots/home.jpg" width="200" alt="Home screen with the clock, date, battery and today's event"><br>Home screen</td>
    <td align="center"><img src="screenshots/gesture.jpg" width="200" alt="A gesture being drawn on the home screen"><br>Draw a gesture</td>
    <td align="center"><img src="screenshots/pie.jpg" width="200" alt="A ring of eight apps open on the home screen"><br>Or use the pie</td>
    <td align="center"><img src="screenshots/floating-search.jpg" width="200" alt="The floating search bar with its one-tap command buttons"><br>Floating search</td>
  </tr>
  <tr>
    <td align="center"><img src="screenshots/app-drawer.jpg" width="200" alt="The app drawer with its search box and alphabet index"><br>App drawer</td>
    <td align="center"><img src="screenshots/widgets.jpg" width="200" alt="The widgets page with three widgets"><br>Widgets page</td>
    <td align="center"><img src="screenshots/notes.jpg" width="200" alt="The notes page with three notes"><br>Notes page</td>
    <td align="center"><img src="screenshots/settings.jpg" width="200" alt="The Settings menu with its seven pages"><br>Settings</td>
  </tr>
</table>

## Features

- **Draw-to-launch**: a Protractor-variant $1 unistroke recognizer matches the shape you
  draw against your saved gestures, with no on-screen icons required. Shapes that need the finger
  lifted, like an X, work too.
- Gestures can also **open the app drawer**, **open a URL**, **open the floating search**, or pull
  down **notifications** or **quick settings**, not just launch an app.
- **Pie launch style**: prefer not to draw? Choose **Pie** under **Settings → Launching apps →
  Launch style**. Touch the home screen and a ring of up to 12 apps you picked opens around your
  finger; slide toward one and lift to open it, or lift in the middle to close the ring. You set
  the order of the apps and the size of their icons.
- A visible **halo trail** follows your finger while drawing, and haptic feedback (toggleable)
  confirms a match or a pick from the pie.
- **Unified search** over installed apps and your quicklinks, plus command rows: start with `event`,
  `timer`, `alarm`, `web`, `map` or `ask` and a space, as in `timer 10 min pasta` or `event dinner
  fri 7pm`, and the row hands it to the app that does it. Enter opens the top result whatever kind
  it is. The `web` command searches on the engine picked in settings (Google, Bing, DuckDuckGo,
  Brave Search or Ecosia). Any command you don't need can be turned off under **Settings → Search →
  Commands**.
- **Quicklinks**: save web addresses under **Settings → Search → Quicklinks** and open them from
  search by name, or by a short alias such as `gh`.
- **Maps**: `map` searches Google Maps, or Waze when it is installed and picked in settings.
  `map home` and `map work` start the route to the places saved in that app. By voice it opens
  straight away: "take me home" starts the route, "navigate to KLCC" opens the app's results.
- **Ask an AI app**: `ask Claude how tall is K2` opens a new chat in that app with the question
  typed in and not sent; `ask …` with no app named offers every installed assistant (Claude,
  Gemini, ChatGPT, Copilot, Perplexity, DeepSeek, Grok). By voice, "ask Claude …" opens it
  straight away.
- **Answers in the search box**: a sum (`12*12`, `20% of 50`) or a time-zone question (`time in
  tokyo`, `3pm est to tokyo`, `tokyo to london`) is answered in a row pinned above the results;
  tap it to copy. Zones can be named by city, country or abbreviation, straight from the
  platform's tz database — nothing is fetched.
- **Three home pages**: a **widgets** page to the left of home and a **notes** page to the right
  (quick notes you type and send, kept by day). Either can be turned off in settings. Swipe
  sideways along the space at the bottom of the home screen to move between them; its dots show
  where you are. With both pages off, a small arrow marks that space instead.
- **Pinned notes**: touch and hold a note and choose **Pin to notifications** to keep it in the
  notification shade. Tap it there to open your notes, or use its **Unpin** button when you're done.
- **Clock, date and today's events** over the wallpaper: tap the time for your alarms, the date for
  your calendar, and the events line to let the launcher read today's calendar (optional).
- **Floating search over any app**: the same search box, reachable from anywhere on the phone by
  holding the power button (it registers as a digital assistant) or from a home-screen gesture.
  Buttons under the bar start an event, timer, alarm, web search or question for an AI app in one
  tap.
- **Voice search**: hold the space at the bottom of the home screen and speak, or use
  the mic in the floating search. "Open Spotify" opens the app straight away; anything else
  ("set a timer for 10 minutes", "search for how tall is K2", "WhatsApp") lands in the search box
  with its results ready to tap; speech that matches nothing becomes a web search. A slightly
  misheard app name still opens the right app when one is clearly closest. Holding the
  power button opens the floating search already listening. App names and aliases are what it
  listens for, and **Settings → Voice → Voice words** adds names it keeps mishearing. Voice search,
  and listening on the power button, can each be turned off there. Speech is turned
  into text by the phone's own speech recognition service.
- **Swipe a result right** to open it in a floating window instead of full screen — apps, actions
  and web searches alike, on devices that support freeform windows.
- Full **app drawer** with alphabet-index fast scroll, and a long-press menu with
  app info, an alias (a short name to find the app by), uninstall and the app's own shortcuts. The
  same menu opens from the floating search's results. Pull the drawer
  down from the top to close it. It paints a complete list on its first frame from a disk snapshot,
  so it stays instant even after the OS hibernates the launcher.
- **Frosted-glass UI**: translucent surfaces over a blurred backdrop, with an automatic fallback to
  a heavier veil when the system withholds blur (battery saver, unsupported devices).
- **Light/dark theming** with a manual theme selector, plus an importable **custom font** (.ttf or
  .otf) and a font-size multiplier.
- **Work profile** app support via `LauncherApps`.
- Adjustable **recognition sensitivity** with a live test mode (draw a shape, see what it would
  match, without launching anything).
- **Backup/restore** your gestures, pie apps, app aliases, notes, quicklinks and settings to a
  single file. On import, **Add to what I have** keeps everything here, settings included, and
  **Replace everything** swaps it all for the backup's. If the backup has gestures or pie apps for
  apps you don't have installed, you choose which of them to import. Widgets and the imported font
  file can't travel in the backup, so those have to be set up again on a new device.
- **Guided tours**: on first launch, pop-ups point at each control on the home screen and end on the
  screen where you make your first gesture or fill your pie. The floating search bar, the widgets
  page and the notes page each explain themselves the first time you open them. All of them can be
  replayed from settings.
- Built-in safety nets: search and the app drawer are always a touch away whatever the canvas is
  doing, a one-tap deep link to the Home-app picker, and a crash counter that drops into a **Safe
  Mode** screen after repeated crashes so you're never locked out of your phone.

## Download

Grab the latest APK from this repo's [Releases](../../releases) page and sideload it (you'll need
to allow installs from your file manager / browser in Android's settings). There's no Play Store
listing.

To get updates automatically, add the repo to [Obtainium](https://github.com/ImranR98/Obtainium):
**Add App** → paste `https://github.com/JinWei225/custom-gesture-launcher` → **Add**. Every
release carries one signed APK (plus an `.aab` bundle, which Obtainium ignores), so Obtainium needs
no further configuration.

Releases are signed with a dedicated key. A copy built from source in Android Studio is signed
with your own debug key instead, and Android won't install one over the other — uninstall first
when switching between the two.

## Making it your launcher (and how to leave safely)

- After installing, press Home → pick **Gessearch Launcher**. **Keep your existing launcher
  installed** as the real safety net — this app is not a drop-in replacement for a full-featured
  launcher.
- To switch back: Settings → Apps → Default apps → **Home app**.
- If the launcher crashes 3 times, it comes up in **Safe Mode** instead of the gesture home
  screen: a plain screen with buttons to open the app drawer, jump straight to Android's Home-app
  picker, and reset the counter once things are working again. No app is allowed to unset itself
  as the default launcher, so Safe Mode gets you to the picker rather than switching for you.

## First use

The first time the home screen opens, a short **tour** walks through it: drawing on the canvas, the
space below it (search, the app list, pages and voice), the clock and calendar, the floating search,
and finally a button that opens the screen where your first gesture is made. The floating search bar
(its one-tap command buttons, the mic, and how to open results), the widgets page (adding, moving,
resizing and removing widgets) and the notes page (sending notes, and copying, pinning, editing or
deleting one) each get a short tour of their own the first time you open them. Skip any of them
whenever you like; **Settings → System → Show the tours again** replays them all.

The launcher ships with **no gestures**. If you draw on the home screen before adding any, a
pop-up offers to add one. To get there by hand: **swipe up** from the space at the bottom to open
the app drawer → gear icon → **Launching apps** → **Gestures** → **+** → choose what the gesture
should do → draw the shape 3× → save. Then draw it on the home screen, anywhere above the space at
the bottom, to trigger it. Tune matching strictness under **Launching apps** → **Adjust gesture
sensitivity**.

To use the pie instead, set **Launching apps** → **Launch style** to **Pie**, then choose its apps
under **Pie apps**. Long-press one there and drag to reorder it. Your gestures are kept if you
switch back.

Settings is a short menu of pages:

- **Launching apps**: gestures or pie, your gestures and their sensitivity, or your pie apps.
- **Home screen**: the widgets and notes pages, and haptic feedback.
- **Search**: commands, quicklinks, search engine, maps app (when Waze is installed), auto keyboard
  and the floating search.
- **Voice**: voice search, listening when opened as the assistant, and voice words.
- **Appearance**: theme, font and font size.
- **Backup**: export and import.
- **System**: default launcher, keeping the launcher in memory, and replaying the tours.

The floating search is off at first. Turn on **Search** → **Quick search overlay**, then tap **Quick
search trigger** to make Gessearch Launcher your digital assistant, which is what lets the power
button open it. **Once it is on, a tap on the space at the bottom opens the floating bar instead of
the drawer, so swipe up from there for the app list and its gear icon** (typing `settings` in
the bar also offers Launcher settings).

## Known limitations

- Gesture actions are currently limited to launching an app, opening the drawer, opening a URL,
  opening the floating search, or pulling down notifications or quick settings (no pinned
  shortcuts or contact call/text actions yet).
- Floating windows depend on the device reporting freeform-window support, and OEM skins keep
  their own rules on top of it — some apps report themselves resizable, reach freeform, and are
  then expanded to full screen anyway. Nothing public exposes that, so those cases aren't warned
  about.
- The pie holds personal-profile apps only; work apps open from search and the drawer.
- Automated tests run without a device. They cover the recognizer, search and commands, voice
  phrases, backups, notes, the pie and the settings pages; launching apps, the floating search and
  blur still need checking on a real phone.

## Building from source

1. **Open** this folder in Android Studio (File → Open). On first sync Studio will offer to
   install **SDK Platform 36** and build-tools if missing — accept. The Gradle wrapper is committed,
   so **Gradle 8.14.5** downloads itself on the first build.
2. Studio uses its **bundled JBR 21** to run Gradle (the system `java` on PATH may be too new for
   AGP — don't point Gradle at it if so). Verify under Settings → Build → Build Tools → Gradle →
   Gradle JDK.
3. **Run** the `app` configuration onto a device/emulator (API 26+), or build an APK via
   Build → Build Bundle(s)/APK(s) → Build APK(s).

## Publishing a release

Releases are built by [GitHub Actions](.github/workflows/release.yml) from a version tag; nothing
is built or uploaded by hand.

```bash
git tag v1.2.3 && git push origin v1.2.3
```

The workflow runs the unit tests, builds a release APK and app bundle with `versionName` `1.2.3`
and `versionCode` `1002003` derived from the tag, and publishes a GitHub Release with both attached
and auto-generated notes. Obtainium picks up the APK from there; the `.aab` is the file to upload
to Google Play.

It signs with a keystore held in repository secrets, set up once:

1. Generate the key (Android Studio's bundled JDK has `keytool`), and **back the file up** — a
   lost keystore means every future release is a fresh install for everyone:
   ```bash
   keytool -genkeypair -v -keystore gessearch-release.jks -alias gessearch -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Add four secrets under the repo's Settings → Secrets and variables → Actions:
   `KEYSTORE_BASE64` (the file, base64-encoded: `base64 -i gessearch-release.jks | pbcopy`),
   `KEYSTORE_PASSWORD`, `KEY_ALIAS` (`gessearch`) and `KEY_PASSWORD`.

A signed build locally works the same way: put the keystore's path and passwords in a
`keystore.properties` at the repo root (gitignored — `storeFile`, `storePassword`, `keyAlias`,
`keyPassword`) and run `./gradlew assembleRelease`. Without that file a release build is unsigned.

## Suggested test order (safety before gestures)

1. Confirm the wallpaper shows, the space at the bottom opens search on a tap and the drawer on a
   swipe up, and you can set/unset the launcher as default. On a fresh install the tour should start
   by itself; Skip ends it for good, and Settings → System → Show the tours again brings it back,
   along with the search, widgets and notes tips.
2. Add 2–3 gestures and confirm recognition; a sloppy/unknown stroke should do nothing (or show
   the "not recognized" hint) rather than misfiring. Then switch
   to the pie and check the ring opens under your finger.
3. To exercise Safe Mode, temporarily throw in `MainActivity.onCreate`, crash 3×, confirm the Safe
   Mode screen appears, then remove the test crash.
4. Check both themes: the glass surfaces have to stay legible over a light *and* a dark wallpaper,
   which is the thing most likely to regress.

## Contributing

This is a personal project shared publicly; issues and pull requests are welcome, but please open
an issue to discuss larger changes before sending a PR.

## License

[MIT](LICENSE) — do what you like with it, a copy of the license is appreciated.
