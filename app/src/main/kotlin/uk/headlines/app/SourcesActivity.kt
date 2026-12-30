package uk.headlines.app

import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class SourcesActivity : ComponentActivity() {
    companion object { const val DETAIL = "open_source_details" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val (catalog, bulletins, initial) = withContext(Dispatchers.IO) {
                val catalog = SourceCatalog.get(applicationContext)
                val bulletins = Bulletins(applicationContext)
                Triple(catalog, bulletins, catalog.all().map { listing(it, bulletins) })
            }
            headlinesContent {
                Sources(catalog, bulletins, initial, intent.getStringExtra(DETAIL)) { destination ->
                    if (destination == Destination.Library) {
                        startActivity(android.content.Intent(this@SourcesActivity, DownloadsActivity::class.java))
                    }
                    refreshWidgets(this@SourcesActivity)
                    finish()
                }
            }
        }
    }
}

internal fun listing(source: SourceCatalog.Source, bulletins: Bulletins) =
    SourceListing(source, bulletins.averageSeconds(source), bulletins.savedUpdate(source),
        if (bulletins.savedUpdate(source) == 0L) null else bulletins.saved(source)?.let { bulletins.links(it) }?.let { coverage(it.transcript(), it.chapters()) }
            ?.takeIf { it != Coverage.Neither })

private enum class SourceSection(val label: Int) {
    ALL(R.string.section_all), QUICK(R.string.quick_news), WORLD(R.string.section_world), HOURLY(R.string.section_hourly),
    DAILY(R.string.section_daily), WEEKLY(R.string.section_weekly), REGIONAL(R.string.section_regional),
    BULLETINS(R.string.section_bulletins), BRIEFINGS(R.string.section_briefings),
    ROUNDUPS(R.string.section_roundups), EXTENDED(R.string.section_extended),
    ANALYSIS(R.string.section_analysis), BUSINESS(R.string.section_business), CUSTOM(R.string.section_custom);

    fun includes(source: SourceCatalog.Source): Boolean = when (this) {
        ALL -> true
        QUICK -> source.newsType == "Bulletin" || source.newsType == "Briefing"
        WORLD -> source.worldNews
        HOURLY -> source.cadence == "Hourly"
        DAILY -> source.cadence == "Daily" || source.cadence == "Weekdays"
        WEEKLY -> source.cadence == "Weekly"
        REGIONAL -> source.area.isNotEmpty() && !source.worldNews
        BULLETINS -> source.newsType == "Bulletin"
        BRIEFINGS -> source.newsType == "Briefing"
        ROUNDUPS -> source.newsType == "Roundup"
        EXTENDED -> source.newsType == "Extended briefing"
        ANALYSIS -> source.newsType == "Analysis"
        BUSINESS -> source.newsType == "Business"
        CUSTOM -> source.newsType == "Custom feed"
    }
}

private enum class SourceSort(val label: Int) {
    BEST(R.string.sort_best), NAME(R.string.sort_name), NEWEST(R.string.sort_newest),
    SHORTEST(R.string.sort_shortest), NEWS_TYPE(R.string.sort_type), REGION(R.string.source_region)
}

private enum class RuntimeFilter(val label: Int, val range: IntRange) {
    ANY(R.string.source_duration, 0..Int.MAX_VALUE),
    SHORT(R.string.source_duration_short, 1..299),
    MEDIUM(R.string.source_duration_medium, 300..599),
    LONG(R.string.source_duration_long, 600..1199),
    EXTENDED(R.string.source_duration_extended, 1200..Int.MAX_VALUE),
    UNKNOWN(R.string.source_duration_unknown, 0..0),
}

internal enum class TagKind(val label: Int) {
    REGION(R.string.source_region), PROVIDER(R.string.source_provider), TOPIC(R.string.source_topic),
}

internal data class SourceTag(val kind: TagKind, val value: String) {
    val key get() = "${kind.name}:$value"
}

