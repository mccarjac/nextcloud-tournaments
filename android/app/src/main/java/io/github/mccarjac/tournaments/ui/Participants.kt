package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.Kind
import io.github.mccarjac.tournaments.api.Participant

class ParticipantActions(
    val onRename: ((Participant) -> Unit)?,
    val onRemove: ((Participant) -> Unit)?,
    val enabled: Boolean,
)

/** Drag-to-reorder for the participant rows of a list that also has other items. */
class Reorder(
    private val listState: LazyListState,
    private val saved: List<Participant>,
    private val onDrop: (List<Long>) -> Unit,
) {
    /** The order on screen, which is ahead of the server while dragging and saving. */
    var items by mutableStateOf(saved)
        private set

    var dragging by mutableStateOf<Long?>(null)
        private set

    /** Where the finger has taken the row's top edge, in list coordinates. */
    private var top by mutableFloatStateOf(0f)
    private var before: List<Long> = emptyList()

    /** The layout a swap was based on. Until the next one, rows are still at their old places. */
    private var swappedIn: LazyListLayoutInfo? = null

    private fun row(id: Long) = listState.layoutInfo.visibleItemsInfo.find { it.key == participantKey(id) }

    /** How far the dragged row is drawn from its place in the list. */
    fun translation(id: Long): Float = if (id == dragging) row(id)?.let { top - it.offset } ?: 0f else 0f

    fun start(id: Long) {
        val row = row(id) ?: return
        before = items.map { it.id }
        top = row.offset.toFloat()
        dragging = id
    }

    fun drag(delta: Float) {
        top += delta
        swapIfNeeded()
    }

    private fun swapIfNeeded() {
        val id = dragging ?: return
        val layout = listState.layoutInfo
        if (layout === swappedIn) return
        val row = row(id) ?: return
        val centre = top + row.size / 2f
        val target = layout.visibleItemsInfo.find {
            it.key != row.key && (it.key as? String)?.startsWith(PREFIX) == true &&
                centre >= it.offset && centre < it.offset + it.size
        } ?: return
        val list = items.toMutableList()
        val from = list.indexOfFirst { participantKey(it.id) == row.key }
        val to = list.indexOfFirst { participantKey(it.id) == target.key }
        if (from < 0 || to < 0) return
        // The list keeps its first visible item in place by key; without this it would scroll
        // along when that item is part of the swap.
        val first = listState.firstVisibleItemIndex
        if (row.index == first || target.index == first) {
            listState.requestScrollToItem(first, listState.firstVisibleItemScrollOffset)
        }
        list.add(to, list.removeAt(from))
        items = list
        swappedIn = layout
    }

    /** Scrolls while a row is held near the top or bottom edge. */
    suspend fun autoScroll() {
        while (true) {
            withFrameNanos { }
            val id = dragging ?: return
            val size = row(id)?.size ?: continue
            val info = listState.layoutInfo
            val step = when {
                top < info.viewportStartOffset + size / 2 -> -size / 6f
                top + size > info.viewportEndOffset - size / 2 -> size / 6f
                else -> continue
            }
            if (listState.scrollBy(step) != 0f) swapIfNeeded()
        }
    }

    fun drop() {
        dragging = null
        swappedIn = null
        val order = items.map { it.id }
        if (order != before) onDrop(order)
    }

    fun move(id: Long, delta: Int) {
        val list = items.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        items = list
        onDrop(list.map { it.id })
    }

    /** Goes back to the server's order after a failed save. */
    fun revert() {
        items = saved
    }

    companion object {
        const val PREFIX = "participant-"
        fun participantKey(id: Long) = PREFIX + id
    }
}

/** Starts afresh whenever the server's participants change. */
@Composable
fun rememberReorder(
    listState: LazyListState,
    participants: List<Participant>,
    onDrop: (List<Long>) -> Unit,
): Reorder {
    val drop by rememberUpdatedState(onDrop)
    val reorder = remember(listState, participants) {
        Reorder(listState, participants.sortedBy { it.seed }) { drop(it) }
    }
    LaunchedEffect(reorder, reorder.dragging) { if (reorder.dragging != null) reorder.autoScroll() }
    return reorder
}

