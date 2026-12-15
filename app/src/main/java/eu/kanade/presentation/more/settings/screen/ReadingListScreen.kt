package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.track.service.PendingReadingLink
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.formatChapterNumber
import eu.kanade.tachiyomi.data.track.ReadingEntry
import eu.kanade.tachiyomi.data.track.ReadingListCache
import eu.kanade.tachiyomi.data.track.ReadingListTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.ui.browse.source.SourcesScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

// KMK -->
/**
 * Settings -> Tracking -> "Add from reading list": the other way round from [UnlinkedEntriesScreen]. One tab per
 * tracker that sends what you are reading, listing the titles no series of the library is linked to. Tap one to search
 * it in your sources; the series you then add to the library is linked to it.
 */
class ReadingListScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val model = rememberScreenModel { ReadingListModel(ReadingListCache(File(context.cacheDir, "reading_lists"))) }
        val trackers = model.trackers

        LaunchedEffect(Unit) {
            // Back on this screen: whatever was not added is no longer waiting for a series.
            PendingReadingLink.clear()
            // What was linked meanwhile leaves the lists; the lists themselves are not asked again.
            model.readLinks()
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(KMR.strings.reading_list_title),
                    navigateUp = navigator::pop,
                    actions = {
                        IconButton(onClick = model::refresh) {
                            Icon(Icons.Outlined.Refresh, stringResource(MR.strings.action_webview_refresh))
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            when {
                trackers.isEmpty() -> EmptyScreen(
                    stringRes = KMR.strings.reading_list_no_tracker,
                    modifier = Modifier.padding(contentPadding),
                )
                else -> {
                    val pagerState = rememberPagerState { trackers.size }
                    val scope = rememberCoroutineScope()
                    Column(Modifier.padding(contentPadding)) {
                        PrimaryScrollableTabRow(selectedTabIndex = pagerState.currentPage, edgePadding = 0.dp) {
                            trackers.forEachIndexed { index, tracker ->
                                Tab(
                                    selected = pagerState.currentPage == index,
                                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                                    text = {
                                        TabText(text = tracker.name, badgeCount = model.missing(tracker.id)?.size)
                                    },
                                )
                            }
                        }
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                            val tracker = trackers[page]
                            val list = model.lists[tracker.id]
                            val missing = model.missing(tracker.id)
                            when {
                                list?.error != null -> EmptyScreen(list.error)
                                missing == null || (missing.isEmpty() && list?.loading == true) -> LoadingScreen()
                                missing.isEmpty() -> EmptyScreen(
                                    stringResource(KMR.strings.reading_list_none, tracker.name),
                                )
                                // What has arrived can be used while the rest is still being read
                                else -> LazyColumn(Modifier.fillMaxSize()) {
                                    if (list?.loading == true) {
                                        item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                                    }
                                    items(missing, key = { it.remoteId }) { entry ->
                                        ReadingRow(
                                            entry = entry,
                                            onClick = {
                                                PendingReadingLink.set(tracker.id, entry)
                                                navigator.push(
                                                    SourcesScreen(SourcesScreen.SmartSearchConfig(entry.title)),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// KMK -->
/** The lists, read in the screen model's scope: they keep loading while a title is being searched. */
private class ReadingListModel(private val cache: ReadingListCache) : ScreenModel {

    data class TrackerList(
        val entries: List<ReadingEntry> = emptyList(),
        val loading: Boolean = true,
        val error: String? = null,
    )

    val trackers = Injekt.get<TrackerManager>().loggedInTrackers().filterIsInstance<ReadingListTracker>()
    val lists = mutableStateMapOf<Long, TrackerList>()
    private val linked = mutableStateMapOf<Long, Set<Long>>()
    private val jobs = mutableMapOf<Long, Job>()

    init {
        trackers.forEach { load(it, refresh = false) }
    }

    fun refresh() = trackers.forEach { load(it, refresh = true) }

    /** The titles of [trackerId] no library series is linked to; null until something is known. */
    fun missing(trackerId: Long): List<ReadingEntry>? {
        val list = lists[trackerId] ?: return null
        val ids = linked[trackerId] ?: return null
        return list.entries.filter { it.remoteId !in ids }
    }

    suspend fun readLinks() {
        val byTracker = withIOContext {
            val libraryIds = Injekt.get<GetFavorites>().await().map { it.id }.toSet()
            Injekt.get<GetTracks>().await()
                .filter { it.mangaId in libraryIds }
                .groupBy({ it.trackerId }, { it.remoteId })
        }
        trackers.forEach { linked[it.id] = byTracker[it.id].orEmpty().toSet() }
    }

    private fun load(tracker: ReadingListTracker, refresh: Boolean) {
        jobs[tracker.id]?.cancel()
        lists[tracker.id] = TrackerList()
        jobs[tracker.id] = screenModelScope.launch {
            lists[tracker.id] = try {
                val account = (tracker.getUsername() + tracker.getPassword()).hashCode()
                val entries = withIOContext {
                    cache.get(tracker.id, account, refresh) {
                        val arrived = mutableListOf<ReadingEntry>()
                        tracker.getReadingList { page ->
                            arrived += page.sortedBy { it.title.lowercase() }
                            lists[tracker.id] = TrackerList(arrived.toList())
                        }
                    }
                }
                TrackerList(entries.sortedBy { it.title.lowercase() }, loading = false)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                logcat(LogPriority.WARN, e) { "Could not read the reading list of ${tracker.name}" }
                TrackerList(loading = false, error = e.message ?: e::class.simpleName)
            }
        }
    }
}
// KMK <--

@Composable
private fun ReadingRow(entry: ReadingEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MangaCover.Book(data = entry.coverUrl, modifier = Modifier.height(64.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.progress > 0) {
                Text(
                    text = stringResource(KMR.strings.reading_list_progress, formatChapterNumber(entry.progress)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
// KMK <--