internal data class SourceListing(val source: SourceCatalog.Source, val seconds: Int, val updated: Long, val text: Coverage? = null) {
    val tags = buildList {
        listOf(source.region, source.area).filter { it.isNotBlank() }.distinct()
            .forEach { add(SourceTag(TagKind.REGION, it)) }
        add(SourceTag(TagKind.PROVIDER, source.provider))
        (source.tags + listOf(source.newsType, source.cadence)).filter { it.isNotBlank() }.distinct()
            .forEach { add(SourceTag(TagKind.TOPIC, it)) }
    }
    val tagKeys = tags.mapTo(HashSet()) { it.key }
    val index = SourceSearch(source.title, source.provider, tags.joinToString(" ") { it.value },
        source.description + " " + source.summary)
    val subtitle = listOf(source.provider.takeUnless { source.title.contains(it, ignoreCase = true) },
        source.region, source.newsType).filterNotNull().filter(String::isNotBlank).distinct().joinToString(" · ")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun Sources(catalog: SourceCatalog, bulletins: Bulletins, initial: List<SourceListing>, initialDetail: String? = null, done: (Destination) -> Unit) {
    val original = remember { catalog.selected().map { it.id } }
    // Keep search and scroll state across tabs, but never restore an old queue over a new selection.
    var baseline by rememberSaveable { mutableStateOf<List<String>>(ArrayList(original)) }
    var selected by rememberSaveable { mutableStateOf<List<String>>(ArrayList(original)) }
    var beforeClear by rememberSaveable { mutableStateOf<List<String>?>(null) }
    if (baseline != original) {
        beforeClear = null
        baseline = ArrayList(original)
        selected = ArrayList(original)
    }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showCoverage by rememberSaveable { mutableStateOf(false) }
    var unselectedOnly by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var addFeed by rememberSaveable { mutableStateOf(false) }
    var myBriefing by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf(initialDetail) }
    var section by rememberSaveable { mutableStateOf(SourceSection.ALL) }
    var region by rememberSaveable { mutableStateOf<String?>(null) }
    var provider by rememberSaveable { mutableStateOf<String?>(null) }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    var runtime by rememberSaveable { mutableStateOf(RuntimeFilter.ANY) }
    var sort by rememberSaveable { mutableStateOf(SourceSort.BEST) }
    var listings by remember(initial) { mutableStateOf(initial) }
    if (showCoverage) PublisherCoverage(listings, bulletins) { showCoverage = false }
    val sections = remember(listings) { SourceSection.entries.filter { section ->
        section == SourceSection.ALL || listings.any { section.includes(it.source) }
    } }
    val byId = remember(listings) { listings.associateBy { it.source.id } }
    val tagOptions = remember(listings) {
        listings.flatMap { it.tags }.distinct().groupBy { it.kind }.mapValues { entry ->
            entry.value.map { it.value }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        }
    }
    val selectedSet = remember(selected) { selected.toHashSet() }
    val ordered = remember(listings, sort) {
        val name = compareBy<SourceListing, String>(String.CASE_INSENSITIVE_ORDER) { it.source.title }
        listings.sortedWith(when (sort) {
            SourceSort.BEST, SourceSort.NAME -> name
            SourceSort.NEWEST -> compareByDescending<SourceListing> { it.updated }.then(name)
            SourceSort.SHORTEST -> compareBy<SourceListing> { if (it.seconds > 0) it.seconds else Int.MAX_VALUE }.then(name)
            SourceSort.NEWS_TYPE -> compareBy<SourceListing> { it.source.newsType }.then(name)
            SourceSort.REGION -> compareBy<SourceListing> { it.source.region.ifEmpty { "\uFFFF" } }.then(name)
        })
    }
    val filters = remember(region, provider, topic) {
        listOfNotNull(region?.let { SourceTag(TagKind.REGION, it) }, provider?.let { SourceTag(TagKind.PROVIDER, it) },
            topic?.let { SourceTag(TagKind.TOPIC, it) }).map { it.key }
    }
    val search = remember(query) { SourceQuery(query) }
    val matches = remember(ordered, search, sort) {
        if (search.phrase.isEmpty()) ordered else {
            val scored = ordered.mapNotNull { item -> item.index.score(search)?.let { item to it } }
            (if (sort == SourceSort.BEST) scored.sortedBy { it.second } else scored).map { it.first }
        }
    }
    val excluded = if (unselectedOnly) selectedSet else emptySet()
    val browse = remember(matches, section, filters, runtime, excluded) {
        matches.filter { listing ->
            section.includes(listing.source) && (section != SourceSection.QUICK || listing.seconds in 1..300) &&
                listing.seconds in runtime.range &&
                listing.tagKeys.containsAll(filters) && listing.source.id !in excluded
        }
    }
    val briefing = remember(byId, selected) { selected.mapNotNull(byId::get) }
    val browseList = rememberLazyListState()
    val briefingList = rememberLazyListState()
    val criteria = listOf(query, section, region, provider, topic, runtime, sort, unselectedOnly)
    var previous by remember { mutableStateOf(criteria) }
    LaunchedEffect(criteria) {
        if (previous != criteria) browseList.scrollToItem(0)
        previous = criteria
    }
    fun clearFilters() {
        unselectedOnly = false
        section = SourceSection.ALL
        region = null
        provider = null
        topic = null
        runtime = RuntimeFilter.ANY
    }
    fun chooseTag(tag: SourceTag) {
        clearFilters()
        query = ""
        when (tag.kind) {
            TagKind.REGION -> region = tag.value
            TagKind.PROVIDER -> provider = tag.value
            TagKind.TOPIC -> topic = tag.value
        }
        myBriefing = false
        detailId = null
    }
    fun toggle(id: String) {
        beforeClear = null
        selected = ArrayList(if (id in selectedSet) selected - id else selected + id)
    }
    fun move(id: String, target: String): Boolean {
        val from = selected.indexOf(id)
        val to = selected.indexOf(target)
        if (from < 0 || to < 0 || from == to) return false
        selected = ArrayList(selected).apply { add(to, removeAt(from)) }
        return true
    }

