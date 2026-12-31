package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.api.AppJson
import io.github.mccarjac.tournaments.api.TournamentDetail
import io.github.mccarjac.tournaments.ui.Connector
import io.github.mccarjac.tournaments.ui.RoundTitle
import io.github.mccarjac.tournaments.ui.SectionKind
import io.github.mccarjac.tournaments.ui.Side
import io.github.mccarjac.tournaments.ui.SlotLabel
import io.github.mccarjac.tournaments.ui.bracketSections
import io.github.mccarjac.tournaments.ui.matchNumbers
import io.github.mccarjac.tournaments.ui.scheduleRounds
import io.github.mccarjac.tournaments.ui.slotLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses responses recorded from a real server; see fixtures/README.md. */
class BracketLayoutTest {
    private fun load(name: String) = AppJson.decodeFromString(TournamentDetail.serializer(), fixture(name))

    @Test
    fun `single elimination with six players and a third-place match`() {
        val matches = load("single").matches
        val (main, third) = bracketSections("single", matches)
        assertEquals(SectionKind.BRACKET, main.kind)
        assertEquals(SectionKind.THIRD_PLACE, third.kind)
        assertEquals(listOf(4, 2, 1), main.columns.map { it.matches.size })
        assertEquals(
            listOf(RoundTitle.Quarterfinals, RoundTitle.Semifinals, RoundTitle.Final),
            main.columns.map { it.title },
        )
        assertEquals(
            listOf(Connector(0, 0, 0), Connector(0, 1, 0), Connector(0, 2, 1), Connector(0, 3, 1), Connector(1, 0, 0), Connector(1, 1, 0)),
            main.connectors,
        )
        // Two of the eight places are byes: 2 + 2 + third place + final are played.
        assertEquals((1..6).toList(), matchNumbers(matches).values.toList())
    }

    @Test
    fun `slots say where their player comes from`() {
        val matches = load("single").matches
        val numbers = matchNumbers(matches)
        val bye = matches.first { it.isBye }
        assertTrue(listOf(Side.A, Side.B).any { slotLabel(bye, it, numbers) == SlotLabel.Bye })
        val third = matches.single { it.bracket == "P3" }
        assertEquals(SlotLabel.LoserOf(numbers.getValue("W2-1")), slotLabel(third, Side.A, numbers))
        val final = matches.single { it.key == "W3-1" }
        assertEquals(SlotLabel.WinnerOf(numbers.getValue("W2-2")), slotLabel(final, Side.B, numbers))
    }

    @Test
    fun `double elimination has three sections and hides an unneeded decider`() {
        val matches = load("double").matches
        val sections = bracketSections("double", matches)
        assertEquals(listOf(SectionKind.WINNERS, SectionKind.LOSERS, SectionKind.GRAND_FINAL), sections.map { it.kind })
        assertEquals(RoundTitle.WinnersFinal, sections[0].columns.last().title)
        assertEquals(RoundTitle.LosersFinal, sections[1].columns.last().title)
        sections.forEach { section ->
            section.connectors.forEach {
                assertTrue(it.fromRow < section.columns[it.fromColumn].matches.size)
                assertTrue(it.toRow < section.columns[it.fromColumn + 1].matches.size)
            }
        }
        val void = matches.map { if (it.key == "GF2") it.copy(status = "void") else it }
        assertEquals(1, bracketSections("double", void).last().columns.size)
        val open = matches.map { if (it.key == "GF2") it.copy(status = "pending", a = null, b = null) else it }
        val decider = bracketSections("double", open).last()
        assertEquals(listOf(RoundTitle.GrandFinal, RoundTitle.Decider), decider.columns.map { it.title })
        assertEquals(listOf(Connector(0, 0, 0)), decider.connectors)
        assertEquals(SlotLabel.IfNeeded, slotLabel(open.single { it.key == "GF2" }, Side.A, matchNumbers(open)))
    }

    @Test
    fun `round robin with five players sits one out each round`() {
        val rounds = scheduleRounds(load("round_robin").matches)
        assertEquals(listOf(1, 2, 3, 4, 5), rounds.map { it.number })
        assertTrue(rounds.all { it.matches.size == 2 && it.done })
        assertEquals(5, rounds.flatMap { it.sittingOut }.toSet().size)
    }
}
