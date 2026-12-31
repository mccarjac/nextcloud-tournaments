package io.github.mccarjac.tournaments.api

import java.io.IOException

sealed class ApiException(message: String?, cause: Throwable? = null) : Exception(message, cause) {
    /** The server could not be reached. */
    class Network(cause: IOException) : ApiException(cause.message, cause)

    /** The app password was revoked or is wrong. */
    class Unauthorized : ApiException("Unauthorized")

    /** The Tournaments app is not installed or enabled on the server. */
    class AppMissing : ApiException("Tournaments is not installed")

    class NotFound(message: String?) : ApiException(message)

    /** Later results depend on the match being changed; repeat with force to clear them. */
    class Conflict(message: String?, val matchIds: List<Long>) : ApiException(message)

    /** Any other failure. [message] is the server's explanation, if it sent one. */
    class Server(val code: Int, message: String?) : ApiException(message)
}
