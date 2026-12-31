package io.github.mccarjac.tournaments.auth

import io.github.mccarjac.tournaments.api.AppJson
import io.github.mccarjac.tournaments.api.HttpResult
import io.github.mccarjac.tournaments.api.fetch
import java.io.IOException
import javax.net.ssl.SSLException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class LoginException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { UNREACHABLE, CERTIFICATE, NOT_NEXTCLOUD, INSECURE_REDIRECT, EXPIRED }
}

/** A sign-in waiting for the user to approve it in the browser. */
@Serializable
data class PendingLogin(val server: String, val loginUrl: String, val token: String, val startedAt: Long)

data class Credentials(val server: String, val loginName: String, val appPassword: String)

/** Nextcloud Login Flow v2: https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow */
class LoginFlow(private val client: OkHttpClient, private val clock: () -> Long = System::currentTimeMillis) {

    suspend fun start(address: String): PendingLogin {
        val server = resolve(address)
        val started = send(
            Request.Builder().url("$server/index.php/login/v2").post(FormBody.Builder().build()).build(),
            client.newBuilder().followRedirects(false).build(),
        )
        val response = if (started.code == 200) decode<StartResponse>(started.body) else null
        val login = response?.login?.toHttpUrlOrNull()
            ?: throw LoginException(LoginException.Reason.NOT_NEXTCLOUD)
        // A server behind a badly configured proxy can hand out http links for an https site.
        val loginUrl = if (server.startsWith("https:") && !login.isHttps) {
            login.newBuilder().scheme("https").apply { if (login.port == 80) port(443) }.build()
        } else {
            login
        }
        return PendingLogin(server, loginUrl.toString(), response.poll.token, clock())
    }

    /** Waits until the user approves the sign-in. Connection problems are retried until it expires. */
    suspend fun await(pending: PendingLogin): Credentials {
        // The address that answered start() is polled, not the server's idea of its own address.
        val request = Request.Builder()
            .url("${pending.server}/index.php/login/v2/poll")
            .post(FormBody.Builder().add("token", pending.token).build())
            .build()
        val pollClient = client.newBuilder().followRedirects(false).build()
        while (clock() - pending.startedAt < LIFETIME_MS) {
            val poll = try {
                send(request, pollClient)
            } catch (_: LoginException) {
                null
            }
            if (poll?.code == 200) {
                val r = decode<PollResponse>(poll.body) ?: throw LoginException(LoginException.Reason.NOT_NEXTCLOUD)
                return Credentials(pending.server, r.loginName, r.appPassword)
            }
            delay(POLL_MS)
        }
        throw LoginException(LoginException.Reason.EXPIRED)
    }

    /** Checks that [address] is a Nextcloud server and follows redirects to its real base URL. */
    private suspend fun resolve(address: String): String {
        val request = Request.Builder().url("$address/status.php").build()
        val status = send(request, client)
        if (address.startsWith("https:") && !status.url.isHttps) {
            throw LoginException(LoginException.Reason.INSECURE_REDIRECT)
        }
        val installed = status.code == 200 && decode<StatusResponse>(status.body)?.installed == true
        if (!installed) throw LoginException(LoginException.Reason.NOT_NEXTCLOUD)
        return status.url.baseUrl()
    }

    private suspend fun send(request: Request, client: OkHttpClient): HttpResult = try {
        client.fetch(request)
    } catch (e: SSLException) {
        throw LoginException(LoginException.Reason.CERTIFICATE, e)
    } catch (e: IOException) {
        throw LoginException(LoginException.Reason.UNREACHABLE, e)
    }

    private inline fun <reified T> decode(body: String): T? = try {
        AppJson.decodeFromString<T>(body)
    } catch (_: IllegalArgumentException) {
        null
    }

    @Serializable
    private class StatusResponse(val installed: Boolean = false)

    @Serializable
    private class StartResponse(val poll: Poll, val login: String)

    @Serializable
    private class Poll(val token: String)

    @Serializable
    private class PollResponse(val loginName: String, val appPassword: String)

    companion object {
        /** Nextcloud forgets a sign-in after 20 minutes. */
        const val LIFETIME_MS = 20 * 60_000L
        private const val POLL_MS = 2_000L
    }
}
