package com.learn.deutsch.presentation.history

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.learn.deutsch.presentation.components.AppTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.learn.deutsch.R
import com.learn.deutsch.presentation.components.LocalLanguages
import com.learn.deutsch.core.Language
import com.learn.deutsch.database.HistoryEntry
import com.learn.deutsch.presentation.components.clearTextIcon
import com.learn.deutsch.ui.theme.LernDeutschTheme

@Composable
fun HistoryRoute(vm: HistoryViewModel, onReuse: (HistoryEntry) -> Unit, showTitle: Boolean = true) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val fav by vm.favoritesOnly.collectAsStateWithLifecycle()
    HistoryScreen(
        entries = entries, query = query, favoritesOnly = fav,
        onQuery = { vm.query.value = it }, onFavoritesOnly = { vm.favoritesOnly.value = it },
        onReuse = onReuse, onToggleFavorite = { vm.toggleFavorite(it) }, onDelete = { vm.delete(it) }, onDeleteAll = { vm.deleteAll() },
        showTitle = showTitle,
    )
}

/** Saved translations; tapping one loads it back into the Translate screen. */
@Composable
fun HistoryScreen(
    entries: List<HistoryEntry>?,
    query: String,
    favoritesOnly: Boolean,
    onQuery: (String) -> Unit,
    onFavoritesOnly: (Boolean) -> Unit,
    onReuse: (HistoryEntry) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onDeleteAll: () -> Unit,
    showTitle: Boolean = true,
) {
    var confirmDeleteAll by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showTitle) Text(stringResource(R.string.history_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            AppTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth().testTag("history_search"),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = clearTextIcon(query) { onQuery("") },
                placeholder = { Text(stringResource(R.string.history_search)) },
                singleLine = true,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { onFavoritesOnly(!favoritesOnly) },
                    label = { Text(stringResource(R.string.history_favourites)) },
                    leadingIcon = { Icon(Icons.Default.Star, null) },
                )
                Box(Modifier.weight(1f))
                TextButton(onClick = { confirmDeleteAll = true }, enabled = !entries.isNullOrEmpty()) {
                    Text(stringResource(R.string.history_delete_all))
                }
            }
            when {
                entries == null -> Unit // still loading: show nothing rather than a flash of "empty"
                entries.isEmpty() -> Text(
                    stringResource(if (query.isBlank() && !favoritesOnly) R.string.history_empty else R.string.history_no_match),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("history_empty"),
                )
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(entries, key = { it.id }) { e -> HistoryItem(e, onReuse, onToggleFavorite, onDelete) }
                }
            }
        }
    }
    if (confirmDeleteAll) AlertDialog(
        onDismissRequest = { confirmDeleteAll = false },
        title = { Text(stringResource(R.string.history_delete_all_title)) },
        text = { Text(stringResource(R.string.history_delete_all_text)) },
        confirmButton = {
            TextButton(onClick = { onDeleteAll(); confirmDeleteAll = false }) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun HistoryItem(e: HistoryEntry, onReuse: (HistoryEntry) -> Unit, onToggleFavorite: (Long) -> Unit, onDelete: (Long) -> Unit) {
    Card(Modifier.fillMaxWidth().clickable { onReuse(e) }.testTag("history_item")) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${e.sourceLang.flag} ${e.original}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // Only the languages turned on (Nepali is hidden unless enabled in Settings).
                e.sourceLang.others.filter { it in LocalLanguages.current }.forEach { l: Language ->
                    Text("${l.flag} ${e.textFor(l)}", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    DateUtils.getRelativeTimeSpanString(e.timestamp).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                IconButton(onClick = { onToggleFavorite(e.id) }) {
                    if (e.favorite) Icon(Icons.Default.Star, stringResource(R.string.cd_favourite_remove), tint = MaterialTheme.colorScheme.primary)
                    else Icon(Icons.Default.StarBorder, stringResource(R.string.cd_favourite_add))
                }
                IconButton(onClick = { onDelete(e.id) }) { Icon(Icons.Default.Delete, stringResource(R.string.action_delete)) }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun HistoryScreenPreview() = LernDeutschTheme {
    Surface {
        HistoryScreen(
            entries = listOf(
                HistoryEntry(1, "Guten Morgen", Language.GERMAN, "Good morning", "Guten Morgen", "शुभ प्रभात", 0, favorite = true),
                HistoryEntry(2, "I want to go to Germany.", Language.ENGLISH, "I want to go to Germany.", "Ich möchte nach Deutschland gehen.", "म जर्मनी जान चाहन्छु।", 0),
            ),
            query = "", favoritesOnly = false,
            onQuery = {}, onFavoritesOnly = {}, onReuse = {}, onToggleFavorite = {}, onDelete = {}, onDeleteAll = {},
        )
    }
}
