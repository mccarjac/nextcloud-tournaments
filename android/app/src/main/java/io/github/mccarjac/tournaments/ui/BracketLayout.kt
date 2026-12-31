package io.github.mccarjac.tournaments.ui

import io.github.mccarjac.tournaments.api.Format
import io.github.mccarjac.tournaments.api.Match

// How matches are arranged and labelled, as in src/components/BracketView.vue and MatchCard.vue.

enum class SectionKind { BRACKET, THIRD_PLACE, WINNERS, LOSERS, GRAND_FINAL }

sealed interface RoundTitle {
    data class Round(val number: Int) : RoundTitle
    data object Quarterfinals : RoundTitle
    data object Semifinals : RoundTitle
    data object Final : RoundTitle
    data object WinnersFinal : RoundTitle
    data object LosersFinal : RoundTitle
    data object ThirdPlace : RoundTitle
    data object GrandFinal : RoundTitle
    data object Decider : RoundTitle
}

data class BracketColumn(val title: RoundTitle, val matches: List<Match>)

/** A line from the match at [fromColumn]/[fromRow] to one in the next column. */
data class Connector(val fromColumn: Int, val fromRow: Int, val toRow: Int)

data class BracketSection(val kind: SectionKind, val columns: List<BracketColumn>) {
    val rows: Int = columns.maxOf { it.matches.size }

    val connectors: List<Connector> = columns.zipWithNext().flatMapIndexed { index, (from, to) ->
        val sources = from.matches.withIndex().filterNot { it.value.isVoid }.associate { it.value.key to it.index }
        to.matches.withIndex().filterNot { it.value.isVoid }.flatMap { (row, match) ->
            listOfNotNull(match.aFrom, match.bFrom).mapNotNull { feed ->
                sources[feed.substringBefore(':')]?.let { Connector(index, it, row) }
            }.distinct()
        }
    }
}

/** Numbers for the matches that are actually played, in play order. */
fun matchNumbers(matches: List<Match>): Map<String, Int> =
    matches.filterNot { it.isVoid || it.isBye }.withIndex().associate { (i, m) -> m.key to i + 1 }

fun bracketSections(format: String, matches: List<Match>): List<BracketSection> {
    fun by(bracket: String) = matches.filter { it.bracket == bracket }

    fun columns(list: List<Match>, title: (round: Int, fromEnd: Int) -> RoundTitle): List<BracketColumn> {
        val rounds = list.groupBy { it.round }.toSortedMap()
        return rounds.map { (round, inRound) ->
            BracketColumn(title(round, rounds.size - round), inRound.sortedBy { it.position })
        }
    }

    val sections = if (format == Format.SINGLE) {
        listOf(
            SectionKind.BRACKET to columns(by("W")) { round, fromEnd ->
                when (fromEnd) {
                    0 -> RoundTitle.Final
                    1 -> RoundTitle.Semifinals
                    2 -> RoundTitle.Quarterfinals
                    else -> RoundTitle.Round(round)
                }
            },
            SectionKind.THIRD_PLACE to columns(by("P3")) { _, _ -> RoundTitle.ThirdPlace },
        )
    } else {
        val finals = by("GF") + by("GF2").filterNot { it.isVoid }
        listOf(
            SectionKind.WINNERS to columns(by("W")) { round, fromEnd ->
                if (fromEnd == 0) RoundTitle.WinnersFinal else RoundTitle.Round(round)
            },
            SectionKind.LOSERS to columns(by("L")) { round, fromEnd ->
                if (fromEnd == 0) RoundTitle.LosersFinal else RoundTitle.Round(round)
            },
            SectionKind.GRAND_FINAL to finals.mapIndexed { i, m ->
                BracketColumn(if (i == 0) RoundTitle.GrandFinal else RoundTitle.Decider, listOf(m))
            },
        )
    }
    return sections.filter { it.second.isNotEmpty() }.map { BracketSection(it.first, it.second) }
}

data class ScheduleRound(val number: Int, val matches: List<Match>, val sittingOut: List<Long>) {
    val done get() = matches.all { it.isDone }
}

fun scheduleRounds(matches: List<Match>): List<ScheduleRound> =
    matches.groupBy { it.round }.toSortedMap().map { (round, list) ->
        val (byes, played) = list.partition { it.isBye }
        ScheduleRound(round, played, byes.mapNotNull { it.winner })
    }

enum class Side { A, B }

sealed interface SlotLabel {
    data class Name(val participantId: Long) : SlotLabel
    data class WinnerOf(val number: Int) : SlotLabel
    data class LoserOf(val number: Int) : SlotLabel
    data object Bye : SlotLabel
    data object IfNeeded : SlotLabel
    data object ToBeDecided : SlotLabel
}

fun slotLabel(match: Match, side: Side, numbers: Map<String, Int>): SlotLabel {
    val participant = if (side == Side.A) match.a else match.b
    if (participant != null) return SlotLabel.Name(participant)
    if (if (side == Side.A) match.aEmpty else match.bEmpty) return SlotLabel.Bye
    val from = (if (side == Side.A) match.aFrom else match.bFrom) ?: return SlotLabel.ToBeDecided
    val type = from.substringAfter(':')
    if (type == "reset") return SlotLabel.IfNeeded
    val number = numbers[from.substringBefore(':')] ?: return SlotLabel.ToBeDecided
    return if (type == "lose") SlotLabel.LoserOf(number) else SlotLabel.WinnerOf(number)
}
