package uk.headlines.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun FilterSheet(count: String, hasFilters: Boolean, clear: () -> Unit, close: () -> Unit,
                        content: @Composable () -> Unit) {
    EditorDialog(R.string.source_narrow, close, action = {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            if (hasFilters) TextButton(onClick = clear, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.source_clear_filters))
            }
            Button(onClick = close, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.source_show_matches, count))
            }
        }
    }) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        }
    }
}

@Composable
internal fun <T> FilterField(label: Int, current: T, default: T, options: List<T>,
                             title: @Composable (T) -> String, choose: (T) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val selected = current != default
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHighest) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = true }
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = when (label) {
                R.string.source_region -> R.drawable.ic_region
                R.string.source_duration -> R.drawable.ic_schedule
                R.string.frequency -> R.drawable.ic_frequency
                R.string.source_section -> R.drawable.ic_sections
                R.string.source_provider -> R.drawable.ic_radio
                else -> R.drawable.ic_search_source
            }
            Icon(painterResource(icon), null, Modifier.size(20.dp),
                tint = if (selected) colors.primary else colors.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(stringResource(label), style = if (selected) MaterialTheme.typography.labelMedium
                    else MaterialTheme.typography.bodyLarge)
                if (selected) Text(title(current), style = MaterialTheme.typography.titleMedium)
            }
            Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(20.dp).rotate(-90f))
        }
    }
    if (open) ChoiceList(label, current, options, title, { open = false }, choose)
}

@Composable
internal fun SortControl(sort: SourceSort, reversed: Boolean, choose: (SourceSort) -> Unit, reverse: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(if (reversed) sort.reverseLabel else sort.label)
    val other = stringResource(if (reversed) sort.label else sort.reverseLabel)
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(onClick = { open = true }, shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_sort), stringResource(R.string.source_sort), Modifier.size(20.dp))
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(20.dp))
            }
        }
        FilledTonalIconButton(onClick = reverse, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_sort_direction), stringResource(R.string.reverse_sort, other),
                Modifier.rotate(if (reversed) 180f else 0f))
        }
    }
    if (open) ChoiceList(R.string.source_sort, sort, SourceSort.entries,
        { stringResource(if (it == SourceSort.FREQUENCY) R.string.frequency else it.label) },
        { open = false }, choose)
}

@Composable
private fun <T> ChoiceList(label: Int, current: T, options: List<T>, title: @Composable (T) -> String,
                           close: () -> Unit, choose: (T) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val names = options.map { title(it) }
    val indexed = remember(names) { names.map(::searchText) }
    val results = remember(indexed, query) {
        val terms = SourceQuery(query).terms
        indexed.indices.filter { i -> terms.all { it in indexed[i] } }
    }
    EditorDialog(label, close) {
        if (options.size > 7) item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text(stringResource(R.string.search_choices)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search_source), null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.source_clear_search))
                    }
                })
        }
        if (results.isEmpty()) item {
            EmptyState(R.string.no_choices, R.string.search_hint_empty,
                action = R.string.source_clear_search) { query = "" }
        }
        items(results) { i ->
            val selected = options[i] == current
            Surface(shape = MaterialTheme.shapes.medium,
                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                    choose(options[i])
                    close()
                }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected, onClick = null)
                    Text(names[i], Modifier.weight(1f))
                }
            }
        }
    }
}
