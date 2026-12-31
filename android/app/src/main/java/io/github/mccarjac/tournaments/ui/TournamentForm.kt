package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.Format
import io.github.mccarjac.tournaments.api.Points
import io.github.mccarjac.tournaments.api.Status
import io.github.mccarjac.tournaments.api.TournamentOptions

@Composable
fun CreateScreen(model: ListViewModel, onClose: () -> Unit, onCreated: (Long) -> Unit) {
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<UiText?>(null) }
    TournamentForm(
        title = stringResource(R.string.new_tournament),
        action = stringResource(R.string.create),
        initial = FormValues("", "", Format.SINGLE, TournamentOptions()),
        structural = true,
        busy = saving,
        error = error,
        onClose = onClose,
    ) { v ->
        saving = true
        error = null
        model.create(v.name, v.description, v.format, v.options, onError = {
            saving = false
            error = it
        }, onCreated = onCreated)
    }
}

@Composable
fun EditScreen(model: TournamentViewModel, onClose: () -> Unit) {
    val fetched by model.detail.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<UiText?>(null) }
    val tournament = fetched?.value?.tournament ?: return
    // Format and options are fixed once the tournament has started.
    val structural = tournament.status == Status.DRAFT
    TournamentForm(
        title = stringResource(R.string.edit_details),
        action = stringResource(R.string.save),
        initial = FormValues(tournament.name, tournament.description, tournament.format, tournament.options),
        structural = structural,
        busy = busy,
        error = error,
        onClose = onClose,
    ) { v ->
        error = null
        model.change(onError = { error = it.toUiText() }, onDone = onClose) {
            if (structural) {
                it.update(model.id, v.name, v.description, v.format, v.options)
            } else {
                it.update(model.id, v.name, v.description)
            }
        }
    }
}

private class FormValues(val name: String, val description: String, val format: String, val options: TournamentOptions)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TournamentForm(
    title: String,
    action: String,
    initial: FormValues,
    structural: Boolean,
    busy: Boolean,
    error: UiText?,
    onClose: () -> Unit,
    onSubmit: (FormValues) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var description by rememberSaveable { mutableStateOf(initial.description) }
    var format by rememberSaveable { mutableStateOf(initial.format) }
    var thirdPlace by rememberSaveable { mutableStateOf(initial.options.thirdPlace) }
    var reset by rememberSaveable { mutableStateOf(initial.options.grandFinalReset) }
    var twoLegs by rememberSaveable { mutableStateOf(initial.options.legs == 2) }
    var win by rememberSaveable { mutableStateOf(initial.options.points.win.toString()) }
    var draw by rememberSaveable { mutableStateOf(initial.options.points.draw.toString()) }
    var loss by rememberSaveable { mutableStateOf(initial.options.points.loss.toString()) }

    val points = listOf(win, draw, loss).map { it.toIntOrNull() }
    val pointsValid = format != Format.ROUND_ROBIN || points.none { it == null }
    val submit = {
        val (w, d, l) = points
        val old = initial.options.points
        onSubmit(
            FormValues(
                name.trim(), description.trim(), format,
                TournamentOptions(thirdPlace, reset, if (twoLegs) 2 else 1, Points(w ?: old.win, d ?: old.draw, l ?: old.loss)),
            ),
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconAction(R.drawable.ic_close, R.string.close, onClick = onClose) },
                actions = {
                    TextButton(submit, enabled = name.isNotBlank() && pointsValid && !busy) { Text(action) }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).imePadding().fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).widthIn(max = 640.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ErrorText(error)
                OutlinedTextField(
                    name, { name = it },
                    Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    description, { description = it },
                    Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.description)) },
                    minLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                if (structural) {
                    SectionTitle(R.string.format)
                    Column(Modifier.selectableGroup()) {
                        Format.all.forEach { f ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .selectable(f == format, role = Role.RadioButton) { format = f },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(f == format, null, Modifier.padding(horizontal = 12.dp))
                                Text(stringResource(formatLabel(f)))
                            }
                        }
                    }
                    SectionTitle(R.string.options)
                    when (format) {
                        Format.SINGLE -> SwitchRow(R.string.option_third_place, thirdPlace) { thirdPlace = it }
                        Format.DOUBLE -> SwitchRow(R.string.option_reset, reset) { reset = it }
                        else -> {
                            SwitchRow(R.string.option_two_legs, twoLegs) { twoLegs = it }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PointsField(R.string.points_win, win, Modifier.weight(1f)) { win = it }
                                PointsField(R.string.points_draw, draw, Modifier.weight(1f)) { draw = it }
                                PointsField(R.string.points_loss, loss, Modifier.weight(1f)) { loss = it }
                            }
                        }
                    }
                    Text(
                        stringResource(if (format == Format.ROUND_ROBIN) R.string.hint_odd else R.string.hint_byes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SwitchRow(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked, null)
    }
}

@Composable
private fun PointsField(label: Int, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value,
        { if (Regex("-?\\d{0,3}").matches(it)) onChange(it) },
        modifier,
        label = { Text(stringResource(label), maxLines = 1) },
        singleLine = true,
        isError = value.toIntOrNull() == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}
