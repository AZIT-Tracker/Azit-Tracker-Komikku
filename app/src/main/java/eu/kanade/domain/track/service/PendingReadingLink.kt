package eu.kanade.domain.track.service

import eu.kanade.tachiyomi.data.track.ReadingEntry
import java.util.concurrent.atomic.AtomicReference

// KMK -->
/**
 * The title picked in the reading list while its search is open: the next series added to the library is that one,
 * and is linked to it ([eu.kanade.domain.track.interactor.AddTracks.bindEnhancedTrackers], which every way of adding
 * a series goes through). Forgotten when the reading list shows again.
 */
object PendingReadingLink {
    data class Link(val trackerId: Long, val entry: ReadingEntry)

    private val pending = AtomicReference<Link?>(null)

    fun set(trackerId: Long, entry: ReadingEntry) = pending.set(Link(trackerId, entry))

    fun clear() = pending.set(null)

    /** The pending link, once. */
    fun take(): Link? = pending.getAndSet(null)
}
// KMK <--
