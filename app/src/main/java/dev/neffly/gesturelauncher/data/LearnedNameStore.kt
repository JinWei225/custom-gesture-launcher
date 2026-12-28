package dev.neffly.gesturelauncher.data

import android.content.Context
import kotlinx.serialization.Serializable

/**
 * What the recognizer writes for an app's name it can't hear ("opinion" for Obtainium), learned
 * from the app the user picked when "open opinion" found none. [heard] is as
 * [dev.neffly.gesturelauncher.voice.VoiceQuery.Resolution.Search.misheard] gives it. The app is
 * kept by package, for the reason [AppTagStore] does.
 */
@Serializable
data class LearnedName(val heard: String, val packageName: String)

/** Every [LearnedName], persisted as `learned_names.json` (see [JsonListFile]), oldest first. */
object LearnedNameStore {

    private val file = JsonListFile("learned_names.json", LearnedName.serializer())

    fun all(context: Context): List<LearnedName> = file.read(context)

    /** Adds [names]; one heard before now means its new app. */
    fun add(context: Context, names: List<LearnedName>) = file.update(context) { list ->
        (list + names).associateBy { it.heard }.values.toList()
    }

    fun replaceAll(context: Context, names: List<LearnedName>) = file.write(context, names)
}