    val reorder = rememberBriefingReorder(briefingList, selected, ::move)
    val detail = byId[detailId]
    var destination by remember { mutableStateOf(Destination.Home) }
    fun leave() {
        when {
            detail != null && initialDetail == null -> detailId = null
            selected != original -> confirmExit = true
            else -> done(destination)
        }
    }
    fun save() {
        confirmExit = false
        catalog.setSelected(selected.mapNotNull(catalog::find))
        done(destination)
    }
    BackHandler { leave() }
    if (confirmExit) AlertDialog(
        onDismissRequest = { confirmExit = false; destination = Destination.Home },
        title = { Text(stringResource(R.string.source_save_changes)) },
        confirmButton = { TextButton(onClick = ::save) { Text(stringResource(R.string.source_save)) } },
        dismissButton = { TextButton(onClick = { confirmExit = false; beforeClear = null; selected = ArrayList(original); done(destination) }) { Text(stringResource(R.string.source_discard)) } },
    )
    HeadlinesScreen(
        bottomBar = {
            if (detail == null) AppNavigation(Destination.Sources) {
                if (it != Destination.Sources) {
                    destination = it
                    leave()
                }
            }
        },
        title = stringResource(if (detail == null) R.string.sources_title else R.string.source_details),
        navigation = {
            IconButton(onClick = ::leave,
                modifier = Modifier.padding(start = 8.dp)) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.source_back))
            }
        },
        actions = {
            if (detail == null) Button(
                onClick = ::save,
            ) { ActionLabel(R.drawable.ic_check, stringResource(R.string.source_done)) }
        },
    ) {
        if (detail != null) {
            SourceDetails(detail, bulletins, detail.source.id in selectedSet, { toggle(detail.source.id) }, ::chooseTag)
        } else Column(Modifier.fillMaxSize().imePadding()) {
            SecondaryTabRow(selectedTabIndex = if (myBriefing) 1 else 0) {
                Tab(selected = !myBriefing, onClick = { myBriefing = false },
                    text = { Text(stringResource(R.string.source_browse)) })
                Tab(selected = myBriefing, onClick = { focus.clearFocus(); myBriefing = true },
                    text = { Text(stringResource(R.string.source_my_briefing, selected.size)) })
            }
            Crossfade(targetState = myBriefing, animationSpec = tween(150), label = "source tabs") { isBriefing ->
                if (isBriefing) {
                    LazyColumn(
                        state = briefingList,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        item(key = "reorder-heading") {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (briefing.isNotEmpty() && briefing.all { it.seconds > 0 }) {
                                    Text(stringResource(R.string.source_total, runtimeLabel(briefing.sumOf { it.seconds })),
                                        style = MaterialTheme.typography.titleMedium)
                                }
                                if (briefing.isEmpty()) {
                                    EmptyState(R.string.nothing_selected, R.string.fresh_hint,
                                        R.drawable.ic_sections, R.string.source_browse) {
                                        query = ""
                                        clearFilters()
                                        myBriefing = false
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        beforeClear?.let { previous ->
                                            TextButton(onClick = { selected = ArrayList(previous); beforeClear = null }) {
                                                Text(stringResource(R.string.undo_clear))
                                            }
                                        }
                                        TextButton(onClick = {
                                            selected = ArrayList(catalog.starter().map { it.id })
                                            beforeClear = null
                                        }) { Text(stringResource(R.string.use_starter)) }
                                    }
                                } else {
                                    Text(stringResource(R.string.source_reorder_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = {
                                        beforeClear = ArrayList(selected)
                                        selected = emptyList()
                                    }) { Text(stringResource(R.string.start_fresh)) }
                                }
                            }
                        }
                        items(briefing, key = { it.source.id }) { listing ->
                            val id = listing.source.id
                            val active = reorder.dragged == id
                            val placement = if (active || reorder.settlingId == id) Modifier else Modifier.animateItem()
                            val shape = MaterialTheme.shapes.medium
                            SourceRow(listing, selected = true, showUpdated = false,
                                modifier = with(reorder) { placement.dragFeedback(id, shape) },
                                lifted = active, onOpen = { detailId = id }, onToggle = { toggle(id) },
                                handle = { ReorderHandle(listing.source.title, id, selected, reorder, ::move) })
                        }
                    }
                } else {
                    val active = buildList<Pair<String, () -> Unit>> {
                        if (runtime != RuntimeFilter.ANY) add(stringResource(runtime.label) to { runtime = RuntimeFilter.ANY })
                        if (section != SourceSection.ALL) add(stringResource(section.label) to { section = SourceSection.ALL })
                        region?.let { add(it to { region = null }) }
                        provider?.let { add(it to { provider = null }) }
                        topic?.let { add(it to { topic = null }) }
                        if (unselectedOnly) add(stringResource(R.string.source_unselected) to { unselectedOnly = false })
                    }
                    val count = pluralStringResource(R.plurals.source_count, browse.size, browse.size)
                    if (showFilters) FilterSheet(count, active.isNotEmpty(), ::clearFilters, { showFilters = false }) {
                        FilterHeading(R.string.source_duration)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RuntimeFilter.entries.drop(1).forEach { band ->
                                FilterChip(selected = runtime == band,
                                    onClick = { runtime = if (runtime == band) RuntimeFilter.ANY else band },
                                    label = { Text(stringResource(band.label)) })
                            }
                        }
                        FilterHeading(R.string.source_narrow)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SourceMenu(stringResource(R.string.source_section), section, SourceSection.ALL,
                                sections, { stringResource(it.label) }, { section = it })
                            for ((kind, current, choose) in listOf(
                                Triple(TagKind.REGION, region, { value: String? -> region = value }),
                                Triple(TagKind.PROVIDER, provider, { value: String? -> provider = value }),
                                Triple(TagKind.TOPIC, topic, { value: String? -> topic = value }),
                            )) {
                                val label = stringResource(kind.label)
                                SourceMenu(label, current, null, listOf(null) + tagOptions[kind].orEmpty(),
                                    { it ?: label }, choose, if (kind == TagKind.REGION) R.drawable.ic_region else null)
                            }
                            FilterChip(selected = unselectedOnly, onClick = { unselectedOnly = !unselectedOnly },
                                label = { Text(stringResource(R.string.source_unselected)) })
                        }
                    }
                    LazyColumn(
                        state = browseList,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        stickyHeader(key = "search") {
                            SourceSearchBar(query, { query = it }, active.size) { showFilters = true }
                        }
                        if (active.isNotEmpty() || query.isBlank()) item(key = "filters") {
                            key(active.map { it.first }) {
                                Row(Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (active.isEmpty()) {
                                        QuickFilter(R.string.publisher_text) { showCoverage = true }
                                        QuickFilter(R.string.source_duration_short) { runtime = RuntimeFilter.SHORT }
                                        QuickFilter(R.string.section_world) { section = SourceSection.WORLD }
                                        QuickFilter(R.string.section_daily) { section = SourceSection.DAILY }
                                        QuickFilter(R.string.source_unselected) { unselectedOnly = true }
                                    } else {
                                        active.forEach { (label, remove) ->
                                            InputChip(selected = true, onClick = remove, label = { Text(label) },
                                                trailingIcon = { Icon(painterResource(R.drawable.ic_close),
                                                    stringResource(R.string.source_clear_one, label), Modifier.size(16.dp)) })
                                        }
                                        if (active.size > 1) TextButton(onClick = ::clearFilters) {
                                            Text(stringResource(R.string.source_clear_filters))
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "results") {
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                Text(count, style = MaterialTheme.typography.labelLarge)
                                SourceMenu(stringResource(R.string.source_sort), sort, SourceSort.BEST, SourceSort.entries,
                                    { stringResource(it.label) }, { sort = it }, R.drawable.ic_sort)
                                TextButton(onClick = { focus.clearFocus(); addFeed = true }) {
                                    ActionLabel(R.drawable.ic_add, stringResource(R.string.source_add_feed))
                                }
                            }
                        }
                        if (browse.isEmpty()) item(key = "empty") {
                            EmptyState(R.string.source_empty, R.string.reset_hint, action = R.string.reset_results) {
                                focus.clearFocus()
                                query = ""
                                clearFilters()
                            }
                        }
                        items(browse, key = { it.source.id }) { listing ->
                            SourceRow(listing, listing.source.id in selectedSet, sort == SourceSort.NEWEST,
                                browseList = browseList,
                                onOpen = { detailId = listing.source.id }, onToggle = { toggle(listing.source.id) })
                        }
                    }
                }
            }
        }
    }
    if (addFeed) AddFeedDialog(catalog, { addFeed = false }) { source ->
        if (source.id !in byId) listings = listings + listing(source, bulletins)
        if (source.id !in selectedSet) toggle(source.id)
        myBriefing = true
        addFeed = false
    }
}

