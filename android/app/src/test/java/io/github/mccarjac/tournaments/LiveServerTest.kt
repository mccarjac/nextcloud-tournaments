package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.DirectoryEntry
import io.github.mccarjac.tournaments.api.Format
import io.github.mccarjac.tournaments.api.Permission
import io.github.mccarjac.tournaments.api.TournamentOptions
import io.github.mccarjac.tournaments.api.TournamentsApi
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

/**
 * Runs one tournament from start to finish on a real Nextcloud server. Skipped unless
 * TOURNAMENTS_TEST_SERVER, _USER and _PASSWORD are set; see README.md.
 */
class LiveServerTest {
    @Test
    fun `whole life of a tournament`() {
        val server = System.getenv("TOURNAMENTS_TEST_SERVER")
        val user = System.getenv("TOURNAMENTS_TEST_USER")
        val password = System.getenv("TOURNAMENTS_TEST_PASSWORD")
        assumeNotNull(server, user, password)
        runBlocking { play(TournamentsApi(OkHttpClient(), server!!, user!!, password!!), user) }
    }

    private suspend fun play(api: TournamentsApi, user: String) {
        val id = api.create("Live test", "From LiveServerTest", Format.SINGLE, TournamentOptions(thirdPlace = true)).tournament.id
        try {
            assertTrue(api.list().any { it.id == id && it.permission == Permission.OWNER })
            api.addParticipant(id, api.search(user, teams = true).first { it.kind == "user" })
            listOf("B", "C", "Dé").forEach { api.addGuest(id, it, listOf("x", "y")) }
            var detail = api.get(id)
            assertEquals(listOf("x", "y"), detail.participants.last().members)

            detail = api.updateParticipant(id, detail.participants.last().id, "D", listOf("z"))
            assertEquals("D", detail.participants.last().displayName)
            val reversed = detail.participants.sortedByDescending { it.seed }.map { it.id }
            detail = api.reorder(id, reversed)
            assertEquals(reversed, detail.participants.sortedBy { it.seed }.map { it.id })
            assertEquals(4, api.shuffle(id).participants.size)
            detail = api.addGuest(id, "Extra", emptyList())
            assertEquals(4, api.removeParticipant(id, detail.participants.single { it.displayName == "Extra" }.id).participants.size)
            detail = api.update(id, "Live test 2", "", Format.SINGLE, TournamentOptions(thirdPlace = true))
            assertEquals("Live test 2", detail.tournament.name)

            detail = api.start(id)
            assertEquals("running", detail.tournament.status)
            while (true) {
                val next = detail.matches.firstOrNull { it.status == "ready" } ?: break
                detail = api.report(id, next.id, 2, 1, force = false)
            }
            assertEquals("finished", detail.tournament.status)
            assertNotNull(detail.champion)

            val first = detail.matches.first { it.isDone }
            val conflict = runCatching { api.report(id, first.id, 0, 3, force = false) }.exceptionOrNull()
            assertTrue((conflict as ApiException.Conflict).matchIds.isNotEmpty())
            detail = api.report(id, first.id, 0, 3, force = true)
            assertEquals("running", detail.tournament.status)
            val draw = runCatching { api.report(id, first.id, 1, 1, force = false) }.exceptionOrNull()
            assertTrue(draw is ApiException.Server && draw.code == 400 && draw.message != null)
            detail = api.report(id, first.id, null, null, force = true)
            assertNull(detail.matches.single { it.id == first.id }.scoreA)

            val other: DirectoryEntry = api.search("", teams = false).first { it.kind == "user" && it.ref != user }
            detail = api.addShare(id, other.kind, other.ref, Permission.VIEW)
            detail = api.addShare(id, other.kind, other.ref, Permission.EDIT)
            assertEquals(Permission.EDIT, detail.shares.single().permission)
            assertTrue(api.removeShare(id, detail.shares.single().id).shares.isEmpty())
            assertNotNull(api.setPublicLink(id, true).tournament.publicToken)
            assertNull(api.setPublicLink(id, false).tournament.publicToken)

            assertTrue(api.reset(id).matches.isEmpty())
        } finally {
            api.delete(id)
        }
        assertTrue(runCatching { api.get(id) }.exceptionOrNull() is ApiException.NotFound)
    }
}
