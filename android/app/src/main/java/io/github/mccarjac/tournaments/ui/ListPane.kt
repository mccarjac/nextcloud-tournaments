package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.Permission
import io.github.mccarjac.tournaments.api.TournamentOptions
import io.github.mccarjac.tournaments.api.TournamentSummary
import io.github.mccarjac.tournaments.auth.AccountStore
import io.github.mccarjac.tournaments.data.Connection
import io.github.mccarjac.tournaments.data.TournamentRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** How often visible data is fetched again, as in the web app. */
const val POLL_MS = 20_000L

class ListViewModel(val repository: TournamentRepository) : ViewModel() {
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()

    /** Why the last refresh failed. */
    private val _error = MutableStateFlow<UiText?>(null)
    val error = _error.asStateFlow()

    private val cacheRead = viewModelScope.launch { repository.loadCachedList() }

    suspend fun refresh() {
        cacheRead.join()
        try {
            repository.refreshList()
            _error.value = null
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

    fun create(
        name: String,
        description: String,
        format: String,
        options: TournamentOptions,
        onError: (UiText) -> Unit,
        onCreated: (Long) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val detail = repository.change { it.create(name, description, format, options) }
                onCreated(detail.tournament.id)
            } catch (e: ApiException) {
                onError(e.toUiText())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListPane(
    model: ListViewModel,
    accounts: AccountStore,
    selectedId: Long?,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onSupport: () -> Unit,
    onAddAccount: () -> Unit,
    onSignInAgain: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val list by model.repository.list.collectAsStateWithLifecycle()
    val connection by model.repository.connection.collectAsStateWithLifecycle()
    val refreshing by model.refreshing.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                model.refresh()
                delay(POLL_MS)
            }
        }
    }

    Scaffold(
        modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tournaments)) },
                actions = {
                    IconAction(R.drawable.ic_heart, R.string.support, onClick = onSupport)
                    AccountMenu(accounts, onAddAccount, onSignOut)
                },
            )
        },
        floatingActionButton = {
            if (connection == Connection.ONLINE && list != null) {
                ExtendedFloatingActionButton(
                    text = { Text(stringResource(R.string.new_tournament)) },
                    // The button hides its text from screen readers and relies on the icon.
                    icon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.new_tournament)) },
                    onClick = onCreate,
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            ConnectionBanner(connection, list?.at, onSignInAgain)
            PullToRefreshBox(refreshing || (list == null && error == null), model::pull, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    val items = list?.value
                    when {
                        items == null -> error?.let {
                            item {
                                EmptyState(stringResource(R.string.list_failed), it.resolve(), Modifier.fillParentMaxSize()) {
                                    Button(model::pull) { Text(stringResource(R.string.try_again)) }
                                }
                            }
                        }
                        items.isEmpty() -> item {
                            EmptyState(
                                stringResource(R.string.list_empty),
                                stringResource(R.string.list_empty_text),
                                Modifier.fillParentMaxSize(),
                            )
                        }
                        else -> {
                            // Online failures have no banner of their own.
                            if (error != null && connection == Connection.ONLINE) {
                                item { ErrorText(error, Modifier.padding(16.dp)) }
                            }
                            val (mine, shared) = items.partition { it.permission == Permission.OWNER }
                            section(R.string.mine, mine, selectedId, onOpen)
                            section(R.string.shared_with_me, shared, selectedId, onOpen)
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.section(
    title: Int,
    items: List<TournamentSummary>,
    selectedId: Long?,
    onOpen: (Long) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "title-$title") {
        Text(
            stringResource(title),
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    items(items.sortedByDescending { it.updatedAt }, key = { it.id }) { item ->
        val isSelected = item.id == selectedId
        ListItem(
            supportingContent = {
                val format = stringResource(formatLabel(item.format))
                Text(if (item.permission == Permission.OWNER) format else "$format · ${item.ownerName}")
            },
            trailingContent = { StatusChip(item.status) },
            colors = ListItemDefaults.colors(
                containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            ),
            modifier = Modifier.semantics { selected = isSelected }.clickable { onOpen(item.id) },
        ) { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun AccountMenu(store: AccountStore, onAddAccount: () -> Unit, onSignOut: () -> Unit) {
    val accounts by store.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val active = accounts.active ?: return
    Box {
        IconAction(R.drawable.ic_account, R.string.accounts) { open = true }
        DropdownMenu(open, { open = false }) {
            accounts.all.forEach { account ->
                val isActive = account.id == active.id
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(account.loginName)
                            Text(account.host, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    trailingIcon = {
                        if (isActive) Icon(painterResource(R.drawable.ic_check), stringResource(R.string.active_account))
                    },
                    onClick = {
                        open = false
                        store.activate(account.id)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.add_account)) },
                onClick = { open = false; onAddAccount() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sign_out)) },
                onClick = { open = false; confirm = true },
            )
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = stringResource(R.string.sign_out_title),
            text = stringResource(R.string.sign_out_text, active.loginName, active.host),
            confirm = stringResource(R.string.sign_out),
            onDismiss = { confirm = false },
            onConfirm = onSignOut,
        )
    }
}
