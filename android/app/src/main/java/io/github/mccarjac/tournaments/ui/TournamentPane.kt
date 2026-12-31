package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.Format
import io.github.mccarjac.tournaments.api.Match
import io.github.mccarjac.tournaments.api.Participant
import io.github.mccarjac.tournaments.api.Status
import io.github.mccarjac.tournaments.api.Tournament
import io.github.mccarjac.tournaments.api.TournamentDetail
import io.github.mccarjac.tournaments.data.Connection
import kotlinx.coroutines.delay

private enum class PaneTab { BRACKET, STANDINGS, PARTICIPANTS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TournamentPane(
    model: TournamentViewModel,
    onBack: (() -> Unit)?,
    onEdit: () -> Unit,
    onAddParticipants: () -> Unit,
    onShare: () -> Unit,
    onSignInAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fetched by model.detail.collectAsStateWithLifecycle()
    val connection by model.connection.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val detail = fetched?.value
    val tournament = detail?.tournament
    val online = connection == Connection.ONLINE
    val canEdit = online && tournament?.canEdit == true

    var tab by rememberSaveable { mutableStateOf(PaneTab.BRACKET) }
    var scoring by remember { mutableStateOf<Match?>(null) }
    var renaming by remember { mutableStateOf<Participant?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Fetch when shown, then pick up results entered by others while the tournament is running.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pausePolling by rememberUpdatedState(scoring != null)
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!pausePolling) model.refresh()
            while (true) {
                delay(POLL_MS)
                val running = model.detail.value?.value?.tournament?.status == Status.RUNNING
                if (!pausePolling && (running || model.connection.value == Connection.OFFLINE)) model.refresh()
            }
        }
    }

    Scaffold(
        modifier,
        topBar = {
            TopAppBar(
                title = { Text(tournament?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (onBack != null) IconAction(R.drawable.ic_back, R.string.back, onClick = onBack) },
                actions = {
                    if (online && tournament != null && (tournament.isOwner || tournament.publicToken != null)) {
                        IconAction(R.drawable.ic_share, R.string.share, onClick = onShare)
                    }
                    if (canEdit) {
                        TournamentMenu(tournament, onEdit, { confirmReset = true }, { confirmDelete = true })
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            ConnectionBanner(connection, fetched?.at, onSignInAgain)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            PullToRefreshBox(refreshing || (detail == null && error == null), model::pull, Modifier.fillMaxSize()) {
                if (detail == null) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        error?.let {
                            item {
                                EmptyState(stringResource(R.string.load_failed), it.resolve(), Modifier.fillParentMaxSize()) {
                                    Button(model::pull) { Text(stringResource(R.string.try_again)) }
                                }
                            }
                        }
                    }
                } else {
                    val listState = rememberLazyListState()
                    lateinit var reorder: Reorder
                    reorder = rememberReorder(listState, detail.participants) { order ->
                        model.change(onError = { reorder.revert(); model.report(it) }) { it.reorder(model.id, order) }
                    }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(bottom = 32.dp),
                    ) {
                        item(key = "header") { Header(detail) }
                        if (error != null && online) {
                            item(key = "error") { ErrorText(error, Modifier.padding(horizontal = 16.dp)) }
                        }
                        val participantActions = ParticipantActions(
                            onRename = { p: Participant -> renaming = p }.takeIf { canEdit },
                            onRemove = { p: Participant -> model.change { it.removeParticipant(model.id, p.id) } }
                                .takeIf { canEdit && detail.tournament.status == Status.DRAFT },
                            enabled = !busy,
                        )
                        if (detail.tournament.status == Status.DRAFT) {
                            draft(
                                detail, canEdit, busy,
                                onStart = { tab = PaneTab.BRACKET; model.change { it.start(model.id) } },
                                onEdit = onEdit,
                                onAdd = onAddParticipants,
                                onShuffle = { model.change { it.shuffle(model.id) } },
                            )
                            participants(reorder.items, participantActions, reorder.takeIf { canEdit })
                        } else {
                            stickyHeader(key = "tabs") { Tabs(tab, detail.tournament.format) { tab = it } }
                            when (tab) {
                                PaneTab.BRACKET -> matches(detail, { m: Match -> scoring = m }.takeIf { canEdit })
                                PaneTab.STANDINGS -> item(key = "standings") {
                                    StandingsTable(detail.standings, detail.names, detail.tournament.format == Format.ROUND_ROBIN)
                                }
                                PaneTab.PARTICIPANTS ->
                                    participants(detail.participants.sortedBy { it.seed }, participantActions, null)
                            }
                        }
                    }
                }
            }
        }
    }

    scoring?.let { match ->
        ScoreSheet(model, match, detail?.names.orEmpty(), onClose = { scoring = null })
    }
    renaming?.let { RenameDialog(model, it, onClose = { renaming = null }) }
    if (confirmReset) {
        ConfirmDialog(
            title = stringResource(R.string.reset_title),
            text = stringResource(R.string.reset_text),
            confirm = stringResource(R.string.reset_confirm),
            onDismiss = { confirmReset = false },
            onConfirm = { model.change { it.reset(model.id) } },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_title),
            text = stringResource(R.string.delete_text, tournament?.name.orEmpty()),
            confirm = stringResource(R.string.delete),
            onDismiss = { confirmDelete = false },
            onConfirm = model::delete,
        )
    }
}

