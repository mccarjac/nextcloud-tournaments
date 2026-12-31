package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mccarjac.tournaments.R

/** Stays open so several participants can be added in a row. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddParticipantsScreen(model: TournamentViewModel, onClose: () -> Unit) {
    val fetched by model.detail.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val participants = fetched?.value?.participants.orEmpty()
    var query by rememberSaveable { mutableStateOf("") }
    var guestTeam by rememberSaveable { mutableStateOf(false) }
    val search = rememberDirectorySearch(model.repository, query, teams = true)
    val taken = participants.map { it.kind to it.ref }.toSet()

    // Unless the next name is already being typed.
    fun clearQuery(added: String): () -> Unit = { if (query == added) query = "" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.add_participants))
                        Text(
                            pluralStringResource(R.plurals.participants, participants.size, participants.size),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                navigationIcon = { IconAction(R.drawable.ic_back, R.string.back, onClick = onClose) },
                actions = { TextButton(onClose) { Text(stringResource(R.string.done)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().fillMaxSize()) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth().padding(16.dp),
                label = { Text(stringResource(R.string.participant_search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                singleLine = true,
            )
            LazyColumn {
                val name = query.trim()
                if (name.isNotEmpty()) {
                    item(key = "guest") {
                        ListItem(
                            leadingContent = { Icon(painterResource(R.drawable.ic_guest), null) },
                            modifier = Modifier.clickable(enabled = !busy) {
                                model.change(onDone = clearQuery(query)) { it.addGuest(model.id, name, emptyList()) }
                            },
                        ) { Text(stringResource(R.string.add_guest, name)) }
                    }
                }
                item(key = "guest-team") {
                    ListItem(
                        leadingContent = { Icon(painterResource(R.drawable.ic_team), null) },
                        modifier = Modifier.clickable(enabled = !busy) { guestTeam = true },
                    ) { Text(stringResource(R.string.add_guest_team)) }
                    HorizontalDivider()
                }
                search.error?.let { item(key = "error") { ErrorText(it, Modifier.padding(16.dp)) } }
                items(search.results.filter { (it.kind to it.ref) !in taken }, key = { "${it.kind}:${it.ref}" }) { entry ->
                    ListItem(
                        supportingContent = { Text(stringResource(kindLabel(entry.kind))) },
                        leadingContent = { Icon(painterResource(kindIcon(entry.kind)), null) },
                        modifier = Modifier.clickable(enabled = !busy) {
                            model.change(onDone = clearQuery(query)) { it.addParticipant(model.id, entry) }
                        },
                    ) { Text(entry.displayName) }
                }
            }
        }
    }

    if (guestTeam) {
        NameDialog(
            model,
            title = stringResource(R.string.add_guest_team),
            initialName = query.trim(),
            initialMembers = emptyList(),
            onClose = { guestTeam = false },
        ) { name, members, onError ->
            model.change(
                onError = { onError(it.toUiText()) },
                onDone = {
                    guestTeam = false
                    query = ""
                },
            ) { it.addGuest(model.id, name, members.orEmpty()) }
        }
    }
}
