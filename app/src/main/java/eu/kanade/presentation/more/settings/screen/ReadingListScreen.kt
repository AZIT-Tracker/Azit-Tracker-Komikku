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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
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
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetLibraryManga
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

    private class ReadingSections : ScreenModel {
        val byTracker = mutableStateMapOf<Long, Missing>()
    }

    /** For one tracker: the titles to add, or why its list could not be read. */
    private data class Missing(val entries: List<ReadingEntry>, val error: String? = null)

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val trackers = remember {
            Injekt.get<TrackerManager>().loggedInTrackers().filterIsInstance<ReadingListTracker>()
        }
        val cache = remember { ReadingListCache(File(context.cacheDir, "reading_lists")) }

        // Back on this screen: whatever was not added is no longer waiting for a series.
        LaunchedEffect(Unit) { PendingReadingLink.clear() }

        // Each tracker's section fills in as soon as it is ready, without waiting for the others.
        val sections = rememberScreenModel { ReadingSections() }.byTracker
        var refreshes by remember { mutableIntStateOf(0) }
        LaunchedEffect(refreshes) {
            val refresh = refreshes > 0
            if (refresh) sections.clear()
            trackers.forEach { tracker ->
                launch {
                    val (entries, error) = load(tracker, cache, refresh)
                    sections[tracker.id] = Missing(entries, error)
                }
            }
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(KMR.strings.reading_list_title),
                    navigateUp = navigator::pop,
                    actions = {
                        IconButton(onClick = { refreshes++ }) {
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
                                        TabText(text = tracker.name, badgeCount = sections[tracker.id]?.entries?.size)
                                    },
                                )
                            }
                        }
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                            val tracker = trackers[page]
                            val list = sections[tracker.id]
                            when {
                                list == null -> LoadingScreen()
                                list.error != null -> EmptyScreen(list.error)
                                list.entries.isEmpty() -> EmptyScreen(
                                    stringResource(KMR.strings.reading_list_none, tracker.name),
                                )
                                else -> LazyColumn(Modifier.fillMaxSize()) {
                                    items(list.entries, key = { it.remoteId }) { entry ->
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
/** What [tracker] says is being read that no library series is linked to (the links are read every time). */
private suspend fun load(
    tracker: ReadingListTracker,
    cache: ReadingListCache,
    refresh: Boolean,
): Pair<List<ReadingEntry>, String?> = withIOContext {
    try {
        val libraryIds = Injekt.get<GetLibraryManga>().await().map { it.manga.id }.toSet()
        val linked = Injekt.get<GetTracks>().await()
            .filter { it.trackerId == tracker.id && it.mangaId in libraryIds }
            .map { it.remoteId }
            .toSet()
        val account = (tracker.getUsername() + tracker.getPassword()).hashCode()
        val entries = cache.get(tracker.id, account, refresh) { tracker.getReadingList() }
        entries.filter { it.remoteId !in linked }.sortedBy { it.title.lowercase() } to null
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        logcat(LogPriority.WARN, e) { "Could not read the reading list of ${tracker.name}" }
        emptyList<ReadingEntry>() to (e.message ?: e::class.simpleName)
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
