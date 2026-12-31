package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.TournamentsApi
import io.github.mccarjac.tournaments.data.Connection
import io.github.mccarjac.tournaments.data.DiskCache
import io.github.mccarjac.tournaments.data.TournamentRepository
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TournamentRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val dir get() = File(folder.root, "account")
    private val list = """[{"id":1,"name":"Cup","format":"single","status":"draft","permission":"owner"}]"""

    private fun detail(name: String, id: Int = 1) =
        """{"tournament":{"id":$id,"name":"$name","format":"single","status":"draft","permission":"owner"}}"""

    @Before fun start() = server.start()

    @After fun stop() = server.close()

    private fun repository() = TournamentRepository(
        TournamentsApi(OkHttpClient(), server.url("/").toString().trimEnd('/'), "a", "p"), DiskCache(dir),
    ) { 1000 }

    private fun respond(body: String, code: Int = 200) =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    @Test
    fun `saved tournaments can be read offline`() = runTest {
        respond(ocs(list))
        respond(ocs(detail("Cup")))
        repository().run { refreshList(); refresh(1) }
        server.close()

        val offline = repository()
        offline.loadCachedList()
        offline.loadCached(1)
        assertEquals("Cup", offline.list.value!!.value.single().name)
        assertEquals(1000, offline.tournament(1).value!!.at)
        assertTrue(runCatching { offline.refresh(1) }.exceptionOrNull() is ApiException.Network)
        assertEquals(Connection.OFFLINE, offline.connection.value)
        assertNotNull(offline.tournament(1).value)
    }

    @Test
    fun `a tournament that is gone is forgotten`() = runTest {
        respond(ocs(list))
        respond(ocs(detail("Cup")))
        respond(ocs("""{"message":"Tournament not found"}""", 404), 404)
        val repository = repository()
        repository.refreshList()
        repository.refresh(1)
        assertTrue(runCatching { repository.refresh(1) }.exceptionOrNull() is ApiException.NotFound)
        assertNull(repository.tournament(1).value)
        assertTrue(repository.list.value!!.value.isEmpty())
        assertEquals(listOf("list.json"), dir.list()!!.toList())
    }

    @Test
    fun `copies of tournaments missing from the list are deleted`() = runTest {
        respond(ocs(detail("Old", id = 2)))
        respond(ocs(list))
        repository().run { refresh(2); refreshList() }
        assertEquals(listOf("list.json"), dir.list()!!.toList())
    }

    @Test
    fun `a change updates the list too`() = runTest {
        respond(ocs(list))
        respond(ocs(detail("Renamed")))
        val repository = repository()
        repository.refreshList()
        repository.change { it.update(1, "Renamed", "") }
        assertEquals("Renamed", repository.list.value!!.value.single().name)
    }

    @Test
    fun `a slow refresh does not undo a change made meanwhile`() = runTest {
        val refreshArrived = CountDownLatch(1)
        val changed = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val name = if (request.method == "GET") {
                    refreshArrived.countDown()
                    changed.await(10, TimeUnit.SECONDS)
                    "Before"
                } else {
                    "After"
                }
                return MockResponse.Builder().body(ocs(detail(name))).build()
            }
        }
        val repository = repository()
        val refresh = async(Dispatchers.IO) { repository.refresh(1) }
        assertTrue(refreshArrived.await(10, TimeUnit.SECONDS))
        repository.change { it.update(1, "After", "") }
        changed.countDown()
        refresh.await()
        assertEquals("After", repository.tournament(1).value!!.value.tournament.name)
    }

    @Test
    fun `a cancelled request does not look like a lost connection`() = runTest {
        val arrived = CountDownLatch(1)
        val done = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                arrived.countDown()
                done.await(10, TimeUnit.SECONDS)
                return MockResponse.Builder().body(ocs(list)).build()
            }
        }
        val repository = repository()
        val refresh = async(Dispatchers.IO) { repository.refreshList() }
        assertTrue(arrived.await(10, TimeUnit.SECONDS))
        refresh.cancelAndJoin()
        done.countDown()
        assertEquals(Connection.ONLINE, repository.connection.value)
    }

    @Test
    fun `a revoked password asks for signing in and keeps the copy`() = runTest {
        respond(ocs(list))
        respond(ocs("[]", 997), 401)
        val repository = repository()
        repository.refreshList()
        assertTrue(runCatching { repository.refreshList() }.isFailure)
        assertEquals(Connection.SIGNED_OUT, repository.connection.value)
        assertNotNull(repository.list.value)
    }

    @Test
    fun `signing out revokes the password and deletes the copy`() = runTest {
        respond(ocs(list))
        respond(ocs("[]"))
        val repository = repository()
        repository.refreshList()
        assertTrue(repository.signOut())
        assertFalse(dir.exists())
        server.takeRequest()
        server.takeRequest().let {
            assertEquals("DELETE /ocs/v2.php/core/apppassword", "${it.method} ${it.url.encodedPath}")
        }
    }

    @Test
    fun `signing out offline says the password was not revoked`() = runTest {
        val repository = repository()
        server.close()
        assertFalse(repository.signOut())
    }
}
