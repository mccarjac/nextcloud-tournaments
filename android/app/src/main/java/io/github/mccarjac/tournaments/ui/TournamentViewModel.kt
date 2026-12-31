package io.github.mccarjac.tournaments.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.TournamentDetail
import io.github.mccarjac.tournaments.api.TournamentsApi
import io.github.mccarjac.tournaments.data.TournamentRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** One open tournament, shared by its pane and the full-screen steps on top of it. */
class TournamentViewModel(
    val repository: TournamentRepository,
    val id: Long,
    private val messages: SendChannel<UiText>,
) : ViewModel() {
    val detail = repository.tournament(id)
    val connection = repository.connection

    /** A change is being saved. */
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    /** Why the last refresh failed. */
    private val _error = MutableStateFlow<UiText?>(null)
    val error = _error.asStateFlow()

    /** The tournament was deleted or is no longer shared. */
    private val _gone = Channel<Unit>(Channel.CONFLATED)
    val gone = _gone.receiveAsFlow()

    private val cacheRead = viewModelScope.launch { repository.loadCached(id) }

    suspend fun refresh() {
        cacheRead.join()
        try {
            repository.refresh(id)
            _error.value = null
        } catch (e: ApiException.NotFound) {
            messages.send(e.toUiText())
            _gone.send(Unit)
        } catch (e: ApiException) {
            _error.value = e.toUiText()
        }
    }

    fun pull() {
        viewModelScope.launch {
            _refreshing.value = true
            refresh()
            _refreshing.value = false
        }
    }

    fun report(e: ApiException) {
        messages.trySend(e.toUiText())
    }

    /** Runs one change at a time; further taps are ignored until it is done. */
    fun change(
        onError: (ApiException) -> Unit = ::report,
        onDone: () -> Unit = {},
        call: suspend (TournamentsApi) -> TournamentDetail,
    ) = run(onError, onDone) { repository.change(call) }

    fun delete() = run(::report, {
        messages.trySend(UiText.Res(R.string.deleted))
        _gone.trySend(Unit)
    }) { repository.delete(id) }

    private fun run(onError: (ApiException) -> Unit, onDone: () -> Unit, block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
                onDone()
            } catch (e: ApiException) {
                onError(e)
            } finally {
                _busy.value = false
            }
        }
    }
}
