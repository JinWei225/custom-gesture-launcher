# Gessearch Launcher

A minimal, fast Android home screen without a grid of icons. Draw a letter or shape and the app you
linked to it opens instantly, or switch to the pie and slide to an app in a ring that opens under
your finger. Your wallpaper stays in view, with just the clock, date, battery and today's calendar
on top.

Tap the space at the bottom to search, or swipe up from it for all your apps. A widgets page sits to
the left of home and a notes page to the right.

Works on Android 8.0 and newer.

> **Status:** I use this every day and share it in case it's useful to others. The main features are
> solid, but some areas are still being polished. See [Known limitations](#known-limitations).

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

### Opening apps

- **Draw to launch**: teach the launcher a shape, then draw it on the home screen to open its app.
  Shapes that need the finger lifted, like an X, work too. A trail follows your finger, and a small
  vibration confirms a match (you can turn it off).
- **More than apps**: a gesture can also open the app drawer, a web address, the floating search,
  your notifications or quick settings.
- **Adjustable sensitivity**: choose how strictly your drawing has to match, and try it out without
  opening anything.
- **Pie**: prefer not to draw? Touch the home screen and a ring of up to 12 apps you picked opens
  around your finger. Slide toward one and lift to open it, or lift in the middle to close the ring.
  You set the order of the apps and the size of their icons.
- **App drawer**: all your apps from A to Z, with an alphabet strip for jumping to a letter. Pull it
  down from the top to close it.
- **App menu**: touch and hold an app, in the drawer or in the floating search's results, for its
  info page, its own shortcuts, uninstalling it, or giving it an **alias**, a short name you can
  type or say to find it.
- **Floating windows**: swipe a search result right to open it in a floating window instead of full
  screen, on phones that support it.
- **Work profile** apps show up alongside your personal ones.

### Search

- **One box for everything**: find apps and quicklinks by name or alias, and press Enter to open the
  top result.
- **Commands**: start with one of these words and a space. You can turn off the ones you don't need
  under **Settings → Search → Commands**.

  | Type | To |
  | --- | --- |
  | `event dinner fri 7pm` | add a calendar event |
  | `timer 10 min pasta` | set a timer |
  | `alarm 7:30am weekdays` | set an alarm |
  | `web how tall is K2` | search the web with Google, Bing, DuckDuckGo, Brave Search or Ecosia |
  | `map KLCC` | search Google Maps, or Waze if you have it and pick it in settings |
  | `map home`, `map work` | get directions to the home or work saved in your maps app |
  | `ask Claude how tall is K2` | open a new chat in an AI app with your question typed in, ready to send |

  `ask` works with Claude, Gemini, ChatGPT, Copilot, Perplexity, DeepSeek and Grok. Leave out the
  name to choose from the ones you have installed.
- **Instant answers**: type a sum (`12*12`, `12 times 12`, `20% of 50`) or a time question (`time in tokyo`,
  `3pm est to tokyo`) and the answer appears at the top. Tap it to copy.
- **Quicklinks**: save web addresses under **Settings → Search → Quicklinks** and open them from
  search by name, or by a short alias such as `gh`.
- **Floating search over any app**: hold the power button to search from anywhere on your phone.
  Buttons under the bar start an event, timer, alarm, web search or question for an AI app in one
  tap.

### Voice search

Hold the space at the bottom of the home screen and speak, or tap the mic in the floating search.

- **Open an app by its name or its alias**: say "open Spotify", or, if you gave Touch 'n Go the alias
  `tng`, "open tng". It opens straight away, even if the name was slightly misheard.
- **Get directions or ask an AI app**: "take me home", "navigate to KLCC" and "ask Claude how tall is
  K2" open the right app straight away.
- **Anything else** goes into the search box with its results ready to tap, such as "set a timer for
  10 minutes". If nothing matches, it becomes a web search.
- **Hands-free start**: holding the power button opens the floating search already listening.
- **It learns from you**: if "open Obtainium" is heard as "open opinion" and finds nothing, pick
  Obtainium from the results. From then on "open opinion" opens it. You can undo this under
  **Settings → Voice → Learned names**.
- **Names it keeps mishearing** can be added under **Settings → Voice → Voice words**.

Voice search uses your phone's own speech recognition. You can turn it off under **Settings →
Voice**.

### Home screen, widgets and notes

- **Clock, date and today's events**: tap the time for your alarms and the date for your calendar.
  Showing today's events is optional; tap the line under the clock to allow it.
- **Widgets page** to the left of home, and a **notes page** to the right for quick notes, kept by
  day. Swipe sideways along the space at the bottom to move between them. You can turn either page
  off in settings.
- **Pinned notes**: touch and hold a note and choose **Pin to notifications** to keep it in your
  notifications. Tap it there to open your notes, or tap **Unpin** when you're done.

### Look and backup

- **Frosted glass design** in light or dark, or following your phone's theme.
- **Your own font** (.ttf or .otf) and font size.
- **Backup**: save your gestures, pie apps, aliases, notes, quicklinks and settings to a file. When
  you import it, add it to what you have or replace everything. If some of its apps aren't
  installed, you choose which of their gestures and pie apps to keep. Widgets and your own font
  aren't included, so set those up again on a new phone.

## Download and update

Download the latest `.apk` file from the [Releases](../../releases) page and open it on your phone.
Android will ask you to allow installs from your browser or file manager the first time. The app
isn't on the Play Store.

To update, download the newer `.apk` from the same page and open it. It installs over the old one
and keeps your gestures and settings. If you'd rather be told about updates,
[Obtainium](https://github.com/ImranR98/Obtainium) can follow this page for you: tap **Add App** and
paste `https://github.com/JinWei225/custom-gesture-launcher`.

## Making it your launcher (and how to leave safely)

- After installing, press Home and pick **Gessearch Launcher**. **Keep your existing launcher
  installed** as a safety net.
- To switch back, go to your phone's Settings → Apps → Default apps → **Home app**.
- If the launcher crashes 3 times, it opens in **Safe Mode**: a plain screen with buttons to open
  your apps, change your Home app, or try the normal home screen again. You're never locked out of
  your phone.

## First use

A short guided tour shows you around when you first open the home screen, and ends where you make
your first gesture. You can replay it from **Settings → System → Show the tours again**.

- **To open Settings**, swipe up from the space at the bottom and tap the gear icon.
- **To use the pie instead of gestures**, go to **Settings → Launching apps → Launch style**.
- **To search from any app with the power button**, turn on **Settings → Search → Quick search
  overlay**, then tap **Quick search trigger** and choose Gessearch as your digital assistant.

## Known limitations

- Gestures can't open an app's shortcuts, or call or text a contact, yet.
- Floating windows depend on your phone. Some phones and apps go to full screen anyway.
- The pie can't hold work profile apps. Open those from search or the app drawer.

## Contributing

Found a bug or have an idea? Please [open an issue](../../issues). Pull requests are welcome too, but
please open an issue first for larger changes. To build the app yourself, see
[DEVELOPMENT.md](DEVELOPMENT.md).

## License

[MIT](LICENSE) — do what you like with it, a copy of the license is appreciated.
