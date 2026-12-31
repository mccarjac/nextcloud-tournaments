package io.github.mccarjac.tournaments.ui

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.mccarjac.tournaments.AppGraph
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.AppJson
import io.github.mccarjac.tournaments.auth.LoginException
import io.github.mccarjac.tournaments.auth.LoginException.Reason
import io.github.mccarjac.tournaments.auth.PendingLogin
import io.github.mccarjac.tournaments.auth.normaliseServerAddress
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class SignInState(
    val connecting: Boolean = false,
    /** Set while the browser is open. */
    val waiting: PendingLogin? = null,
    val error: UiText? = null,
    /** An http:// address the user has to confirm. */
    val insecure: String? = null,
)

class SignInViewModel(private val graph: AppGraph, private val saved: SavedStateHandle) : ViewModel() {
    private val _state = MutableStateFlow(SignInState())
    val state = _state.asStateFlow()

    private val _open = Channel<String>(Channel.CONFLATED)
    val openInBrowser = _open.receiveAsFlow()

    private val _done = Channel<Unit>(Channel.CONFLATED)
    val done = _done.receiveAsFlow()

    private var job: Job? = null

    init {
        // Android may have ended the process while the browser was in front.
        saved.get<String>(PENDING)?.let { await(AppJson.decodeFromString(it)) }
    }

    fun connect(input: String) {
        val address = normaliseServerAddress(input)
        when {
            address == null -> _state.value = SignInState(error = UiText.Res(R.string.sign_in_bad_address))
            address.startsWith("http:") -> _state.value = SignInState(insecure = address)
            else -> start(address)
        }
    }

    fun dismissInsecure() {
        _state.value = SignInState()
    }

    fun startInsecure(address: String) = start(address)

    fun reopen() {
        _state.value.waiting?.let { _open.trySend(it.loginUrl) }
    }

    fun cancel() {
        job?.cancel()
        saved.remove<String>(PENDING)
        _state.value = SignInState()
    }

    private fun start(address: String) {
        _state.value = SignInState(connecting = true)
        job?.cancel()
        job = viewModelScope.launch {
            try {
                val pending = graph.loginFlow.start(address)
                saved[PENDING] = AppJson.encodeToString(pending)
                _open.send(pending.loginUrl)
                await(pending)
            } catch (e: LoginException) {
                _state.value = SignInState(error = e.toUiText())
            }
        }
    }

    private fun await(pending: PendingLogin) {
        _state.value = SignInState(waiting = pending)
        job = viewModelScope.launch {
            try {
                graph.accounts.add(graph.loginFlow.await(pending))
                _state.value = SignInState()
                _done.send(Unit)
            } catch (e: LoginException) {
                _state.value = SignInState(error = e.toUiText())
            } finally {
                saved.remove<String>(PENDING)
            }
        }
    }

    private fun LoginException.toUiText() = UiText.Res(
        when (reason) {
            Reason.UNREACHABLE -> R.string.sign_in_unreachable
            Reason.CERTIFICATE -> R.string.sign_in_certificate
            Reason.NOT_NEXTCLOUD -> R.string.sign_in_not_nextcloud
            Reason.INSECURE_REDIRECT -> R.string.sign_in_insecure_redirect
            Reason.EXPIRED -> R.string.sign_in_expired
        },
    )

    private companion object {
        const val PENDING = "pending"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInScreen(graph: AppGraph, initialAddress: String, onBack: (() -> Unit)?, onSignedIn: () -> Unit) {
    val model = viewModel<SignInViewModel>(
        factory = viewModelFactory { initializer { SignInViewModel(graph, createSavedStateHandle()) } },
    )
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var address by rememberSaveable { mutableStateOf(initialAddress) }
    var noBrowser by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(model) { model.openInBrowser.collect { noBrowser = !context.openInBrowser(it) } }
    LaunchedEffect(model) { model.done.collect { onSignedIn() } }

    Scaffold(
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = { Text(stringResource(R.string.add_account)) },
                    navigationIcon = {
                        IconAction(R.drawable.ic_back, R.string.back) { model.cancel(); onBack() }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).imePadding().fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).widthIn(max = 440.dp).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_trophy), null, Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                val waiting = state.waiting
                if (waiting != null) {
                    CircularProgressIndicator()
                    Text(
                        stringResource(R.string.sign_in_waiting, waiting.server.substringAfter("://")),
                        textAlign = TextAlign.Center,
                    )
                    if (noBrowser) ErrorText(UiText.Res(R.string.sign_in_no_browser))
                    OutlinedButton(model::reopen) { Text(stringResource(R.string.sign_in_reopen)) }
                    TextButton(model::cancel) { Text(stringResource(R.string.cancel)) }
                } else {
                    Text(
                        stringResource(R.string.sign_in_intro),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedTextField(
                        address,
                        { address = it },
                        Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.server_address)) },
                        placeholder = { Text("cloud.example.com") },
                        singleLine = true,
                        enabled = !state.connecting,
                        isError = state.error != null,
                        supportingText = state.error?.let { { Text(it.resolve()) } },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(onGo = { model.connect(address) }),
                    )
                    Button(
                        { model.connect(address) },
                        Modifier.fillMaxWidth(),
                        enabled = address.isNotBlank() && !state.connecting,
                    ) {
                        Text(stringResource(if (state.connecting) R.string.connecting else R.string.sign_in))
                    }
                }
            }
        }
    }

    state.insecure?.let {
        ConfirmDialog(
            title = stringResource(R.string.insecure_title),
            text = stringResource(R.string.insecure_text, it),
            confirm = stringResource(R.string.insecure_confirm),
            onDismiss = model::dismissInsecure,
            onConfirm = { model.startInsecure(it) },
        )
    }
}

private fun Context.openInBrowser(url: String): Boolean = try {
    CustomTabsIntent.Builder().build().launchUrl(this, url.toUri())
    true
} catch (_: ActivityNotFoundException) {
    false
}
