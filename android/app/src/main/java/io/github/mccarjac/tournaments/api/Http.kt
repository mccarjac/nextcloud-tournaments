package io.github.mccarjac.tournaments.api

import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** A response read to the end. [url] is the final one if redirects were followed. */
class HttpResult(val code: Int, val body: String, val url: HttpUrl)

/** Sends the request without blocking; cancelling the coroutine closes the connection. */
suspend fun OkHttpClient.fetch(request: Request): HttpResult = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            val result = try {
                response.use { HttpResult(it.code, it.body.string(), it.request.url) }
            } catch (e: IOException) {
                return continuation.resumeWithException(e)
            }
            continuation.resume(result)
        }
    })
}
