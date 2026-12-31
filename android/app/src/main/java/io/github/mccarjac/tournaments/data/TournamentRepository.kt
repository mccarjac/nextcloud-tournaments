package io.github.mccarjac.tournaments.data

import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.DirectoryEntry
import io.github.mccarjac.tournaments.api.TournamentDetail
import io.github.mccarjac.tournaments.api.TournamentSummary
import io.github.mccarjac.tournaments.api.TournamentsApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

enum class Connection { ONLINE, OFFLINE, SIGNED_OUT }

/** One account's tournaments: the last known copy, kept on disk, plus refreshing and changing them. */
class TournamentRepository(
    /** Null if the stored app password can't be read any more. */
    private val api: TournamentsApi?,
    private val cache: DiskCache,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _connection = MutableStateFlow(if (api == null) Connection.SIGNED_OUT else Connection.ONLINE)
    val connection: StateFlow<Connection> = _connection.asStateFlow()

    private val _list = MutableStateFlow<Fetched<List<TournamentSummary>>?>(null)
    val list: StateFlow<Fetched<List<TournamentSummary>>?> = _list.asStateFlow()

    private val details = ConcurrentHashMap<Long, MutableStateFlow<Fetched<TournamentDetail>?>>()

    // Changes run one at a time. A refresh that overlapped a change is dropped, because it may
    // carry the state from before it.
    private val writing = Mutex()
    private val changes = AtomicInteger()

    private fun flow(id: Long) = details.getOrPut(id) { MutableStateFlow(null) }

    fun tournament(id: Long): StateFlow<Fetched<TournamentDetail>?> = flow(id).asStateFlow()

    suspend fun loadCachedList() = withContext(Dispatchers.IO) {
        cache.read(LIST, listSerializer)?.let { _list.compareAndSet(null, it) }
    }

    suspend fun loadCached(id: Long) = withContext(Dispatchers.IO) {
        cache.read(file(id), detailSerializer)?.let { flow(id).compareAndSet(null, it) }
    }

    suspend fun refreshList() {
        val before = changes.get()
        val fetched = Fetched(contact { it.list() }, clock())
        if (changes.get() != before) return
        storeList(fetched)
        val known = fetched.value.map { file(it.id) }.toSet()
        withContext(Dispatchers.IO) {
            cache.names().filter { it != LIST && it !in known }.forEach(cache::remove)
        }
    }

    /** Throws [ApiException.NotFound] and forgets the tournament if it is gone or no longer shared. */
    suspend fun refresh(id: Long) {
        val before = changes.get()
        val detail = try {
            contact { it.get(id) }
        } catch (e: ApiException.NotFound) {
            forget(id)
            throw e
        }
        if (changes.get() == before) store(detail)
    }

    /** Runs an API call that answers with the changed tournament. */
    suspend fun change(call: suspend (TournamentsApi) -> TournamentDetail): TournamentDetail = writing.withLock {
        changes.incrementAndGet()
        try {
            contact(call).also { store(it) }
        } finally {
            changes.incrementAndGet()
        }
    }

    suspend fun delete(id: Long) = writing.withLock {
        changes.incrementAndGet()
        try {
            contact { it.delete(id) }
            forget(id)
        } finally {
            changes.incrementAndGet()
        }
    }

    suspend fun search(query: String, teams: Boolean): List<DirectoryEntry> = contact { it.search(query, teams) }

    /** Revokes the app password if possible and deletes the offline copy. True if it was revoked. */
    suspend fun signOut(): Boolean {
        withContext(Dispatchers.IO) { cache.close() }
        return try {
            api?.revokeAppPassword()
            api != null
        } catch (e: ApiException) {
            e is ApiException.Unauthorized
        }
    }

    private suspend fun <T> contact(call: suspend (TournamentsApi) -> T): T {
        val api = api ?: throw ApiException.Unauthorized()
        return try {
            call(api).also { _connection.value = Connection.ONLINE }
        } catch (e: ApiException) {
            _connection.value = when (e) {
                is ApiException.Network -> Connection.OFFLINE
                is ApiException.Unauthorized -> Connection.SIGNED_OUT
                else -> Connection.ONLINE
            }
            throw e
        }
    }

    private suspend fun store(detail: TournamentDetail) {
        val id = detail.tournament.id
        val fetched = Fetched(detail, clock())
        flow(id).value = fetched
        withContext(Dispatchers.IO) { cache.write(file(id), fetched, detailSerializer) }

        val list = _list.value ?: return
        val summary = detail.tournament.summary()
        val items = if (list.value.any { it.id == id }) {
            list.value.map { if (it.id == id) summary else it }
        } else {
            list.value + summary
        }
        if (items != list.value) storeList(list.copy(value = items))
    }

    private suspend fun storeList(list: Fetched<List<TournamentSummary>>) {
        _list.value = list
        withContext(Dispatchers.IO) { cache.write(LIST, list, listSerializer) }
    }

    private suspend fun forget(id: Long) {
        flow(id).value = null
        withContext(Dispatchers.IO) { cache.remove(file(id)) }
        _list.value?.let { list -> storeList(list.copy(value = list.value.filter { it.id != id })) }
    }

    private companion object {
        const val LIST = "list"
        val listSerializer = ListSerializer(TournamentSummary.serializer())
        val detailSerializer = TournamentDetail.serializer()

        fun file(id: Long) = "tournament-$id"
    }
}
