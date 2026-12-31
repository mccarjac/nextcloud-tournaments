package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.auth.Credentials
import io.github.mccarjac.tournaments.auth.LoginException
import io.github.mccarjac.tournaments.auth.LoginException.Reason
import io.github.mccarjac.tournaments.auth.LoginFlow
import io.github.mccarjac.tournaments.auth.PendingLogin
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class LoginFlowTest {
    private val server = MockWebServer()
    private var now = 0L
    private val flow = LoginFlow(OkHttpClient()) { now }
    private val base get() = server.url("/").toString().trimEnd('/')

    @Before fun start() = server.start()

    @After fun stop() = server.close()

    private fun respond(code: Int, body: String = "") =
        server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun failure(block: suspend () -> Unit): Reason =
        assertThrows(LoginException::class.java) { runTest { block() } }.reason

    @Test
    fun `starts and waits for approval`() = runTest {
        respond(200, """{"installed":true,"version":"35.0.0"}""")
        respond(200, """{"poll":{"token":"t0k","endpoint":"$base/elsewhere"},"login":"$base/index.php/login/v2/flow/x"}""")
        respond(404, "[]")
        respond(200, """{"server":"http://internal","loginName":"alice","appPassword":"secret"}""")

        val pending = flow.start(base)
        assertEquals("$base/index.php/login/v2/flow/x", pending.loginUrl)
        assertEquals(Credentials(base, "alice", "secret"), flow.await(pending))

        assertEquals("/status.php", server.takeRequest().url.encodedPath)
        server.takeRequest().let { assertEquals("POST /index.php/login/v2", "${it.method} ${it.url.encodedPath}") }
        repeat(2) {
            val poll = server.takeRequest()
            assertEquals("/index.php/login/v2/poll", poll.url.encodedPath)
            assertEquals("token=t0k", poll.body?.utf8())
        }
    }

    @Test
    fun `follows a redirect to the real base address`() = runTest {
        server.enqueue(MockResponse.Builder().code(301).addHeader("Location", "/cloud/status.php").build())
        respond(200, """{"installed":true}""")
        respond(200, """{"poll":{"token":"t","endpoint":""},"login":"$base/cloud/flow"}""")
        assertEquals("$base/cloud", flow.start(base).server)
    }

    @Test
    fun `other sites are not Nextcloud`() {
        respond(200, "<html>Hello</html>")
        assertEquals(Reason.NOT_NEXTCLOUD, failure { flow.start(base) })
    }

    @Test
    fun `unreachable servers are reported`() {
        val address = base
        server.close()
        assertEquals(Reason.UNREACHABLE, failure { flow.start(address) })
    }

    @Test
    fun `gives up when the sign-in has expired`() {
        now = LoginFlow.LIFETIME_MS
        assertEquals(Reason.EXPIRED, failure { flow.await(PendingLogin(base, "$base/x", "t", 0)) })
    }
}
