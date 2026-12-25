package com.baer.hado.feed

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.baer.hado.data.local.TokenManager

/** The Almond5 web apps with a widget of their own. [host] is the first part of the app's address. */
enum class FeedKind(val host: String) { PEOPLE("people"), MONEY("money") }

enum class FeedStatus {
    OK,
    /** No address or token yet. */
    NOT_SET_UP,
    /** No answer: away from home without the VPN, or the app is down. */
    UNREACHABLE,
    /** The app refused the token. */
    BAD_TOKEN,
    /** The address answers, but not with a widget feed. */
    NO_FEED
}

/**
 * Address, token and last answer of each feed, encrypted on the phone and left out of backups. The answer
 * holds names and balances, so it lives here and not in the widgets' own (plain) state.
 */
class FeedStore(private val context: Context) {
    private val prefs = open(context)

    fun address(kind: FeedKind): String = prefs.getString(kind.key("address"), null) ?: defaultAddress(kind)
    fun hasToken(kind: FeedKind): Boolean = !token(kind).isNullOrEmpty()
    internal fun token(kind: FeedKind): String? = prefs.getString(kind.key("token"), null)
    fun isSetUp(kind: FeedKind): Boolean = FeedAddress.normalize(address(kind)) != null && hasToken(kind)

    /** A null [token] keeps the saved one. A new address drops the old answer. */
    fun save(kind: FeedKind, address: String, token: String?) = synchronized(LOCK) {
        val changed = address != address(kind)
        prefs.edit().apply {
            putString(kind.key("address"), address)
            if (token != null) putString(kind.key("token"), token)
            if (changed || token != null) remove(kind.key("json")).remove(kind.key("status")).remove(kind.key("at"))
        }.apply()
    }

    fun disconnect(kind: FeedKind) = synchronized(LOCK) {
        prefs.edit().apply { listOf("token", "json", "status", "at").forEach { remove(kind.key(it)) } }.apply()
    }

    /** The last answer; never one from a feed that is no longer set up. */
    fun json(kind: FeedKind): String? = if (isSetUp(kind)) prefs.getString(kind.key("json"), null) else null
    fun fetchedAt(kind: FeedKind): Long = prefs.getLong(kind.key("at"), 0L)
    fun status(kind: FeedKind): FeedStatus {
        if (!isSetUp(kind)) return FeedStatus.NOT_SET_UP
        val saved = prefs.getString(kind.key("status"), null)
        return FeedStatus.entries.firstOrNull { it.name == saved } ?: FeedStatus.OK
    }

    /**
     * Saves what a read with [address] and [token] brought, unless either was changed or removed meanwhile:
     * a late answer must not bring back names or balances after the token is removed.
     */
    internal fun saveRead(kind: FeedKind, address: String, token: String, answer: FeedClient.Answer): Boolean =
        synchronized(LOCK) {
            if (FeedAddress.normalize(address(kind)) != address || token(kind) != token) return false
            if (answer.json != null) saveAnswer(kind, answer.json) else saveFailure(kind, answer.status)
            true
        }

    fun saveAnswer(kind: FeedKind, json: String, at: Long = System.currentTimeMillis()) {
        prefs.edit().putString(kind.key("json"), json).putLong(kind.key("at"), at)
            .putString(kind.key("status"), FeedStatus.OK.name).apply()
    }

    /** Keeps the last answer, so the widget still shows it with its time. A refused token clears it. */
    fun saveFailure(kind: FeedKind, status: FeedStatus) {
        prefs.edit().apply {
            putString(kind.key("status"), status.name)
            if (status == FeedStatus.BAD_TOKEN) remove(kind.key("json")).remove(kind.key("at"))
        }.apply()
    }

    var hideAmounts: Boolean
        get() = prefs.getBoolean("hide_amounts", false)
        set(value) = prefs.edit().putBoolean("hide_amounts", value).apply()

    private fun defaultAddress(kind: FeedKind): String =
        FeedAddress.sibling(TokenManager(context).accounts.firstNotNullOfOrNull { it.serverUrl }, kind.host).orEmpty()

    private fun FeedKind.key(name: String) = "${host}_$name"

    companion object {
        const val PREFS_NAME = "almond5_feeds"
        private val LOCK = Any()

        @Volatile
        private var opened: SharedPreferences? = null

        private fun open(context: Context): SharedPreferences = opened ?: synchronized(this) {
            opened ?: EncryptedSharedPreferences.create(
                context.applicationContext,
                PREFS_NAME,
                MasterKey.Builder(context.applicationContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            ).also { opened = it }
        }
    }
}