@Composable
private fun TournamentMenu(tournament: Tournament, onEdit: () -> Unit, onReset: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(R.drawable.ic_more, R.string.more) { open = true }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.edit_details)) }, { open = false; onEdit() })
            if (tournament.status != Status.DRAFT) {
                DropdownMenuItem({ Text(stringResource(R.string.back_to_draft)) }, { open = false; onReset() })
            }
            if (tournament.isOwner) {
                DropdownMenuItem({ Text(stringResource(R.string.delete_tournament)) }, { open = false; onDelete() })
            }
        }
    }
}

@Composable
private fun Header(detail: TournamentDetail) {
    val tournament = detail.tournament
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(tournament.status)
            val count = detail.participants.size
            Text(
                stringResource(formatLabel(tournament.format)) + " · " +
                    pluralStringResource(R.plurals.participants, count, count),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (tournament.description.isNotEmpty()) {
            Text(tournament.description, style = MaterialTheme.typography.bodyMedium)
        }
        detail.champion?.let { champion ->
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_trophy), null)
                    Text(
                        stringResource(R.string.champion, detail.names[champion] ?: "?"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(selected: PaneTab, format: String, onSelect: (PaneTab) -> Unit) {
    PrimaryTabRow(selected.ordinal) {
        PaneTab.entries.forEach { tab ->
            val label = when (tab) {
                PaneTab.BRACKET -> if (format == Format.ROUND_ROBIN) R.string.schedule else R.string.bracket
                PaneTab.STANDINGS -> R.string.standings
                PaneTab.PARTICIPANTS -> R.string.participants
            }
            Tab(tab == selected, { onSelect(tab) }, text = { Text(stringResource(label), maxLines = 1) })
        }
    }
}

private fun LazyListScope.matches(detail: TournamentDetail, onOpen: ((Match) -> Unit)?) {
    if (detail.tournament.format == Format.ROUND_ROBIN) {
        items(scheduleRounds(detail.matches), key = { "round-${it.number}" }) { ScheduleRoundView(it, detail.names, onOpen) }
    } else {
        val sections = bracketSections(detail.tournament.format, detail.matches)
        val numbers = matchNumbers(detail.matches)
        items(sections, key = { "section-${it.kind}" }) { section ->
            BracketSectionView(section, detail.names, numbers, showTitle = sections.size > 1 && section.kind != SectionKind.BRACKET, onOpen)
        }
    }
}

private fun LazyListScope.draft(
    detail: TournamentDetail,
    canEdit: Boolean,
    busy: Boolean,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    onShuffle: () -> Unit,
) {
    if (detail.tournament.canEdit) {
        item(key = "options") {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(optionsSummary(detail.tournament), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    if (canEdit) TextButton(onEdit) { Text(stringResource(R.string.change)) }
                }
            }
        }
    } else {
        item(key = "not-started") {
            Text(
                stringResource(R.string.not_started),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (canEdit) {
        item(key = "start") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                val enough = detail.participants.size >= 2
                Button(onStart, Modifier.fillMaxWidth(), enabled = enough && !busy) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.padding(end = 8.dp))
                    Text(stringResource(R.string.start))
                }
                if (!enough) {
                    Text(
                        stringResource(R.string.start_needs_two),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    item(key = "participants-title") {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp)) {
            Text(
                stringResource(R.string.participants_and_seeding),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(if (detail.participants.isEmpty()) R.string.no_participants else R.string.seeding_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canEdit) {
                FlowRow {
                    TextButton(onAdd) {
                        Icon(painterResource(R.drawable.ic_add), null, Modifier.padding(end = 8.dp))
                        Text(stringResource(R.string.add_participants))
                    }
                    if (detail.participants.size > 1) {
                        TextButton(onShuffle, enabled = !busy) {
                            Icon(painterResource(R.drawable.ic_shuffle), null, Modifier.padding(end = 8.dp))
                            Text(stringResource(R.string.shuffle))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun optionsSummary(tournament: Tournament): String {
    val options = tournament.options
    return when (tournament.format) {
        Format.SINGLE -> stringResource(if (options.thirdPlace) R.string.summary_third_place else R.string.summary_no_third_place)
        Format.DOUBLE -> stringResource(if (options.grandFinalReset) R.string.summary_reset else R.string.summary_no_reset)
        else -> stringResource(if (options.legs == 2) R.string.summary_two_legs else R.string.summary_one_leg) + "\n" +
            stringResource(R.string.summary_points, options.points.win, options.points.draw, options.points.loss)
    }
}
