package io.github.mccarjac.tournaments

import android.app.Application
import io.github.mccarjac.tournaments.auth.AccountStore
import io.github.mccarjac.tournaments.auth.KeystoreSecretBox
import java.io.File

class TournamentsApp : Application() {
    val graph by lazy {
        AppGraph(
            AccountStore(getSharedPreferences("accounts", MODE_PRIVATE), KeystoreSecretBox()),
            File(filesDir, "tournaments"),
        )
    }
}
