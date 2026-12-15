package eu.kanade.tachiyomi.util.chapter

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

// Azit -->
/** The Updates tab shows a chapter only when the series' chapter list does. */
@Execution(ExecutionMode.CONCURRENT)
class OnlyShownChaptersTest {

    private val hidingDuplicates = Manga.create().copy(id = 1, chapterFlags = Manga.CHAPTER_HIDE_DUPLICATES)

    private fun chapter(id: Long, number: Double, uploaded: Long = id) =
        Chapter.create().copy(id = id, mangaId = 1, chapterNumber = number, dateUpload = uploaded)

    /** Rows of the Updates tab: (manga id, chapter id). */
    private fun rows(vararg chapterIds: Long) = chapterIds.map { 1L to it }

    private fun List<Pair<Long, Long>>.shown(manga: Manga, list: List<Chapter>, hidden: Set<Long> = emptySet()) =
        onlyShownChapters(mapOf(manga.id to (manga to list)), hidden, { it.first }, { it.second })

    @Test
    fun `the copy of an excluded scanlator is left out`() {
        // Chapter 1977 exists three times: 1 and 2 are in the series' list, 3 is of an excluded scanlator.
        val list = listOf(chapter(1, 1977.0), chapter(2, 1977.0))

        rows(1, 2, 3).shown(hidingDuplicates, list) shouldBe rows(1)
    }

    @Test
    fun `an excluded scanlator is left out without Hide duplicate chapters too`() {
        val manga = hidingDuplicates.copy(chapterFlags = 0)

        rows(1, 2, 3).shown(manga, listOf(chapter(1, 1977.0), chapter(2, 1977.0))) shouldBe rows(1, 2)
    }

    @Test
    fun `a chapter hidden one by one does not stand for its copies`() {
        val list = listOf(chapter(1, 5.0), chapter(2, 5.0))

        rows(1, 2).shown(hidingDuplicates, list, hidden = setOf(1L)) shouldBe rows(2)
    }

    @Test
    fun `rows of a series that was not read are kept`() {
        rows(7).onlyShownChapters(emptyMap(), emptySet(), { it.first }, { it.second }) shouldBe rows(7)
    }
}
// Azit <--
