package dev.neffly.gesturelauncher

/**
 * The default-home entry point (`ACTION_MAIN` + `CATEGORY_HOME`).
 *
 * Kept separate from [MainActivity] (`CATEGORY_LAUNCHER`) with a different `taskAffinity` so the
 * OS never reuses a lingering `ACTIVITY_TYPE_HOME` task when the user taps the app icon from
 * another launcher after switching default launchers. On HyperOS 4, resuming a `type=home` task
 * from `com.miui.home`'s icon-launch transition leaves the pre-startup white overlay stuck until
 * its ~5 s safety timeout because the transition finds no non-HOME target surface to reparent.
 */
class HomeActivity : MainActivity()
