package eu.kanade.tachiyomi.data.track

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

// KMK -->
class ReadingListCacheTest {

    @TempDir
    lateinit var directory: File

    private var time = 1_000L
    private var fetches = 0

    private val cache by lazy { ReadingListCache(directory) { time } }

    private suspend fun read(account: Int = 1, refresh: Boolean = false, offline: Boolean = false) =
        cache.get(5, account, refresh) {
            if (offline) throw IOException("offline")
            listOf(ReadingEntry(remoteId = (++fetches).toLong(), title = "Title"))
        }.single().remoteId

    @Test
    fun `a recent list is not asked again`() = runTest {
        read() shouldBe 1
        time += ReadingListCache.MAX_AGE
        read() shouldBe 1
    }

    @Test
    fun `an old list, a refresh or another account asks again`() = runTest {
        read() shouldBe 1
        time += ReadingListCache.MAX_AGE + 1
        read() shouldBe 2
        read(refresh = true) shouldBe 3
        read(account = 2) shouldBe 4
    }

    @Test
    fun `offline, the old list still serves, except on refresh`() = runTest {
        read() shouldBe 1
        time += ReadingListCache.MAX_AGE + 1
        read(offline = true) shouldBe 1
        shouldThrow<IOException> { read(refresh = true, offline = true) }
        shouldThrow<IOException> { read(account = 2, offline = true) }
    }
}
// KMK <--
