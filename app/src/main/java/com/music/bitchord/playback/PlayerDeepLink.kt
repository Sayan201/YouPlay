package com.music.bitchord.playback

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A request from outside the app to open the full player.
 *
 * Tapping a widget's artwork should land on the now-playing sheet, and there is
 * nothing to hand that intent to: whether the sheet is up is `showNowPlaying`, a
 * `remember`ed boolean inside `BitChordApp`, which only exists once the
 * composition is running and which
 * [MainActivity][com.music.bitchord.MainActivity] cannot reach. Because the
 * activity is `singleTask`, the intent also arrives down two different paths
 * depending on whether the app happened to be alive — `onCreate` for a cold
 * launch, `onNewIntent` for every other time — so both relay through here and
 * the composition watches this.
 */
object PlayerDeepLink {

    /** Set on the widget's artwork intent. Nothing else sets it. */
    const val EXTRA_OPEN_PLAYER = "bitchord.openPlayer"

    /** Optional destination for Quick Mixes / Bento widget shortcuts. */
    const val EXTRA_WIDGET_DESTINATION = "bitchord.widgetDestination"
    const val DEST_REPLAY = "replay"
    const val DEST_LIKED = "liked"
    const val DEST_SUPERMIX = "supermix"
    const val DEST_LIBRARY = "library"

    private val _pending = MutableStateFlow(false)

    /** Whether a request is outstanding. Cleared by [handled]. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    private val _destination = MutableStateFlow<String?>(null)
    val destination: StateFlow<String?> = _destination.asStateFlow()

    /** Reads an incoming intent, and reports whether it asked for the player or a shortcut. */
    fun consume(intent: Intent?): Boolean {
        if (intent == null) return false
        var handled = false
        val dest = intent.getStringExtra(EXTRA_WIDGET_DESTINATION)
        if (!dest.isNullOrBlank()) {
            intent.removeExtra(EXTRA_WIDGET_DESTINATION)
            _destination.value = dest
            handled = true
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) {
            // Cleared off the intent as well. A singleTask activity keeps the intent
            // that launched it, and getIntent() returns the same one after every
            // configuration change — left in place, a widget tap would reopen the
            // sheet each time the device changed theme or font size.
            intent.removeExtra(EXTRA_OPEN_PLAYER)
            _pending.value = true
            handled = true
        }
        return handled
    }

    /**
     * Called once the player has actually been opened.
     *
     * The flag has to be cleared by whoever acts on it, not by whoever set it:
     * this object outlives the composition, so a request left standing would be
     * served again by the next composition — which is to say, the sheet would
     * spring back open the first time the activity was recreated after the user
     * dismissed it.
     */
    fun handled() {
        _pending.value = false
    }

    fun destinationHandled() {
        _destination.value = null
    }
}
