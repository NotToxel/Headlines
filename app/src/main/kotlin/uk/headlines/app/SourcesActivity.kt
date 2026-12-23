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
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

class SourcesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val catalog = SourceCatalog.get(this)
        val bulletins = Bulletins(this)
        headlinesContent {
            Sources(catalog, bulletins) {
                refreshWidgets(this)
                finish()
            }
        }
    }
}

private enum class SourceSection(val label: String) {
    ALL("All news"), LIVE("Live news"), WORLD("World news"), HOURLY("Hourly news"),
    DAILY("Daily news"), WEEKLY("Weekly news"), REGIONAL("Regional news"), BULLETINS("Bulletins"),
    BRIEFINGS("Briefings"), ROUNDUPS("Roundups"), EXTENDED("Extended briefings"), ANALYSIS("News analysis"),
    BUSINESS("Business news"), CUSTOM("Custom feeds");

    fun includes(source: SourceCatalog.Source): Boolean = when (this) {
        ALL -> true
        LIVE -> false // The catalogue currently contains finite downloads.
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

private enum class SourceSort(val label: String) {
    NAME("Sort by name"), NEWEST("Newest saved edition"), SHORTEST("Shortest first"),
    NEWS_TYPE("News type"), REGION("By region")
}

private enum class RuntimeFilter(val label: Int, val range: IntRange) {
    ANY(R.string.source_duration, 0..Int.MAX_VALUE),
    SHORT(R.string.source_duration_short, 1..299),
    MEDIUM(R.string.source_duration_medium, 300..599),
    LONG(R.string.source_duration_long, 600..1199),
    EXTENDED(R.string.source_duration_extended, 1200..Int.MAX_VALUE),
    UNKNOWN(R.string.source_duration_unknown, 0..0),
}

private enum class TagKind(val label: Int) {
    REGION(R.string.source_region), PROVIDER(R.string.source_provider), TOPIC(R.string.source_topic),
}

private data class SourceTag(val kind: TagKind, val value: String) {
    val key get() = "${kind.name}:$value"
}

private data class SourceListing(val source: SourceCatalog.Source, val seconds: Int, val updated: Long) {
    val tags = buildList {
        listOf(source.region, source.area).filter { it.isNotBlank() }.distinct()
            .forEach { add(SourceTag(TagKind.REGION, it)) }
        add(SourceTag(TagKind.PROVIDER, source.provider))
        (source.tags + listOf(source.newsType, source.cadence)).filter { it.isNotBlank() }.distinct()
            .forEach { add(SourceTag(TagKind.TOPIC, it)) }
    }
    val tagKeys = tags.mapTo(HashSet()) { it.key }
    val searchable = searchText(listOf(source.title, source.description, source.summary)
        .plus(tags.map { it.value }).joinToString(" "))
}

private val accents = Regex("\\p{M}+")
private val wordBreaks = Regex("[^\\p{L}\\p{N}]+")
private fun searchText(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(accents, "").lowercase(Locale.ROOT).replace(wordBreaks, " ").trim()

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun Sources(catalog: SourceCatalog, bulletins: Bulletins, done: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<List<String>>(ArrayList(catalog.selected().map { it.id })) }
    var query by rememberSaveable { mutableStateOf("") }
    var addFeed by rememberSaveable { mutableStateOf(false) }
    var myBriefing by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var section by rememberSaveable { mutableStateOf(SourceSection.ALL) }
    var region by rememberSaveable { mutableStateOf<String?>(null) }
    var provider by rememberSaveable { mutableStateOf<String?>(null) }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    var runtime by rememberSaveable { mutableStateOf(RuntimeFilter.ANY) }
    var sort by rememberSaveable { mutableStateOf(SourceSort.NAME) }
    var catalogEntries by remember { mutableStateOf<List<SourceCatalog.Source>>(catalog.all()) }
    val listings = remember(catalogEntries) {
        catalogEntries.map { SourceListing(it, bulletins.averageSeconds(it), bulletins.savedUpdate(it)) }
    }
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
            SourceSort.NAME -> name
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
    val browse = remember(ordered, query, section, filters, runtime) {
        val terms = searchText(query).split(' ').filter(String::isNotBlank)
        ordered.filter { listing ->
            section.includes(listing.source) && listing.seconds in runtime.range &&
                listing.tagKeys.containsAll(filters) && terms.all { it in listing.searchable }
        }
    }
    val briefing = remember(byId, selected) { selected.mapNotNull(byId::get) }
    val browseList = rememberLazyListState()
    val briefingList = rememberLazyListState()
    LaunchedEffect(query, section, region, provider, topic, runtime, sort) {
        if (browseList.firstVisibleItemIndex > 0) browseList.scrollToItem(0)
    }
    fun clearFilters() {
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
    BackHandler(enabled = detail != null) { detailId = null }
    HeadlinesScreen(
        title = stringResource(if (detail == null) R.string.sources_title else R.string.source_details),
        navigation = {
            IconButton(onClick = { if (detail == null) done() else detailId = null },
                modifier = Modifier.padding(start = 8.dp)) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.source_back))
            }
        },
        actions = {
            if (detail == null) Button(
                onClick = {
                    catalog.setSelected(selected.mapNotNull(catalog::find))
                    done()
                },
            ) { ActionLabel(R.drawable.ic_check, stringResource(R.string.source_done)) }
        },
    ) {
        if (detail != null) {
            SourceDetails(detail, detail.source.id in selectedSet, { toggle(detail.source.id) }, ::chooseTag)
        } else Column(Modifier.fillMaxSize().imePadding()) {
            SecondaryTabRow(selectedTabIndex = if (myBriefing) 1 else 0) {
                Tab(selected = !myBriefing, onClick = { myBriefing = false },
                    text = { Text(stringResource(R.string.source_browse)) })
                Tab(selected = myBriefing, onClick = { myBriefing = true },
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
                            Text(stringResource(if (briefing.isEmpty()) R.string.source_briefing_empty else R.string.source_reorder_help),
                                Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    LazyColumn(
                        state = browseList,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        item(key = "search") {
                            OutlinedTextField(
                                value = query, onValueChange = { query = it },
                                label = { Text(stringResource(R.string.source_search)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_search_source), null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.source_clear_search))
                                    }
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                singleLine = true, shape = MaterialTheme.shapes.large,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            )
                        }
                        item(key = "filters") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SourceMenu(stringResource(R.string.source_section), section, SourceSection.ALL,
                                    SourceSection.entries, { it.label }, { section = it })
                                SourceMenu(stringResource(R.string.source_duration), runtime, RuntimeFilter.ANY,
                                    RuntimeFilter.entries, { stringResource(it.label) }, { runtime = it })
                                for ((kind, current, choose) in listOf(
                                    Triple(TagKind.REGION, region, { value: String? -> region = value }),
                                    Triple(TagKind.PROVIDER, provider, { value: String? -> provider = value }),
                                    Triple(TagKind.TOPIC, topic, { value: String? -> topic = value }),
                                )) {
                                    val label = stringResource(kind.label)
                                    SourceMenu(label, current, null, listOf(null) + tagOptions[kind].orEmpty(),
                                        { it ?: label }, choose, if (kind == TagKind.REGION) R.drawable.ic_region else null)
                                }
                                SourceMenu(stringResource(R.string.source_sort), sort, SourceSort.NAME, SourceSort.entries,
                                    { it.label }, { sort = it }, R.drawable.ic_sort)
                            }
                        }
                        item(key = "results") {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(androidx.compose.ui.res.pluralStringResource(R.plurals.source_count, browse.size, browse.size),
                                    Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                if (filters.isNotEmpty() || runtime != RuntimeFilter.ANY || section != SourceSection.ALL) {
                                    TextButton(onClick = ::clearFilters) { Text(stringResource(R.string.source_clear_filters)) }
                                }
                                TextButton(onClick = { addFeed = true }) {
                                    ActionLabel(R.drawable.ic_add, stringResource(R.string.source_add_feed))
                                }
                            }
                        }
                        if (browse.isEmpty()) item(key = "empty") {
                            Text(if (section == SourceSection.LIVE) "Live streams need live playback support."
                                else stringResource(R.string.source_empty), Modifier.padding(8.dp))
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
        catalogEntries = catalog.all()
        if (source.id !in selectedSet) toggle(source.id)
        myBriefing = true
        addFeed = false
    }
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
        else -> MaterialTheme.colorScheme.surface
    }) {
        Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.source_details), onClick = onOpen)
                .padding(start = 8.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceCover(source, 48, browseList)
                Column {
                    Text(source.title, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text(listOf(source.region.ifBlank { source.newsType }, runtime).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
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
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )) { Icon(painterResource(icon), label) }
    } else IconButton(onClick = onToggle) { Icon(painterResource(icon), label) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceDetails(listing: SourceListing, selected: Boolean, toggle: () -> Unit, filter: (SourceTag) -> Unit) {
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
        if (selected) OutlinedButton(onClick = toggle) {
            ActionLabel(R.drawable.ic_check, stringResource(R.string.source_remove_briefing))
        } else Button(onClick = toggle) {
            ActionLabel(R.drawable.ic_add, stringResource(R.string.source_add_briefing))
        }
        HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle(stringResource(R.string.source_editions))
            Text(listOf(runtimeLabel(listing.seconds), source.cadence).filter { it.isNotBlank() }.joinToString(" · "),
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
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = if (currentLabel == label) label else "$label, $currentLabel" },
        )
        if (expanded) {
            var query by rememberSaveable { mutableStateOf("") }
            val names = options.map {
                if (it == null) stringResource(R.string.any_choice, label.lowercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])) else title(it)
            }
            val terms = searchText(query).split(" ")
            val results = names.indices.filter { index ->
                val name = searchText(names[index])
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
                            LazyColumn(Modifier.height(48.dp * minOf(5, options.size)).selectableGroup()) {
                                if (results.isEmpty()) item { Text(stringResource(R.string.no_choices)) }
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
