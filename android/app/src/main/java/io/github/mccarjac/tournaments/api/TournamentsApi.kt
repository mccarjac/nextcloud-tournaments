package io.github.mccarjac.tournaments.api

import java.io.IOException
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

val AppJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
}

/** Client for the OCS API in lib/Controller/ApiController.php. Calls throw [ApiException]. */
class TournamentsApi(
    client: OkHttpClient,
    private val server: String,
    loginName: String,
    appPassword: String,
) {
    // Redirects are not followed, so credentials only ever go to the address the user signed in to.
    private val client = client.newBuilder().followRedirects(false).build()
    private val authorization = Credentials.basic(loginName, appPassword, Charsets.UTF_8)

    suspend fun list(): List<TournamentSummary> =
        call("GET", "tournaments", decoder = ListSerializer(TournamentSummary.serializer()))

    suspend fun get(id: Long) = detail("GET", "tournaments/$id")

    suspend fun create(name: String, description: String, format: String, options: TournamentOptions) =
        detail("POST", "tournaments", fields(name, description, format, options))

    /** [format] and [options] may only be sent while the tournament is a draft. */
    suspend fun update(
        id: Long,
        name: String,
        description: String,
        format: String? = null,
        options: TournamentOptions? = null,
    ) = detail("PUT", "tournaments/$id", fields(name, description, format, options))

    suspend fun delete(id: Long) {
        request("DELETE", "tournaments/$id")
    }

    suspend fun start(id: Long) = detail("POST", "tournaments/$id/start")

    suspend fun reset(id: Long) = detail("POST", "tournaments/$id/reset")

    suspend fun addParticipant(id: Long, entry: DirectoryEntry) =
        detail("POST", "tournaments/$id/participants", buildJsonObject {
            put("kind", entry.kind)
            put("ref", entry.ref)
        })

    suspend fun addGuest(id: Long, name: String, members: List<String>) =
        detail("POST", "tournaments/$id/participants", buildJsonObject {
            put("kind", Kind.GUEST)
            put("displayName", name)
            putJsonArray("members") { members.forEach { add(it) } }
        })

    /** [members] can only be changed for guests. */
    suspend fun updateParticipant(id: Long, participantId: Long, name: String, members: List<String>?) =
        detail("PUT", "tournaments/$id/participants/$participantId", buildJsonObject {
            put("displayName", name)
            if (members != null) putJsonArray("members") { members.forEach { add(it) } }
        })

    suspend fun removeParticipant(id: Long, participantId: Long) =
        detail("DELETE", "tournaments/$id/participants/$participantId")

    suspend fun reorder(id: Long, order: List<Long>) =
        detail("PUT", "tournaments/$id/seeding", buildJsonObject {
            putJsonArray("order") { order.forEach { add(it) } }
        })

    suspend fun shuffle(id: Long) = detail("POST", "tournaments/$id/shuffle")

    /** Null scores clear the result. */
    suspend fun report(id: Long, matchId: Long, scoreA: Int?, scoreB: Int?, force: Boolean) =
        detail("PUT", "tournaments/$id/matches/$matchId", buildJsonObject {
            put("scoreA", scoreA)
            put("scoreB", scoreB)
            put("force", force)
        })

    /** Sharing again with the same user or group changes the permission. */
    suspend fun addShare(id: Long, type: String, with: String, permission: String) =
        detail("POST", "tournaments/$id/shares", buildJsonObject {
            put("type", type)
            put("with", with)
            put("permission", permission)
        })

    suspend fun removeShare(id: Long, shareId: Long) = detail("DELETE", "tournaments/$id/shares/$shareId")

    suspend fun setPublicLink(id: Long, enabled: Boolean) =
        detail(if (enabled) "POST" else "DELETE", "tournaments/$id/public-link")

    suspend fun search(query: String, teams: Boolean): List<DirectoryEntry> = call(
        "GET", "search",
        query = mapOf("q" to query, "teams" to if (teams) "1" else "0"),
        decoder = ListSerializer(DirectoryEntry.serializer()),
    )

    /** Deletes the app password this client signs in with. */
    suspend fun revokeAppPassword() {
        execute("DELETE", "$server/ocs/v2.php/core/apppassword".toHttpUrl(), null)
    }

    private fun fields(name: String, description: String, format: String?, options: TournamentOptions?) =
        buildJsonObject {
            put("name", name)
            put("description", description)
            // "type", because OCS reserves "format".
            if (format != null) put("type", format)
            if (options != null) put("options", AppJson.encodeToJsonElement(options))
        }

    private suspend fun detail(method: String, path: String, body: JsonObject? = null): TournamentDetail =
        call(method, path, body, decoder = TournamentDetail.serializer())

    private suspend fun <T> call(
        method: String,
        path: String,
        body: JsonObject? = null,
        query: Map<String, String> = emptyMap(),
        decoder: DeserializationStrategy<T>,
    ): T {
        val data = request(method, path, body, query)
        return try {
            AppJson.decodeFromJsonElement(decoder, data)
        } catch (_: IllegalArgumentException) {
            throw ApiException.Server(200, null)
        }
    }

    private suspend fun request(
        method: String,
        path: String,
        body: JsonObject? = null,
        query: Map<String, String> = emptyMap(),
    ): JsonElement {
        val url = "$server/ocs/v2.php/apps/tournaments/api/v1/$path".toHttpUrl().newBuilder()
        query.forEach { (k, v) -> url.addQueryParameter(k, v) }
        return execute(method, url.build(), body)
    }

    /** Sends the request and unwraps `ocs.data`. */
    private suspend fun execute(method: String, url: HttpUrl, body: JsonObject?): JsonElement {
        val needsBody = method == "POST" || method == "PUT"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", authorization)
            .header("OCS-APIRequest", "true")
            .header("Accept", "application/json")
            .method(method, if (needsBody) (body ?: JsonObject(emptyMap())).toString().toRequestBody(JSON) else null)
            .build()
        val response = try {
            client.fetch(request)
        } catch (e: IOException) {
            throw ApiException.Network(e)
        }
        val code = response.code
        val ocs = try {
            (AppJson.parseToJsonElement(response.body) as? JsonObject)?.get("ocs") as? JsonObject
        } catch (_: SerializationException) {
            null
        }
        val data = ocs?.get("data") ?: JsonNull
        if (code in 200..299 && ocs != null) return data

        val message = ((data as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
        val ocsCode = ((ocs?.get("meta") as? JsonObject)?.get("statuscode") as? JsonPrimitive)?.intOrNull
        throw when {
            code == 401 -> ApiException.Unauthorized()
            code == 404 && ocsCode == OCS_UNKNOWN_ROUTE -> ApiException.AppMissing()
            code == 404 && ocs != null -> ApiException.NotFound(message)
            code == 409 -> ApiException.Conflict(message, matchIds(data))
            else -> ApiException.Server(code, message)
        }
    }

    private fun matchIds(data: JsonElement): List<Long> = try {
        AppJson.decodeFromJsonElement((data as JsonObject).getValue("matchIds").jsonArray)
    } catch (_: RuntimeException) {
        emptyList()
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()

        /** What Nextcloud answers when no enabled app serves the route. */
        const val OCS_UNKNOWN_ROUTE = 998
    }
}
