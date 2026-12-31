package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.AppJson
import io.github.mccarjac.tournaments.api.DirectoryEntry
import io.github.mccarjac.tournaments.api.Points
import io.github.mccarjac.tournaments.api.TournamentDetail
import io.github.mccarjac.tournaments.api.TournamentOptions
import io.github.mccarjac.tournaments.api.TournamentsApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Credentials
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TournamentsApiTest {
    private val server = MockWebServer()
    private lateinit var api: TournamentsApi

    @Before
    fun start() {
        server.start()
        api = TournamentsApi(OkHttpClient(), server.url("/cloud").toString(), "älice", "pass")
    }

    @After fun stop() = server.close()

    private fun respond(body: String, code: Int = 200) =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    /** Checks what a call sends; [path] is relative to the API root. */
    private suspend fun sends(method: String, path: String, body: String?, call: suspend TournamentsApi.() -> Unit) {
        respond(ocs(fixture("draft")))
        api.call()
        val request = server.takeRequest()
        assertEquals(method, request.method)
        assertEquals("/cloud/ocs/v2.php/apps/tournaments/api/v1/$path", request.url.encodedPath)
        if (body != null) {
            assertEquals(Json.parseToJsonElement(body), Json.parseToJsonElement(request.body!!.utf8()))
            assertTrue(request.headers["Content-Type"]!!.startsWith("application/json"))
        }
        assertEquals("true", request.headers["OCS-APIRequest"])
        assertEquals("application/json", request.headers["Accept"])
        assertEquals(Credentials.basic("älice", "pass", Charsets.UTF_8), request.headers["Authorization"])
    }

    @Test
    fun `every call matches the server's routes`() = runTest {
        sends("GET", "tournaments/7", null) { get(7) }
        sends(
            "POST", "tournaments",
            """{"name":"Cup","description":"d","type":"round_robin","options":{"third_place":false,
                "grand_final_reset":true,"rr_legs":2,"points":{"win":2,"draw":1,"loss":0}}}""",
        ) { create("Cup", "d", "round_robin", TournamentOptions(legs = 2, points = Points(win = 2))) }
        sends("PUT", "tournaments/7", """{"name":"Cup","description":""}""") { update(7, "Cup", "") }
        sends("DELETE", "tournaments/7", null) { delete(7) }
        sends("POST", "tournaments/7/start", "{}") { start(7) }
        sends("POST", "tournaments/7/reset", "{}") { reset(7) }
        sends("POST", "tournaments/7/participants", """{"kind":"group","ref":"crew"}""") {
            addParticipant(7, DirectoryEntry("group", "crew", "Crew"))
        }
        sends("POST", "tournaments/7/participants", """{"kind":"guest","displayName":"Reds","members":["A","B"]}""") {
            addGuest(7, "Reds", listOf("A", "B"))
        }
        sends("PUT", "tournaments/7/participants/3", """{"displayName":"Blues"}""") { updateParticipant(7, 3, "Blues", null) }
        sends("DELETE", "tournaments/7/participants/3", null) { removeParticipant(7, 3) }
        sends("PUT", "tournaments/7/seeding", """{"order":[3,1,2]}""") { reorder(7, listOf(3, 1, 2)) }
        sends("POST", "tournaments/7/shuffle", "{}") { shuffle(7) }
        sends("PUT", "tournaments/7/matches/9", """{"scoreA":2,"scoreB":1,"force":true}""") { report(7, 9, 2, 1, true) }
        sends("PUT", "tournaments/7/matches/9", """{"scoreA":null,"scoreB":null,"force":false}""") {
            report(7, 9, null, null, false)
        }
        sends("POST", "tournaments/7/shares", """{"type":"user","with":"bob","permission":"edit"}""") {
            addShare(7, "user", "bob", "edit")
        }
        sends("DELETE", "tournaments/7/shares/4", null) { removeShare(7, 4) }
        sends("POST", "tournaments/7/public-link", "{}") { setPublicLink(7, true) }
        sends("DELETE", "tournaments/7/public-link", null) { setPublicLink(7, false) }
    }

    @Test
    fun `search encodes the query`() = runTest {
        respond(ocs("""[{"kind":"user","ref":"bob","displayName":"Bob"}]"""))
        assertEquals(listOf(DirectoryEntry("user", "bob", "Bob")), api.search("b & c", teams = false))
        val url = server.takeRequest().url
        assertEquals("b & c", url.queryParameter("q"))
        assertEquals("0", url.queryParameter("teams"))
    }

    @Test
    fun `reads real server responses`() {
        val double = AppJson.decodeFromString(TournamentDetail.serializer(), fixture("double"))
        assertEquals("double", double.tournament.format)
        assertTrue(double.matches.any { it.isBye } && double.matches.any { it.isDone })
        val robin = AppJson.decodeFromString(TournamentDetail.serializer(), fixture("round_robin"))
        assertTrue(robin.standings.first().scored > 0)
        assertEquals(robin.standings.first().id, robin.champion)
    }

    private suspend fun failure(code: Int, body: String): ApiException {
        respond(body, code)
        return try {
            api.get(1)
            throw AssertionError("expected a failure")
        } catch (e: ApiException) {
            e
        }
    }

    @Test
    fun `failures are told apart`() = runTest {
        assertTrue(failure(401, ocs("[]", 997)) is ApiException.Unauthorized)
        assertTrue(failure(404, ocs("[]", 998)) is ApiException.AppMissing)
        assertTrue(failure(404, ocs("""{"message":"Tournament not found"}""", 404)) is ApiException.NotFound)
        val conflict = failure(409, ocs("""{"message":"Later results","matchIds":[4,5]}""", 409))
        assertEquals(listOf(4L, 5L), (conflict as ApiException.Conflict).matchIds)
        assertEquals("No permission", failure(403, ocs("""{"message":"No permission"}""", 403)).message)
        // Not from Nextcloud's API: a proxy page or a misconfigured server.
        assertNull(failure(502, "<html>Bad gateway</html>").message)
        assertTrue(failure(404, "<html>nginx</html>") is ApiException.Server)
        assertTrue(failure(200, "<html>captive portal</html>") is ApiException.Server)
        server.close()
        val offline = runCatching { api.get(1) }.exceptionOrNull()
        assertTrue(offline is ApiException.Network)
    }

    @Test
    fun `credentials are not sent on to a redirect target`() = runTest {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/other").build())
        assertTrue(runCatching { api.get(1) }.exceptionOrNull() is ApiException.Server)
        assertEquals(1, server.requestCount)
    }
}
