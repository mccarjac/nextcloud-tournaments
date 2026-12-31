package io.github.mccarjac.tournaments

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.mccarjac.tournaments.ui.AppRoot
import io.github.mccarjac.tournaments.ui.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as TournamentsApp).graph
        setContent {
            AppTheme { AppRoot(graph, onSignedIn = ::returnFromBrowser) }
        }
    }

    // uiMode changes don't recreate the activity, so the system bar icons are updated here.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    /** Closes the sign-in tab, which sits on top of this activity in the same task. */
    private fun returnFromBrowser() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }
}
