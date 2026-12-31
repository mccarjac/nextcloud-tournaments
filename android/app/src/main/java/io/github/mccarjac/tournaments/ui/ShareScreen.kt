package io.github.mccarjac.tournaments.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.Kind
import io.github.mccarjac.tournaments.api.Permission
import io.github.mccarjac.tournaments.api.Share
import kotlinx.coroutines.launch

/** Works with and without pretty URLs on the server. */
fun publicLink(server: String, token: String) = "$server/index.php/apps/tournaments/s/$token"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(model: TournamentViewModel, server: String, onClose: () -> Unit) {
    val fetched by model.detail.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val detail = fetched?.value ?: return
    val tournament = detail.tournament
    var query by rememberSaveable { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.share)) },
                navigationIcon = { IconAction(R.drawable.ic_back, R.string.back, onClick = onClose) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().fillMaxSize()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val search = if (tournament.isOwner && query.isNotBlank()) {
                // Teams can't be shared with.
                rememberDirectorySearch(model.repository, query, teams = false)
            } else {
                DirectorySearch(emptyList(), null)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                item(key = "link") {
                    PublicLink(tournament.name, tournament.publicToken?.let { publicLink(server, it) }, tournament.isOwner, busy) { on ->
                        model.change { it.setPublicLink(model.id, on) }
                    }
                }
                if (tournament.isOwner) {
                    item(key = "people") {
                        HorizontalDivider()
                        Title(R.string.people_and_groups, R.string.people_hint)
                        OutlinedTextField(
                            query, { query = it },
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            label = { Text(stringResource(R.string.share_search)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                            singleLine = true,
                        )
                    }
                    search.error?.let { item(key = "error") { ErrorText(it, Modifier.padding(16.dp)) } }
                    val shared = detail.shares.map { it.type to it.with }.toSet()
                    val results = search.results.filter {
                        (it.kind == Kind.USER || it.kind == Kind.GROUP) &&
                            !(it.kind == Kind.USER && it.ref == tournament.owner) && (it.kind to it.ref) !in shared
                    }
                    items(results, key = { "result-${it.kind}:${it.ref}" }) { entry ->
                        val add = { permission: String ->
                            val added = query
                            model.change(onDone = { if (query == added) query = "" }) { it.addShare(model.id, entry.kind, entry.ref, permission) }
                        }
                        PermissionItem(entry.displayName, entry.kind, stringResource(kindLabel(entry.kind)), null, !busy, add)
                    }
                    if (query.isBlank()) {
                        items(detail.shares, key = { "share-${it.id}" }) { share: Share ->
                            val label = if (share.permission == Permission.EDIT) R.string.can_edit else R.string.can_view
                            PermissionItem(
                                share.displayName, share.type, stringResource(label),
                                onRemove = { model.change { it.removeShare(model.id, share.id) } },
                                enabled = !busy,
                            ) { permission -> model.change { it.addShare(model.id, share.type, share.with, permission) } }
                        }
                    }
                }
            }
        }
    }
}

/** Tapping offers "can view" and "can edit", plus removal for existing shares. */
@Composable
private fun PermissionItem(
    name: String,
    kind: String,
    detail: String,
    onRemove: (() -> Unit)?,
    enabled: Boolean,
    onPermission: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            supportingContent = { Text(detail) },
            leadingContent = { Icon(painterResource(kindIcon(kind)), null) },
            modifier = Modifier.clickable(enabled = enabled) { open = true },
        ) { Text(name) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.can_view)) }, { open = false; onPermission(Permission.VIEW) })
            DropdownMenuItem({ Text(stringResource(R.string.can_edit)) }, { open = false; onPermission(Permission.EDIT) })
            if (onRemove != null) {
                DropdownMenuItem({ Text(stringResource(R.string.stop_sharing)) }, { open = false; onRemove() })
            }
        }
    }
}

@Composable
private fun PublicLink(name: String, link: String?, isOwner: Boolean, busy: Boolean, onToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Title(R.string.public_link, R.string.public_link_hint)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (link != null) {
            Text(link, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ context.shareText(name, link) }) { Text(stringResource(R.string.send_link)) }
                OutlinedButton({
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(name, link))) }
                }) { Text(stringResource(R.string.copy)) }
            }
            if (isOwner) {
                TextButton({ onToggle(false) }, enabled = !busy) { Text(stringResource(R.string.remove_link)) }
            }
        } else if (isOwner) {
            OutlinedButton({ onToggle(true) }, enabled = !busy) { Text(stringResource(R.string.create_link)) }
        }
    }
}

@Composable
private fun Title(title: Int, hint: Int) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
        Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun Context.shareText(subject: String, text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, null))
}
