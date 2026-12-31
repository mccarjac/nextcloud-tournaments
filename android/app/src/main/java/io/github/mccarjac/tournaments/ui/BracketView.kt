package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.Match

private val CardWidth = 208.dp
private val ColumnGap = 32.dp
private val RowGap = 16.dp

@Composable
fun BracketSectionView(
    section: BracketSection,
    names: Map<Long, String>,
    numbers: Map<String, Int>,
    showTitle: Boolean,
    onOpen: ((Match) -> Unit)?,
) {
    // Cards grow with the user's text size, so everything is laid out from the text height.
    val cardHeight = sideHeight() * 2
    val height = (cardHeight + RowGap) * section.rows
    val columnStep = CardWidth + ColumnGap
    val lineColor = MaterialTheme.colorScheme.outline
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Column(Modifier.padding(top = 16.dp)) {
        if (showTitle) {
            Text(
                stringResource(sectionTitle(section.kind)),
                Modifier.padding(horizontal = 16.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
                section.columns.forEach {
                    Text(
                        roundTitle(it.title),
                        Modifier.width(CardWidth),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            // Each column spreads its matches evenly, which centres a match between its feeders.
            Box(
                Modifier
                    .size(columnStep * section.columns.size - ColumnGap, height)
                    .drawBehind {
                        fun y(column: Int, row: Int) = size.height * (row + 0.5f) / section.columns[column].matches.size
                        fun point(x: Float, y: Float) = Offset(if (rtl) size.width - x else x, y)
                        section.connectors.forEach { c ->
                            val start = (columnStep * c.fromColumn + CardWidth).toPx()
                            val middle = start + ColumnGap.toPx() / 2
                            val end = start + ColumnGap.toPx()
                            val from = y(c.fromColumn, c.fromRow)
                            val to = y(c.fromColumn + 1, c.toRow)
                            val stroke = 1.dp.toPx()
                            drawLine(lineColor, point(start, from), point(middle, from), stroke)
                            drawLine(lineColor, point(middle, from), point(middle, to), stroke)
                            drawLine(lineColor, point(middle, to), point(end, to), stroke)
                        }
                    },
            ) {
                section.columns.forEachIndexed { column, (_, matches) ->
                    matches.forEachIndexed { row, match ->
                        if (!match.isVoid) {
                            val top = height * ((row + 0.5f) / matches.size) - cardHeight / 2
                            MatchCard(
                                match, names, numbers, onOpen,
                                Modifier.offset(columnStep * column, top).size(CardWidth, cardHeight),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun sideHeight() = with(LocalDensity.current) { maxOf(32.dp, 26.sp.toDp()) }

@Composable
fun ScheduleRoundView(round: ScheduleRound, names: Map<Long, String>, onOpen: ((Match) -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.round, round.number),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            if (round.done) {
                Icon(
                    painterResource(R.drawable.ic_check), stringResource(R.string.round_done), Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            round.matches.forEach { match ->
                MatchCard(match, names, emptyMap(), onOpen, Modifier.widthIn(max = 400.dp).fillMaxWidth().height(sideHeight() * 2.4f))
            }
        }
        round.sittingOut.forEach {
            Text(
                stringResource(R.string.sits_out, names[it] ?: "?"),
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** [onOpen] is null for people who can't enter results. */
@Composable
private fun MatchCard(
    match: Match,
    names: Map<Long, String>,
    numbers: Map<String, Int>,
    onOpen: ((Match) -> Unit)?,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val color = if (match.status == "pending") colors.surfaceContainer else colors.surfaceContainerLowest
    val border = BorderStroke(1.dp, if (match.status == "ready") colors.primary else colors.outlineVariant)
    val winner = match.winner?.let { names[it] }?.takeIf { match.isDone }
    val state = winner?.let { stringResource(R.string.winner_is, it) }
    val described = modifier.alpha(if (match.isBye) 0.6f else 1f).semantics(mergeDescendants = true) {
        if (state != null) stateDescription = state
    }
    val content = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            numbers[match.key]?.let {
                Text(
                    it.toString(),
                    Modifier.width(28.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Column(Modifier.weight(1f)) {
                SideRow(match, Side.A, names, numbers, Modifier.weight(1f))
                HorizontalDivider(color = colors.outlineVariant)
                SideRow(match, Side.B, names, numbers, Modifier.weight(1f))
            }
        }
    }
    if (onOpen != null && match.canReport) {
        Surface({ onOpen(match) }, described, shape = shape, color = color, border = border, content = content)
    } else {
        Surface(described, shape = shape, color = color, border = border, content = content)
    }
}

@Composable
private fun SideRow(match: Match, side: Side, names: Map<Long, String>, numbers: Map<String, Int>, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val participant = if (side == Side.A) match.a else match.b
    val score = if (side == Side.A) match.scoreA else match.scoreB
    val won = participant != null && participant == match.winner && match.isDone
    val lost = match.isDone && match.winner != null && !won
    Row(
        modifier.fillMaxWidth().padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            slotText(slotLabel(match, side, numbers), names),
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (won) FontWeight.Bold else null,
            fontStyle = if (participant == null) FontStyle.Italic else null,
            color = if (lost || participant == null) colors.onSurfaceVariant else colors.onSurface,
        )
        if (score != null) {
            Text(
                score.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (won) colors.tertiary else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun slotText(label: SlotLabel, names: Map<Long, String>): String = when (label) {
    is SlotLabel.Name -> names[label.participantId] ?: "?"
    is SlotLabel.WinnerOf -> stringResource(R.string.winner_of, label.number)
    is SlotLabel.LoserOf -> stringResource(R.string.loser_of, label.number)
    SlotLabel.Bye -> stringResource(R.string.bye)
    SlotLabel.IfNeeded -> stringResource(R.string.if_needed)
    SlotLabel.ToBeDecided -> stringResource(R.string.to_be_decided)
}

private fun sectionTitle(kind: SectionKind): Int = when (kind) {
    SectionKind.BRACKET -> R.string.bracket
    SectionKind.THIRD_PLACE -> R.string.third_place
    SectionKind.WINNERS -> R.string.winners_bracket
    SectionKind.LOSERS -> R.string.losers_bracket
    SectionKind.GRAND_FINAL -> R.string.grand_final
}

@Composable
private fun roundTitle(title: RoundTitle): String = when (title) {
    is RoundTitle.Round -> stringResource(R.string.round, title.number)
    RoundTitle.Quarterfinals -> stringResource(R.string.quarterfinals)
    RoundTitle.Semifinals -> stringResource(R.string.semifinals)
    RoundTitle.Final -> stringResource(R.string.final_round)
    RoundTitle.WinnersFinal -> stringResource(R.string.winners_final)
    RoundTitle.LosersFinal -> stringResource(R.string.losers_final)
    RoundTitle.ThirdPlace -> stringResource(R.string.third_place_match)
    RoundTitle.GrandFinal -> stringResource(R.string.grand_final)
    RoundTitle.Decider -> stringResource(R.string.deciding_match)
}