@Composable
private fun SourceSearchBar(query: String, change: (String) -> Unit, filterCount: Int, filters: () -> Unit) {
    val focus = LocalFocusManager.current
    Surface {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextField(value = query, onValueChange = change,
                placeholder = { Text(stringResource(R.string.source_search), maxLines = 1,
                    overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search_source), null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { change("") }) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.source_clear_search))
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent),
                modifier = Modifier.weight(1f))
            FilledTonalIconButton(onClick = { focus.clearFocus(); filters() },
                modifier = Modifier.size(52.dp)) {
                BadgedBox(badge = { if (filterCount > 0) Badge { Text(filterCount.toString()) } }) {
                    Icon(painterResource(R.drawable.ic_filters), stringResource(R.string.source_filters))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    count: String,
    hasFilters: Boolean,
    clear: () -> Unit,
    close: () -> Unit,
    content: @Composable () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.source_filters), Modifier.weight(1f))
                TextButton(onClick = clear, enabled = hasFilters) {
                    Text(stringResource(R.string.source_clear_filters))
                }
            }
            content()
            Button(onClick = close,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.source_show_matches, count))
            }
        }
    }
}

@Composable
private fun FilterHeading(label: Int) {
    Text(stringResource(label), Modifier.padding(top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun QuickFilter(label: Int, choose: () -> Unit) {
    FilterChip(selected = false, onClick = choose, label = { Text(stringResource(label)) })
}

@Composable
private fun SourceRow(
    listing: SourceListing,
    selected: Boolean,
    showUpdated: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    lifted: Boolean = false,
    browseList: LazyListState? = null,
    handle: (@Composable () -> Unit)? = null,
) {
    val source = listing.source
    val runtime = runtimeLabel(listing.seconds)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = when {
        lifted -> MaterialTheme.colorScheme.primaryContainer
        handle != null -> MaterialTheme.colorScheme.surfaceContainerLow
        selected -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }) {
        Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.source_details), onClick = onOpen)
                .padding(start = 10.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceCover(source, 52, browseList)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(source.title, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listing.subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(runtime, source.cadence, listing.text?.let { stringResource(it.label) }).filter(String::isNotBlank).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    if (showUpdated) Text(savedLabel(listing.updated), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SourceToggle(source.title, selected, remove = handle != null, onToggle)
            handle?.invoke()
        }
    }
}

@Composable
private fun SourceToggle(title: String, selected: Boolean, remove: Boolean, onToggle: () -> Unit) {
    val label = stringResource(if (selected) R.string.source_remove_title else R.string.source_add_title, title)
    val icon = when {
        remove -> R.drawable.ic_remove
        selected -> R.drawable.ic_check
        else -> R.drawable.ic_add
    }
    if (selected && !remove) {
        FilledTonalIconButton(onClick = onToggle, colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        )) { Icon(painterResource(icon), label) }
    } else IconButton(onClick = onToggle) { Icon(painterResource(icon), label) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceDetails(listing: SourceListing, bulletins: Bulletins, selected: Boolean, toggle: () -> Unit, filter: (SourceTag) -> Unit) {
    val source = listing.source
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SourceCover(source, 96)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(source.title, style = MaterialTheme.typography.headlineMedium)
                if (source.provider != source.title) Text(source.provider, style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(source.summary, style = MaterialTheme.typography.bodyLarge)
        SourcePreview(source)
        val context = androidx.compose.ui.platform.LocalContext.current
        EditSuggestions(source, bulletins)
        if (remember(context, source.id) { source.id in briefingMembers(context) }) {
            OutlinedButton(onClick = {
                context.startActivity(android.content.Intent(context, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.SOURCE, source.id))
            }, modifier = Modifier.fillMaxWidth()) {
                ActionLabel(R.drawable.ic_settings, stringResource(R.string.source_playback))
            }
        }
        if (selected) OutlinedButton(onClick = toggle) {
            ActionLabel(R.drawable.ic_check, stringResource(R.string.source_remove_briefing))
        } else Button(onClick = toggle) {
            ActionLabel(R.drawable.ic_add, stringResource(R.string.source_add_briefing))
        }
        HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle(stringResource(R.string.source_editions))
            Text(listOfNotNull(runtimeLabel(listing.seconds), source.cadence, listing.text?.let { stringResource(it.label) }).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge)
            Text(savedLabel(listing.updated), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
            SectionTitle(stringResource(R.string.source_related))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listing.tags.distinctBy { it.value }.forEach { tag ->
                    AssistChip(onClick = { filter(tag) }, label = { Text(tag.value) })
                }
            }
        }
    }
}

@Composable
private fun EditSuggestions(source: SourceCatalog.Source, bulletins: Bulletins) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var history by remember(source.id) { mutableStateOf<ScanHistory.Summary?>(null) }
    var enabled by remember(source.id) { mutableStateOf(source.scanAds) }
    val scope = rememberCoroutineScope()
    DisposableEffect(source.id) {
        val prefs = PlayerSettings(context).values
        val scans = context.getSharedPreferences("bulletins", android.content.Context.MODE_PRIVATE)
        val observer = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == source.id + ".scans") history = bulletins.scanSummary(source)
        }
        scans.registerOnSharedPreferenceChangeListener(observer)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            enabled = DownloadAnalysis.scanAds(context, source)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        val job = scope.launch {
            enabled = DownloadAnalysis.scanAds(context, source)
            history = withContext(Dispatchers.IO) { bulletins.scanSummary(source) }
        }
        onDispose {
            job.cancel()
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            scans.unregisterOnSharedPreferenceChangeListener(observer)
        }
    }
    val data = history ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_sections), null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.edit_suggestions), style = MaterialTheme.typography.titleMedium)
            }
            val advice = when {
                !enabled -> R.string.ads_unchecked
                data.matched() > 0 -> R.string.ads_review
                data.possible() > 0 -> R.string.ads_uncertain
                source.sponsorBreaks -> R.string.ads_monitor
                data.checked() >= 5 -> R.string.ads_quiet
                else -> R.string.ads_learning
            }
            Text(stringResource(advice), style = MaterialTheme.typography.bodyMedium)
            if (data.editions() < 3) Text(
                stringResource(if (source.edgeExamples) R.string.edge_examples else R.string.edge_no_examples),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (data.editions() > 0) {
                HorizontalDivider()
                if (data.checked() > 0) {
                    Text(stringResource(R.string.ads_history, data.checked(), data.matched(), data.possible()),
                        style = MaterialTheme.typography.bodySmall)
                }
                for ((label, hits) in listOf(R.string.edge_intro to data.intros(), R.string.edge_outro to data.outros())) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                        LinearProgressIndicator(progress = { hits.toFloat() / data.editions() }, modifier = Modifier.weight(1f))
                        Text("$hits / ${data.editions()}", style = MaterialTheme.typography.labelMedium)
                    }
                    if (data.consistent(hits)) Text(stringResource(R.string.edge_review, stringResource(label)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun runtimeLabel(seconds: Int) = if (seconds <= 0) stringResource(R.string.source_duration_unknown)
    else stringResource(R.string.source_runtime, (seconds / 60f).roundToInt().coerceAtLeast(1))

@Composable
private fun savedLabel(updated: Long) = if (updated == 0L) stringResource(R.string.source_no_edition)
    else stringResource(R.string.source_saved_edition,
        DateUtils.getRelativeTimeSpanString(updated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))

@Composable
private fun <T> SourceMenu(
    label: String,
    current: T,
    default: T,
    options: List<T>,
    title: @Composable (T) -> String,
    choose: (T) -> Unit,
    icon: Int? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = title(current)
    Box {
        FilterChip(
            selected = current != default, onClick = { expanded = true }, label = { Text(currentLabel) },
            leadingIcon = icon?.let { { Icon(painterResource(it), null, Modifier.size(16.dp)) } },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = if (currentLabel == label) label else "$label, $currentLabel" },
        )
        if (expanded) {
            var query by rememberSaveable { mutableStateOf("") }
            val names = options.map {
                if (it == null) stringResource(R.string.any_choice, label.lowercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])) else title(it)
            }
            val indexed = remember(names) { names.map(::searchText) }
            val terms = searchText(query).split(" ")
            val results = names.indices.filter { index ->
                val name = indexed[index]
                terms.all { it in name }
            }
            AlertDialog(
                onDismissRequest = { expanded = false },
                title = { if (icon == null) Text(label) else Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionLabel(icon, label)
                } },
                text = {
                    Column {
                        if (options.size > 7 || default == null) {
                            OutlinedTextField(
                                value = query, onValueChange = { query = it }, singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                placeholder = { Text(stringResource(R.string.search_choices)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_search_source), null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.source_clear_search))
                                    }
                                },
                            )
                        }
                        key(query) {
                            LazyColumn(Modifier.heightIn(max = 320.dp).selectableGroup()) {
                                if (results.isEmpty()) item {
                                    EmptyState(R.string.no_choices, R.string.search_hint_empty,
                                        action = R.string.source_clear_search) { query = "" }
                                }
                                items(results) { index ->
                                    val selected = current == options[index]
                                    Row(
                                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                            .selectable(selected, role = Role.RadioButton) {
                                                choose(options[index])
                                                expanded = false
                                            }.padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(selected = selected, onClick = null)
                                        Text(names[index], Modifier.padding(start = 12.dp))
                                    }
                                }
                            }
                        }
                    }
                },
                dismissButton = {
                    if (current != default) TextButton(onClick = { choose(default); expanded = false }) {
                        Text(stringResource(R.string.reset_choice))
                    }
                },
                confirmButton = { TextButton(onClick = { expanded = false }) { Text(stringResource(android.R.string.cancel)) } },
            )
        }
    }
}


@Composable
private fun AddFeedDialog(catalog: SourceCatalog, dismiss: () -> Unit, added: (SourceCatalog.Source) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var artwork by rememberSaveable { mutableStateOf("") }
    var direct by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val uri = KeyboardOptions(keyboardType = KeyboardType.Uri)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Add a news feed") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it; error = null }, label = { Text("Source name") }, singleLine = true)
                OutlinedTextField(address, { address = it; error = null }, label = { Text("HTTPS feed or audio URL") },
                    keyboardOptions = uri, singleLine = true)
                OutlinedTextField(artwork, { artwork = it; error = null }, label = { Text("Artwork URL (optional)") },
                    keyboardOptions = uri, singleLine = true)
                FilterChip(selected = direct, onClick = { direct = !direct; error = null }, label = { Text("Direct audio file") })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                try {
                    val format = if (direct) SourceCatalog.Format.AUDIO else SourceCatalog.Format.RSS
                    added(catalog.add(name.trim(), address.trim(), format, artwork.trim()))
                } catch (failure: IllegalArgumentException) {
                    error = failure.message
                }
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
