package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.Match

/** Two scores, or null to clear the result. */
private typealias Result = Pair<Int, Int>?

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreSheet(model: TournamentViewModel, match: Match, names: Map<Long, String>, onClose: () -> Unit) {
    ModalBottomSheet(onClose, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        ScoreForm(model, match, names, onClose)
    }
}

@Composable
fun ScoreForm(model: TournamentViewModel, match: Match, names: Map<Long, String>, onClose: () -> Unit) {
    val busy by model.busy.collectAsStateWithLifecycle()
    var a by remember { mutableStateOf(match.scoreA?.toString().orEmpty()) }
    var b by remember { mutableStateOf(match.scoreB?.toString().orEmpty()) }
    var error by remember { mutableStateOf<UiText?>(null) }
    // The change that needs confirming, and how many later results it clears.
    var conflict by remember { mutableStateOf<Pair<Result, Int>?>(null) }

    val scoreA = a.toIntOrNull()
    val scoreB = b.toIntOrNull()
    val draw = scoreA != null && scoreA == scoreB && !match.allowsDraw

    fun submit(result: Result, force: Boolean) {
        error = null
        model.change(
            onDone = onClose,
            onError = {
                if (it is ApiException.Conflict) conflict = result to it.matchIds.size else error = it.toUiText()
            },
        ) { it.report(model.id, match.id, result?.first, result?.second, force) }
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.match_result),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        // Editing the score withdraws a pending confirmation: it may affect other matches.
        ScoreRow(names[match.a] ?: "?", a) { a = it; conflict = null }
        ScoreRow(names[match.b] ?: "?", b) { b = it; conflict = null }
        if (draw) ErrorText(UiText.Res(R.string.needs_winner))
        ErrorText(error)

        val pending = conflict
        if (pending != null) {
            val (result, count) = pending
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer)) {
                Text(pluralStringResource(R.plurals.conflict, count, count), Modifier.padding(16.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClose) { Text(stringResource(R.string.cancel)) }
                Button({ submit(result, force = true) }, enabled = !busy) {
                    Text(stringResource(if (result == null) R.string.clear_with_later else R.string.save_with_later))
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (match.isDone) {
                    TextButton({ submit(null, force = false) }, enabled = !busy) {
                        Text(stringResource(R.string.clear_result))
                    }
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    Button(
                        { if (scoreA != null && scoreB != null) submit(scoreA to scoreB, force = false) },
                        enabled = scoreA != null && scoreB != null && !draw && !busy,
                    ) { Text(stringResource(R.string.save)) }
                }
            }
        }
    }
}

@Composable
private fun ScoreRow(name: String, value: String, onChange: (String) -> Unit) {
    val score = value.toIntOrNull()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val less = stringResource(R.string.less, name)
        val more = stringResource(R.string.more_points, name)
        val label = stringResource(R.string.score_of, name)
        FilledTonalIconButton(
            { onChange(((score ?: 0) - 1).toString()) },
            Modifier.semantics { contentDescription = less },
            enabled = score != null && score > 0,
        ) { Text("−", style = MaterialTheme.typography.titleLarge) }
        OutlinedTextField(
            value,
            { text -> if (text.length <= MAX_DIGITS && text.all { it in '0'..'9' }) onChange(text) },
            Modifier.width(88.dp).semantics { contentDescription = label },
            textStyle = MaterialTheme.typography.headlineSmall.copy(
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
        )
        FilledTonalIconButton(
            { onChange(((score ?: 0) + 1).toString()) },
            Modifier.semantics { contentDescription = more },
            enabled = value.length < MAX_DIGITS || score != null && score < 999_999,
        ) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

private const val MAX_DIGITS = 6