/** [reorder] is null when the seeding can't be changed. */
fun LazyListScope.participants(list: List<Participant>, actions: ParticipantActions, reorder: Reorder?) {
    itemsIndexed(list, key = { _, p -> Reorder.participantKey(p.id) }) { index, participant ->
        val dragged = reorder?.dragging == participant.id
        val placement = if (dragged) {
            Modifier.zIndex(1f).graphicsLayer { translationY = reorder.translation(participant.id) }.shadow(6.dp)
        } else {
            Modifier.animateItem()
        }
        ParticipantRow(participant, index + 1, index == list.lastIndex, actions, reorder, placement)
    }
}

@Composable
private fun ParticipantRow(
    participant: Participant,
    seed: Int,
    last: Boolean,
    actions: ParticipantActions,
    reorder: Reorder?,
    modifier: Modifier,
) {
    Surface(modifier.fillMaxWidth()) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = 8.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                seed.toString(),
                Modifier.widthIn(min = 28.dp),
                textAlign = TextAlign.End,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                painterResource(kindIcon(participant.kind)),
                stringResource(kindLabel(participant.kind)),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(participant.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (participant.members.isNotEmpty()) {
                    Text(
                        participant.members.joinToString(", "),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (reorder != null) {
                val canDrag by rememberUpdatedState(actions.enabled)
                Icon(
                    painterResource(R.drawable.ic_drag),
                    // Moving is in the row's menu for people who can't drag.
                    null,
                    Modifier
                        .pointerInput(participant.id, reorder) {
                            detectDragGestures(
                                onDragStart = { if (canDrag) reorder.start(participant.id) },
                                onDragEnd = { if (reorder.dragging != null) reorder.drop() },
                                onDragCancel = { if (reorder.dragging != null) reorder.drop() },
                            ) { change, amount ->
                                change.consume()
                                if (reorder.dragging != null) reorder.drag(amount.y)
                            }
                        }
                        .padding(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (actions.onRename != null) {
                var open by remember { mutableStateOf(false) }
                Box {
                    IconAction(R.drawable.ic_more, R.string.more, actions.enabled) { open = true }
                    DropdownMenu(open, { open = false }) {
                        DropdownMenuItem(
                            { Text(stringResource(R.string.rename)) },
                            { open = false; actions.onRename(participant) },
                        )
                        if (reorder != null) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.move_up)) },
                                { open = false; reorder.move(participant.id, -1) },
                                enabled = seed > 1,
                            )
                            DropdownMenuItem(
                                { Text(stringResource(R.string.move_down)) },
                                { open = false; reorder.move(participant.id, 1) },
                                enabled = !last,
                            )
                        }
                        if (actions.onRemove != null) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.remove)) },
                                { open = false; actions.onRemove(participant) },
                            )
                        }
                    }
                }
            }
        }
    }
}

fun splitMembers(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }

@Composable
fun RenameDialog(model: TournamentViewModel, participant: Participant, onClose: () -> Unit) {
    NameDialog(
        model,
        title = stringResource(R.string.rename),
        initialName = participant.displayName,
        initialMembers = participant.members.takeIf { participant.kind == Kind.GUEST },
        onClose = onClose,
    ) { name, members, onError ->
        model.change(onError = { onError(it.toUiText()) }, onDone = onClose) {
            it.updateParticipant(model.id, participant.id, name, members)
        }
    }
}

/** Asks for a name and, unless [initialMembers] is null, a comma-separated member list. */
@Composable
fun NameDialog(
    model: TournamentViewModel,
    title: String,
    initialName: String,
    initialMembers: List<String>?,
    onClose: () -> Unit,
    onSave: (name: String, members: List<String>?, onError: (UiText) -> Unit) -> Unit,
) {
    val busy by model.busy.collectAsState()
    var name by rememberSaveable { mutableStateOf(initialName) }
    var members by rememberSaveable { mutableStateOf(initialMembers.orEmpty().joinToString(", ")) }
    var error by remember { mutableStateOf<UiText?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                if (initialMembers != null) {
                    OutlinedTextField(
                        members, { members = it },
                        label = { Text(stringResource(R.string.members)) },
                        supportingText = { Text(stringResource(R.string.members_hint)) },
                    )
                }
                ErrorText(error)
            }
        },
        confirmButton = {
            TextButton(
                {
                    error = null
                    onSave(name.trim(), if (initialMembers != null) splitMembers(members) else null) { error = it }
                },
                enabled = name.isNotBlank() && !busy,
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
