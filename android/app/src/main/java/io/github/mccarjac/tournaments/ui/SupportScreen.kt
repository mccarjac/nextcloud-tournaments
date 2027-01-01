package io.github.mccarjac.tournaments.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mccarjac.tournaments.R

private class SupportLink(val name: String, val detail: String, val url: String)

/** Keep in step with README.md and src/supportLinks.js. */
private val SUPPORT_LINKS = listOf(
    SupportLink("Patreon", "MugatuCreations", "https://www.patreon.com/cw/MugatuCreations"),
    SupportLink("Buy Me a Coffee", "mugatucreations", "https://buymeacoffee.com/mugatucreations"),
    SupportLink("PayPal", "@mccarjac", "https://paypal.me/mccarjac"),
    SupportLink("Venmo", "@mccarjac", "https://venmo.com/mccarjac"),
    SupportLink("Cash App", "\$mccarjac", "https://cash.app/\$mccarjac"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(onNoBrowser: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.support)) },
                navigationIcon = { IconAction(R.drawable.ic_back, R.string.back, onClick = onClose) },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Text(
                    stringResource(R.string.support_text),
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(SUPPORT_LINKS) { link ->
                ListItem(
                    supportingContent = { Text(link.detail) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_open_in_new), null) },
                    modifier = Modifier.clickable { if (!context.openInBrowser(link.url)) onNoBrowser() },
                ) { Text(link.name) }
            }
        }
    }
}
