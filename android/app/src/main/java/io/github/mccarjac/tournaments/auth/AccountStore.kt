package io.github.mccarjac.tournaments.auth

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.mccarjac.tournaments.api.AppJson
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class Account(val server: String, val loginName: String, val sealedPassword: String) {
    /** Stable across signing in again, so the offline copy is kept. Safe as a directory name. */
    val id: String by lazy {
        MessageDigest.getInstance("SHA-256").digest("$server\n$loginName".toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }
    }
    val host: String get() = server.substringAfter("://")
}

@Serializable
data class Accounts(val all: List<Account> = emptyList(), val activeId: String? = null) {
    val active: Account? get() = all.find { it.id == activeId } ?: all.firstOrNull()
}

class AccountStore(private val prefs: SharedPreferences, private val secrets: SecretBox) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<Accounts> = _state.asStateFlow()

    /** Adds the account, or replaces its password, and makes it active. */
    fun add(credentials: Credentials): Account {
        val account = Account(credentials.server, credentials.loginName, secrets.seal(credentials.appPassword))
        val current = _state.value.all
        val all = if (current.any { it.id == account.id }) {
            current.map { if (it.id == account.id) account else it }
        } else {
            current + account
        }
        save(Accounts(all, account.id))
        return account
    }

    fun activate(id: String) = save(_state.value.copy(activeId = id))

    fun remove(id: String) {
        val all = _state.value.all.filter { it.id != id }
        save(Accounts(all, _state.value.activeId.takeIf { it != id } ?: all.firstOrNull()?.id))
    }

    fun password(account: Account): String? = secrets.open(account.sealedPassword)

    private fun save(accounts: Accounts) {
        prefs.edit { putString(KEY, AppJson.encodeToString(accounts)) }
        _state.value = accounts
    }

    private fun load(): Accounts = try {
        prefs.getString(KEY, null)?.let { AppJson.decodeFromString<Accounts>(it) } ?: Accounts()
    } catch (_: IllegalArgumentException) {
        Accounts()
    }

    private companion object {
        const val KEY = "accounts"
    }
}
