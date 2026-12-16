package app.lekha

import android.app.Activity
import android.os.Bundle

/**
 * A see-through screen with no content. It exists so that Android treats Lekha as on screen
 * for the moment it takes to start the recording service, then it closes itself.
 */
class QuickRecordActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RecordingService.start(this)
        finish()
    }
}
