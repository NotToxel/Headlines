package uk.headlines.app

import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

class SourcesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val catalog = SourceCatalog.get(this)
        val bulletins = Bulletins(this)
        headlinesContent { Sources(catalog, bulletins, ::finish) }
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
        DAILY -> source.cadence == "Daily"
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

private data class SourceListing(val source: SourceCatalog.Source, val seconds: Int, val updated: Long?)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Sources(catalog: SourceCatalog, bulletins: Bulletins, done: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<List<String>>(ArrayList(catalog.selected().map { it.id })) }
    var query by rememberSaveable { mutableStateOf("") }
    var addFeed by rememberSaveable { mutableStateOf(false) }
    var myBriefing by rememberSaveable { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf(SourceSection.ALL) }
    var region by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(SourceSort.NAME) }
    var catalogEntries by remember { mutableStateOf(catalog.all().toList()) }
    val listings = remember(catalogEntries) {
        catalogEntries.map { SourceListing(it, bulletins.averageSeconds(it), bulletins.saved(it)?.updated) }
    }
    val regions = remember(catalogEntries) {
        catalogEntries.flatMap { listOf(it.region, it.area) }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val nameOrder = compareBy<SourceListing, String>(String.CASE_INSENSITIVE_ORDER) { it.source.title }
    val browseOrder = when (sort) {
        SourceSort.NAME -> nameOrder
        SourceSort.NEWEST -> compareByDescending<SourceListing> { it.updated ?: Long.MIN_VALUE }.then(nameOrder)
        SourceSort.SHORTEST -> compareBy<SourceListing> { if (it.seconds > 0) it.seconds else Int.MAX_VALUE }.then(nameOrder)
        SourceSort.NEWS_TYPE -> compareBy<SourceListing> { it.source.newsType }.then(nameOrder)
        SourceSort.REGION -> compareBy<SourceListing> { it.source.region.ifEmpty { "\uFFFF" } }.then(nameOrder)
    }
    val shown = if (myBriefing) {
        selected.mapNotNull { id -> listings.find { it.source.id == id } }
    } else {
        val terms = query.split(Regex("\\s+")).filter { it.isNotBlank() }
        listings.filter { listing ->
            val source = listing.source
            val searchable = "${source.title} ${source.description} ${source.region} ${source.area} " +
                "${source.newsType} ${source.cadence}" + if (source.worldNews) " World news" else ""
            section.includes(source) && (region == null || region == source.region || region == source.area) &&
                terms.all { searchable.contains(it, ignoreCase = true) }
        }.sortedWith(browseOrder)
    }
    val list = rememberLazyListState()
    LaunchedEffect(myBriefing, query, section, region, sort) {
        if (list.firstVisibleItemIndex > 0) list.scrollToItem(0)
    }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dropTarget by remember { mutableStateOf<String?>(null) }

    fun move(source: String, destination: String): Boolean {
        val from = selected.indexOf(source)
        val to = selected.indexOf(destination)
        if (from < 0 || to < 0 || from == to) return false
        selected = ArrayList(selected).apply { add(to, removeAt(from)) }
        return true
    }

    HeadlinesScreen(
        title = "Sources",
        navigation = { BackControl(done) },
        actions = {
            Button(shapes = ButtonDefaults.shapes(), onClick = {
                catalog.setSelected(selected.mapNotNull { catalog.find(it) })
                done()
            }) { ActionLabel(R.drawable.ic_check, "Done") }
        },
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            SecondaryTabRow(selectedTabIndex = if (myBriefing) 1 else 0) {
                Tab(selected = !myBriefing, onClick = { myBriefing = false }, text = { Text("Browse") })
                Tab(selected = myBriefing, onClick = { myBriefing = true },
                    text = { Text("My briefing (${selected.size})") })
            }
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!myBriefing) {
                    item {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Search by name, region or topic") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        )
                    }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SourceMenu("Section", R.drawable.ic_sections, section.label, section != SourceSection.ALL,
                                SourceSection.entries, { it.label }, { section = it })
                            SourceMenu("Region", R.drawable.ic_region, region ?: "Any region", region != null,
                                listOf<String?>(null) + regions, { it ?: "Any region" }, { region = it })
                            SourceMenu("Sort", R.drawable.ic_sort, sort.label, sort != SourceSort.NAME,
                                SourceSort.entries, { it.label }, { sort = it })
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${shown.size} " + if (shown.size == 1) "source" else "sources",
                                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { addFeed = true }) {
                                ActionLabel(R.drawable.ic_add, "Add feed")
                            }
                        }
                    }
                } else if (selected.size > 1) {
                    item {
                        Text("Hold a handle and drag to change playback order.", Modifier.padding(8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (shown.isEmpty()) item {
                    val message = when {
                        myBriefing -> "Add sources from Browse to build your briefing."
                        section == SourceSection.LIVE -> "Live streams need live playback support."
                        else -> "No sources found. Try a different search or clear the filters."
                    }
                    Text(message, Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
                    if (!myBriefing && (query.isNotBlank() || region != null || section != SourceSection.ALL)) {
                        TextButton(onClick = { query = ""; region = null; section = SourceSection.ALL }) {
                            Text("Clear filters")
                        }
                    }
                }
                items(shown, key = { it.source.id }) { listing ->
                    val source = listing.source
                    val index = selected.indexOf(source.id)
                    val details = buildList {
                        if (source.region.isNotEmpty()) add(source.region)
                        if (!myBriefing || isEmpty()) add(source.newsType)
                        if (!myBriefing && source.cadence.isNotEmpty()) add(source.cadence)
                        if (listing.seconds > 0) add("About ${(listing.seconds / 60f).roundToInt().coerceAtLeast(1)} min")
                    }
                    ListItem(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ListItemDefaults.colors(
                            containerColor = when {
                                dragging == source.id || dropTarget == source.id -> MaterialTheme.colorScheme.secondaryContainer
                                index >= 0 -> MaterialTheme.colorScheme.surfaceContainerHigh
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        ),
                        leadingContent = { SourceCover(source, 48) },
                        supportingContent = {
                            Text(details.joinToString(" · "))
                            if (!myBriefing && sort == SourceSort.NEWEST) {
                                val date = listing.updated?.let {
                                    DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                                }
                                Text(if (date == null) "No saved edition" else "Updated $date")
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (myBriefing) {
                                    IconButton(onClick = {
                                        selected = ArrayList(selected).apply { remove(source.id) }
                                    }) {
                                        Icon(painterResource(R.drawable.ic_remove), "Remove ${source.title}")
                                    }
                                } else FilterChip(
                                    selected = index >= 0,
                                    onClick = {
                                        selected = ArrayList(selected).apply {
                                            if (index >= 0) remove(source.id) else add(source.id)
                                        }
                                    },
                                    label = { Text(if (index >= 0) "Added" else "Add") },
                                    leadingIcon = {
                                        Icon(painterResource(if (index >= 0) R.drawable.ic_check else R.drawable.ic_add),
                                            null, Modifier.size(16.dp))
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = (if (index >= 0) "Remove " else "Add ") + source.title
                                    },
                                )
                                if (myBriefing && index >= 0) {
                                    Box(
                                        Modifier.size(48.dp)
                                            .semantics {
                                                contentDescription = "Reorder ${source.title}"
                                                customActions = buildList {
                                                    selected.getOrNull(index - 1)?.let { target ->
                                                        add(CustomAccessibilityAction("Move up") { move(source.id, target) })
                                                    }
                                                    selected.getOrNull(index + 1)?.let { target ->
                                                        add(CustomAccessibilityAction("Move down") { move(source.id, target) })
                                                    }
                                                }
                                            }
                                            .pointerInput(source.id) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == source.id }?.let {
                                                            dragY = it.offset + it.size / 2f
                                                            dragging = source.id
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        dropTarget?.let { move(source.id, it) }
                                                        dragging = null
                                                        dropTarget = null
                                                    },
                                                    onDragCancel = {
                                                        dragging = null
                                                        dropTarget = null
                                                    },
                                                ) { change, amount ->
                                                    change.consume()
                                                    if (dragging == source.id) {
                                                        dragY += amount.y
                                                        val layout = list.layoutInfo
                                                        val edge = 40.dp.toPx()
                                                        val scroll = when {
                                                            dragY < layout.viewportStartOffset + edge -> -edge
                                                            dragY > layout.viewportEndOffset - edge -> edge
                                                            else -> 0f
                                                        }
                                                        if (scroll != 0f) list.dispatchRawDelta(scroll * 0.25f)
                                                        dropTarget = list.layoutInfo.visibleItemsInfo.firstOrNull {
                                                            dragY >= it.offset && dragY < it.offset + it.size
                                                        }?.key as? String
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(painterResource(R.drawable.ic_reorder), null) }
                                }
                            }
                        },
                    ) { Text(source.title) }
                }
            }
        }
    }
    if (addFeed) AddFeedDialog(catalog, { addFeed = false }) { source ->
        catalogEntries = catalog.all().toList()
        if (source.id !in selected) selected = ArrayList(selected).apply { add(source.id) }
        myBriefing = true
        addFeed = false
    }
}

@Composable
private fun <T> SourceMenu(
    label: String,
    icon: Int,
    current: String,
    filtered: Boolean,
    options: List<T>,
    title: (T) -> String,
    choose: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = filtered,
            onClick = { expanded = true },
            label = { Text(current) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = "$label, $current" },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val item = title(option)
                DropdownMenuItem(
                    text = { Text(item) },
                    leadingIcon = { Icon(painterResource(icon), null, Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (item == current) Icon(painterResource(R.drawable.ic_check), "Selected")
                    },
                    onClick = { choose(option); expanded = false },
                )
            }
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

