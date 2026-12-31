package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.Standing

/** A number column: short heading, spoken heading and value. */
private class NumberColumn(val short: Int, val long: Int, val value: (Standing) -> String)

// Points come first so they are visible on narrow screens without scrolling.
private val RoundRobinColumns = listOf(
    NumberColumn(R.string.col_points, R.string.points) { it.points.toString() },
    NumberColumn(R.string.col_played, R.string.played) { it.played.toString() },
    NumberColumn(R.string.col_won, R.string.won) { it.won.toString() },
    NumberColumn(R.string.col_drawn, R.string.drawn) { it.drawn.toString() },
    NumberColumn(R.string.col_lost, R.string.lost) { it.lost.toString() },
    NumberColumn(R.string.col_for, R.string.points_scored) { it.scored.toString() },
    NumberColumn(R.string.col_against, R.string.points_conceded) { it.against.toString() },
    NumberColumn(R.string.col_diff, R.string.point_difference) { if (it.diff > 0) "+${it.diff}" else it.diff.toString() },
)

private val EliminationColumns = listOf(
    NumberColumn(R.string.wins, R.string.wins) { it.wins.toString() },
    NumberColumn(R.string.losses, R.string.losses) { it.losses.toString() },
)

@Composable
fun StandingsTable(standings: List<Standing>, names: Map<Long, String>, roundRobin: Boolean) {
    val columns = if (roundRobin) RoundRobinColumns else EliminationColumns
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val numberWidth = (if (roundRobin) 34.dp else 64.dp) * scale
    val rankWidth = 32.dp * scale
    Column(Modifier.padding(16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // The name takes the spare width; below a readable minimum the table scrolls sideways.
            val nameWidth = maxOf(116.dp * scale, maxWidth - rankWidth - numberWidth * columns.size)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Row(Modifier.padding(vertical = 8.dp).clearAndSetSemantics { }) {
                    Cell("#", rankWidth)
                    Cell(stringResource(R.string.participant), nameWidth, TextAlign.Start)
                    columns.forEach { Cell(stringResource(it.short), numberWidth) }
                }
                standings.forEach { row ->
                    HorizontalDivider(Modifier.width(rankWidth + nameWidth + numberWidth * columns.size))
                    val name = names[row.id] ?: "?"
                    val stillIn = !roundRobin && row.rank == null
                    val description = buildList {
                        add(name)
                        add(if (row.rank != null) stringResource(R.string.rank, row.rank) else stringResource(R.string.still_in))
                        columns.forEach { add(stringResource(it.long) + " " + it.value(row)) }
                    }.joinToString(", ")
                    val leader = row.rank == 1
                    Row(
                        Modifier
                            .background(if (leader) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .padding(vertical = 10.dp)
                            .clearAndSetSemantics { contentDescription = description },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val weight = if (leader) FontWeight.Bold else null
                        Cell(row.rank?.toString() ?: "–", rankWidth, weight = weight)
                        Column(Modifier.width(nameWidth)) {
                            Cell(name, nameWidth, TextAlign.Start, weight)
                            if (stillIn) {
                                Text(
                                    stringResource(R.string.still_in),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        columns.forEach { Cell(it.value(row), numberWidth, weight = weight) }
                    }
                }
            }
        }
        if (roundRobin) {
            Text(
                stringResource(R.string.tiebreak_hint),
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Cell(
    text: String,
    width: Dp,
    align: TextAlign = TextAlign.Center,
    weight: FontWeight? = null,
) {
    Text(
        text,
        Modifier.width(width),
        textAlign = align,
        fontWeight = weight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium,
    )
}
