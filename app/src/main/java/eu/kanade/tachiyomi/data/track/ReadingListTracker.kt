package eu.kanade.tachiyomi.data.track

import kotlinx.serialization.Serializable

// KMK -->
/** One title of the "reading" list kept on a tracker's site. */
@Serializable
data class ReadingEntry(
    val remoteId: Long,
    val title: String,
    val coverUrl: String = "",
    /** The last chapter read there, when the list says it. */
    val progress: Double = 0.0,
    val trackingUrl: String = "",
)

/** A tracker that can send the list of what you are reading, to find those titles and add them to the library. */
interface ReadingListTracker : Tracker {
    /** The whole list. A tracker that answers in pages also gives each to [onPage] as it arrives. */
    suspend fun getReadingList(onPage: (List<ReadingEntry>) -> Unit): List<ReadingEntry>
}
// KMK <--
