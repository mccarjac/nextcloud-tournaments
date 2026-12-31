package io.github.mccarjac.tournaments

import android.os.Build
import io.github.mccarjac.tournaments.api.TournamentsApi
import io.github.mccarjac.tournaments.auth.Account
import io.github.mccarjac.tournaments.auth.AccountStore
import io.github.mccarjac.tournaments.auth.LoginFlow
import io.github.mccarjac.tournaments.data.DiskCache
import io.github.mccarjac.tournaments.data.TournamentRepository
import io.github.mccarjac.tournaments.ui.UiText
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient

/** The app's long-lived objects, wired by hand. */
class AppGraph(val accounts: AccountStore, private val cacheRoot: File) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            // Nextcloud names the app password after the user agent of the sign-in request.
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }
        .build()

    val loginFlow = LoginFlow(client)

    /** For work that must finish even if its screen is closed. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Short notices for the user. */
    val messages = Channel<UiText>(Channel.BUFFERED)

    private val repositories = mutableMapOf<Account, TournamentRepository>()

    @Synchronized
    fun repository(account: Account): TournamentRepository = repositories.getOrPut(account) {
        val api = accounts.password(account)?.let {
            TournamentsApi(client, account.server, account.loginName, it)
        }
        TournamentRepository(api, DiskCache(File(cacheRoot, account.id)))
    }

    /** Signs out and reports whether the app password could be revoked on the server. */
    suspend fun signOut(account: Account): Boolean {
        val repository = repository(account)
        accounts.remove(account.id)
        synchronized(this) { repositories.remove(account) }
        return repository.signOut()
    }

    private companion object {
        val USER_AGENT = "Tournaments for Android (${Build.MODEL.filter { it in ' '..'~' }})"
    }
}
