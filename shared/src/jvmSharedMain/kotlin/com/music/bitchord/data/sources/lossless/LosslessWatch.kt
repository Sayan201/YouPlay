package com.music.bitchord.data.sources.lossless

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

/**
 * Platform-neutral half of the lossless expiry watch: switching a lost session's source off, and
 * reporting it once lossless is actually in use. Android and desktop supply their own [switchOff]
 * and [inUse] flows; the phone also defaults to its source registry and effective quality.
 */
internal object LosslessWatch {

    /** [provider]'s session losses, starting with one already standing when collection begins. */
    fun lossesOf(provider: LosslessProvider): Flow<Unit> =
        provider.session.lost.onSubscription { if (provider.session.expired.value) emit(Unit) }

    /** How often a held session's end date is compared with the clock. */
    const val CHECK_EVERY_MS = 5 * 60_000L

    /**
     * A lost session switches its source off at once, so the switch and its status are never wrong,
     * whatever the quality. The notice waits until lossless is in use, is dropped if the listener
     * verifies again first, and a session is compared with the clock every [CHECK_EVERY_MS].
     */
    fun watchExpiry(
        scope: CoroutineScope,
        inUse: Flow<Boolean>,
        switchOff: (LosslessProvider) -> Boolean,
        notify: suspend (LosslessProvider) -> Unit,
    ) {
        LosslessProvider.all.forEach { provider ->
            val owed = MutableStateFlow(false)
            scope.launch { lossesOf(provider).collect { if (switchOff(provider)) owed.value = true } }
            // Belt and braces for the report above, which fires once: a session already gone
            // before this run is never reported again, and the row sat "on" with nothing behind it.
            scope.launch {
                provider.session.verified.collect { if (!it && !provider.session.expired.value) switchOff(provider) }
            }
            scope.launch {
                while (true) {
                    provider.session.renewOrCheck()
                    delay(CHECK_EVERY_MS)
                }
            }
            scope.launch {
                combine(owed, inUse) { due, wanted -> due && wanted }.distinctUntilChanged().collect { due ->
                    if (!due) return@collect
                    owed.value = false
                    if (provider.session.expired.value) notify(provider)
                }
            }
        }
    }
}
