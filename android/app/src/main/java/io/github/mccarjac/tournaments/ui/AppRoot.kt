package io.github.mccarjac.tournaments.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.mccarjac.tournaments.AppGraph
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.auth.Account
import kotlinx.coroutines.launch

/** Full-screen steps on top of the list and tournament. */
private enum class Overlay { NONE, CREATE, EDIT, ADD_PARTICIPANTS, SHARE, SUPPORT }

@Composable
fun AppRoot(graph: AppGraph, onSignedIn: () -> Unit = {}) {
    val accounts by graph.accounts.state.collectAsStateWithLifecycle()
    // Null: not signing in. Otherwise the address to start with.
    var signIn by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(graph) {
        for (message in graph.messages) {
            snackbar.showSnackbar(
                when (message) {
                    is UiText.Plain -> message.text
                    is UiText.Res -> resources.getString(message.id, *message.args.toTypedArray())
                },
            )
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Box {
            val active = accounts.active
            val address = signIn
            if (active == null || address != null) {
                val back = if (active == null) null else ({ signIn = null })
                SignInScreen(graph, address.orEmpty(), back) {
                    signIn = null
                    onSignedIn()
                }
            } else {
                // A new password means a new repository, so everything below starts afresh.
                key(active) { AccountScreen(graph, active, onSignIn = { signIn = it }) }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding())
        }
    }
}

@Composable
private fun AccountScreen(graph: AppGraph, account: Account, onSignIn: (String) -> Unit) {
    val modelKey = "${account.id}-${account.sealedPassword.hashCode()}"
    val listModel = viewModel<ListViewModel>(
        key = modelKey,
        factory = viewModelFactory { initializer { ListViewModel(graph.repository(account)) } },
    )
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    val signInAgain = { onSignIn(account.server) }

    val detailModel = selected?.let { id ->
        viewModel<TournamentViewModel>(
            key = "$modelKey-$id",
            factory = viewModelFactory {
                initializer { TournamentViewModel(graph.repository(account), id, graph.messages) }
            },
        )
    }
    if (detailModel != null) {
        LaunchedEffect(detailModel) {
            detailModel.gone.collect {
                overlay = Overlay.NONE
                selected = null
            }
        }
    }

    BackHandler(selected != null) { selected = null }
    BackHandler(overlay != Overlay.NONE) { overlay = Overlay.NONE }

    val closeOverlay = { overlay = Overlay.NONE }
    when (overlay) {
        Overlay.CREATE -> CreateScreen(listModel, onClose = closeOverlay, onCreated = { id ->
            selected = id
            overlay = Overlay.NONE
        })
        Overlay.EDIT -> detailModel?.let { EditScreen(it, closeOverlay) }
        Overlay.ADD_PARTICIPANTS -> detailModel?.let { AddParticipantsScreen(it, closeOverlay) }
        Overlay.SHARE -> detailModel?.let { ShareScreen(it, account.server, closeOverlay) }
        Overlay.SUPPORT -> SupportScreen(
            onNoBrowser = { graph.messages.trySend(UiText.Res(R.string.no_browser)) },
            onClose = closeOverlay,
        )
        Overlay.NONE -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val twoPane = maxWidth >= 840.dp
            val list = @Composable { modifier: Modifier ->
                ListPane(
                    model = listModel,
                    accounts = graph.accounts,
                    selectedId = selected.takeIf { twoPane },
                    onOpen = { selected = it },
                    onCreate = { overlay = Overlay.CREATE },
                    onSupport = { overlay = Overlay.SUPPORT },
                    onAddAccount = { onSignIn("") },
                    onSignInAgain = signInAgain,
                    onSignOut = {
                        // Not tied to this screen, which disappears as soon as the account is removed.
                        graph.scope.launch {
                            if (!graph.signOut(account)) {
                                graph.messages.send(UiText.Res(R.string.sign_out_not_revoked))
                            }
                        }
                    },
                    modifier = modifier,
                )
            }
            val detail = @Composable { modifier: Modifier ->
                if (detailModel != null) {
                    key(detailModel) {
                        TournamentPane(
                            model = detailModel,
                            onBack = { selected = null }.takeUnless { twoPane },
                            onEdit = { overlay = Overlay.EDIT },
                            onAddParticipants = { overlay = Overlay.ADD_PARTICIPANTS },
                            onShare = { overlay = Overlay.SHARE },
                            onSignInAgain = signInAgain,
                            modifier = modifier,
                        )
                    }
                }
            }
            when {
                twoPane -> Row {
                    list(Modifier.width(360.dp).fillMaxHeight())
                    VerticalDivider()
                    if (detailModel != null) {
                        detail(Modifier.weight(1f).fillMaxHeight())
                    } else {
                        EmptyState(
                            stringResource(R.string.none_selected),
                            stringResource(R.string.none_selected_text),
                            Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
                detailModel != null -> detail(Modifier.fillMaxSize())
                else -> list(Modifier.fillMaxSize())
            }
        }
    }
}
