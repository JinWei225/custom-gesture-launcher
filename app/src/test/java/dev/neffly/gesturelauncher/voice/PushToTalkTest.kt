package dev.neffly.gesturelauncher.voice

import android.Manifest
import android.content.ComponentName
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.speech.RecognitionService
import android.view.View
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PushToTalkTest {

    @Test
    fun `granting the microphone does not start listening`() {
        val app = RuntimeEnvironment.getApplication()
        val service = ComponentName(app, "Recognizer")
        shadowOf(app.packageManager).addServiceIfNotPresent(service)
        shadowOf(app.packageManager)
            .addIntentFilterForService(service, IntentFilter(RecognitionService.SERVICE_INTERFACE))

        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        val activity = controller.get()
        val caption = TextView(activity).apply { visibility = View.GONE }
        val talk = PushToTalk(activity, caption)
        controller.setup()
        activity.setContentView(caption)

        talk.press()
        val request = shadowOf(activity).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.RECORD_AUDIO), request.requestedPermissions.toList())
        talk.lift()
        activity.onRequestPermissionsResult(
            request.requestCode, request.requestedPermissions, intArrayOf(PackageManager.PERMISSION_GRANTED)
        )

        assertEquals("Hold again to talk", caption.text.toString())
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(View.GONE, caption.visibility)
    }
}
