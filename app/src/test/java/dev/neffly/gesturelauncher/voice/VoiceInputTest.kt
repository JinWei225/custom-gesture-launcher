package dev.neffly.gesturelauncher.voice

import android.os.Bundle
import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceInputTest {

    private val heard = mutableListOf<List<String>>()
    private val errors = mutableListOf<String>()

    private val voice = VoiceInput(RuntimeEnvironment.getApplication(), object : VoiceInput.Listener {
        override fun onResult(candidates: List<String>) { heard += candidates }
        override fun onError(message: String) { errors += message }
    })

    private fun start(): SpeechRecognizer {
        voice.start(emptyList())
        ShadowLooper.idleMainLooper()
        return ShadowSpeechRecognizer.getLatestSpeechRecognizer()
    }

    private fun results(text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
    }

    @Test
    fun `a session after a failed one has a recognizer of its own`() {
        val first = start()
        shadowOf(first).triggerOnError(SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
        assertEquals(listOf("Speech recognition stopped (error 11)"), errors)
        assertFalse(voice.active)

        val second = start()
        assertNotSame(first, second)
        shadowOf(second).triggerOnResults(results("open maps"))
        assertEquals(listOf(listOf("open maps")), heard)
    }

    @Test
    fun `a session after a finished one has a recognizer of its own`() {
        val first = start()
        shadowOf(first).triggerOnResults(results("one"))
        assertFalse(voice.active)
        assertNotSame(first, start())
    }

    @Test
    fun `a dropped session can't end the next one`() {
        val first = shadowOf(start())
        voice.cancel()
        start()
        first.triggerOnError(SpeechRecognizer.ERROR_CLIENT)
        assertTrue(voice.active)
        assertTrue(errors.isEmpty())
    }
}
