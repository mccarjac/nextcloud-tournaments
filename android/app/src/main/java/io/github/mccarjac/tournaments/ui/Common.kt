package io.github.mccarjac.tournaments.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.mccarjac.tournaments.R
import io.github.mccarjac.tournaments.api.ApiException
import io.github.mccarjac.tournaments.api.DirectoryEntry
import io.github.mccarjac.tournaments.api.Format
import io.github.mccarjac.tournaments.api.Kind
import io.github.mccarjac.tournaments.api.Status
import io.github.mccarjac.tournaments.data.Connection
import io.github.mccarjac.tournaments.data.TournamentRepository
import kotlinx.coroutines.delay

/** Text chosen outside a composable. */
sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Plain(val text: String) : UiText
}

@Composable
fun UiText.resolve(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Res -> stringResource(id, *args.toTypedArray())
}

/** What to tell the user; the server's own explanation wins when there is one. */
fun ApiException.toUiText(): UiText = when (this) {
    is ApiException.Network -> UiText.Res(R.string.error_network)
    is ApiException.Unauthorized -> UiText.Res(R.string.error_signed_out)
    is ApiException.AppMissing -> UiText.Res(R.string.error_app_missing)
    is ApiException.NotFound -> UiText.Res(R.string.error_not_found)
    is ApiException.Conflict -> message.orGeneric()
    is ApiException.Server ->
        if (code == 503) UiText.Res(R.string.error_maintenance) else message.orGeneric()
}

private fun String?.orGeneric(): UiText =
    if (isNullOrBlank()) UiText.Res(R.string.error_generic) else UiText.Plain(this)

@StringRes
fun formatLabel(format: String): Int = when (format) {
    Format.DOUBLE -> R.string.format_double
    Format.ROUND_ROBIN -> R.string.format_round_robin
    else -> R.string.format_single
}

@DrawableRes
fun kindIcon(kind: String): Int = when (kind) {
    Kind.USER -> R.drawable.ic_user
    Kind.GROUP -> R.drawable.ic_group
    Kind.TEAM -> R.drawable.ic_team
    else -> R.drawable.ic_guest
}

@StringRes
fun kindLabel(kind: String): Int = when (kind) {
    Kind.USER -> R.string.kind_user
    Kind.GROUP -> R.string.kind_group
    Kind.TEAM -> R.string.kind_team
    else -> R.string.kind_guest
}

@Composable
fun StatusChip(status: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (label, container, content) = when (status) {
        Status.RUNNING -> Triple(R.string.status_running, colors.primary, colors.onPrimary)
        Status.FINISHED -> Triple(R.string.status_finished, colors.tertiaryContainer, colors.onTertiaryContainer)
        else -> Triple(R.string.status_draft, colors.surfaceContainerHighest, colors.onSurfaceVariant)
    }
    Surface(modifier, shape = CircleShape, color = container, contentColor = content) {
        Text(
            stringResource(label),
            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
fun IconAction(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, enabled = enabled) { Icon(painterResource(icon), stringResource(label)) }
}

@Composable
fun EmptyState(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = R.drawable.ic_trophy,
    action: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action()
    }
}

/** Shown above saved data while the server can't be reached or the account needs signing in. */
@Composable
fun ConnectionBanner(connection: Connection, updatedAt: Long?, onSignIn: () -> Unit) {
    if (connection == Connection.ONLINE) return
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_offline), null, Modifier.size(20.dp))
            val state = stringResource(
                if (connection == Connection.OFFLINE) R.string.banner_offline else R.string.banner_signed_out,
            )
            val updated = updatedAt?.let {
                val now = System.currentTimeMillis()
                val ago = if (now - it < DateUtils.MINUTE_IN_MILLIS) {
                    stringResource(R.string.just_now)
                } else {
                    DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS)
                }
                " " + stringResource(R.string.banner_updated, ago)
            }.orEmpty()
            Text(state + updated, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (connection == Connection.SIGNED_OUT) {
                TextButton(onSignIn) { Text(stringResource(R.string.sign_in)) }
            }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                { onDismiss(); onConfirm() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ErrorText(text: UiText?, modifier: Modifier = Modifier) {
    if (text != null) {
        Text(
            text.resolve(),
            modifier,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

class DirectorySearch(val results: List<DirectoryEntry>, val error: UiText?)

/** Looks up users, groups and (optionally) teams shortly after the user stops typing. */
@Composable
fun rememberDirectorySearch(repository: TournamentRepository, query: String, teams: Boolean): DirectorySearch {
    var state by remember { mutableStateOf(DirectorySearch(emptyList(), null)) }
    LaunchedEffect(repository, query, teams) {
        delay(250)
        state = try {
            DirectorySearch(repository.search(query.trim(), teams), null)
        } catch (e: ApiException) {
            DirectorySearch(emptyList(), e.toUiText())
        }
    }
    return state
}

/** False if the device has no browser. */
fun Context.openInBrowser(url: String): Boolean = try {
    CustomTabsIntent.Builder().build().launchUrl(this, url.toUri())
    true
} catch (_: ActivityNotFoundException) {
    false
}
