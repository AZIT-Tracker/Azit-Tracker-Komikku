package eu.kanade.tachiyomi.data.track

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.time.Duration.Companion.hours

// KMK -->
/**
 * The reading lists last sent by the trackers, so the "Add from reading list" screen doesn't ask again every time it
 * shows: a list is read again once it is older than [MAX_AGE], or when asked to.
 */
class ReadingListCache(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
) {

    @Serializable
    private data class Saved(val account: Int, val readAt: Long, val entries: List<ReadingEntry>)

    /**
     * The list of [trackerId] for [account] (another account's list is never shown): the saved one while it is recent,
     * else [fetch]ed. When the tracker can't be reached the saved one still serves, unless [refresh] was asked.
     */
    suspend fun get(
        trackerId: Long,
        account: Int,
        refresh: Boolean,
        fetch: suspend () -> List<ReadingEntry>,
    ): List<ReadingEntry> {
        val file = File(directory, "reading_list_$trackerId.json")
        val saved = runCatching { Json.decodeFromString<Saved>(file.readText()) }.getOrNull()
            ?.takeIf { it.account == account }
        if (!refresh && saved != null && now() - saved.readAt in 0..MAX_AGE) return saved.entries
        return try {
            fetch().also { entries ->
                runCatching {
                    directory.mkdirs()
                    file.writeText(Json.encodeToString(Saved(account, now(), entries)))
                }
            }
        } catch (e: Exception) {
            if (refresh || saved == null || e is kotlin.coroutines.cancellation.CancellationException) throw e
            saved.entries
        }
    }

    companion object {
        val MAX_AGE = 6.hours.inWholeMilliseconds
    }
}
// KMK <--
