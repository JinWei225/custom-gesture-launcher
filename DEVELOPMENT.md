# Developing Gessearch Launcher

Kotlin, classic Views/XML, JSON persistence, min SDK 26 (Android 8.0+). Built from
[`gesture-launcher-spec.md`](gesture-launcher-spec.md). For what the app does and how to use it, see
the [README](README.md).

## Building from source

1. **Open** this folder in Android Studio (File → Open). On first sync Studio will offer to
   install **SDK Platform 36** and build-tools if missing — accept. The Gradle wrapper is committed,
   so **Gradle 8.14.5** downloads itself on the first build.
2. Studio uses its **bundled JBR 21** to run Gradle (the system `java` on PATH may be too new for
   AGP — don't point Gradle at it if so). Verify under Settings → Build → Build Tools → Gradle →
   Gradle JDK.
3. **Run** the `app` configuration onto a device/emulator (API 26+), or build an APK via
   Build → Build Bundle(s)/APK(s) → Build APK(s).

Releases are signed with a dedicated key. A copy built from source in Android Studio is signed
with your own debug key instead, and Android won't install one over the other — uninstall first
when switching between the two.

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

## Tests

Automated tests run without a device. They cover the recognizer, search and commands, voice
phrases, backups, notes, the pie and the settings pages; launching apps, the floating search and
blur still need checking on a real phone.

## Suggested test order (safety before gestures)

1. Confirm the wallpaper shows, the space at the bottom opens search on a tap and the drawer on a
   swipe up, and you can set/unset the launcher as default. On a fresh install the tour should start
   by itself; Skip ends it for good, and Settings → System → Show the tours again brings it back,
   along with the search, widgets and notes tips.
2. Add 2–3 gestures and confirm recognition; a sloppy/unknown stroke should do nothing (or show
   the "not recognized" hint) rather than misfiring. Then switch to the pie
   and check the ring opens under your finger.
3. To exercise Safe Mode, temporarily throw in `MainActivity.onCreate`, crash 3×, confirm the Safe
   Mode screen appears, then remove the test crash.
4. Check both themes: the glass surfaces have to stay legible over a light *and* a dark wallpaper,
   which is the thing most likely to regress.
