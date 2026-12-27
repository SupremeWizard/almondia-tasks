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

    /** How the People widget shows its feed. A choice that was never made reads as its default. */
    var peopleLook: PeopleLook
        get() = PeopleLook(
            ask = prefs.getBoolean("people_ask", true),
            owe = prefs.getBoolean("people_owe", true),
            reply = prefs.getBoolean("people_reply", true),
            know = prefs.getBoolean("people_know", true),
            privateCount = prefs.getBoolean("people_private", true),
            maxPeople = prefs.getInt("people_max_people", 0),
            maxLines = prefs.getInt("people_max_lines", 0),
            textSize = textSize(prefs.getString("people_text", null)),
            background = prefs.getFloat("people_background", 1f).coerceIn(0f, 1f)
        )
        set(look) = prefs.edit()
            .putBoolean("people_ask", look.ask)
            .putBoolean("people_owe", look.owe)
            .putBoolean("people_reply", look.reply)
            .putBoolean("people_know", look.know)
            .putBoolean("people_private", look.privateCount)
            .putInt("people_max_people", look.maxPeople)
            .putInt("people_max_lines", look.maxLines)
            .putString("people_text", look.textSize.name)
            .putFloat("people_background", look.background)
            .apply()

    /** How the Money widget shows its feed. Part names are Money's own, so an unknown one is skipped. */
    var moneyLook: MoneyLook
        get() = MoneyLook(
            order = parts(prefs.getString("money_order", null)).ifEmpty { MoneyPart.entries },
            off = parts(prefs.getString("money_off", null)).toSet(),
            first = parts(prefs.getString("money_first", null)).firstOrNull(),
            transfers = prefs.getBoolean("money_transfers", true),
            onTheWay = prefs.getBoolean("money_on_the_way", true),
            checks = prefs.getBoolean("money_checks", true),
            coming = prefs.getBoolean("money_coming", true),
            comingDays = prefs.getInt("money_coming_days", 0),
            checkButtons = prefs.getBoolean("money_check_buttons", true),
            textSize = textSize(prefs.getString("money_text", null)),
            background = prefs.getFloat("money_background", 1f).coerceIn(0f, 1f)
        )
        set(look) = prefs.edit()
            .putString("money_order", look.fullOrder.joinToString(",") { it.key })
            .putString("money_off", look.off.joinToString(",") { it.key })
            .putString("money_first", look.first?.key.orEmpty())
            .putBoolean("money_transfers", look.transfers)
            .putBoolean("money_on_the_way", look.onTheWay)
            .putBoolean("money_checks", look.checks)
            .putBoolean("money_coming", look.coming)
            .putInt("money_coming_days", look.comingDays)
            .putBoolean("money_check_buttons", look.checkButtons)
            .putString("money_text", look.textSize.name)
            .putFloat("money_background", look.background)
            .apply()

    private fun textSize(saved: String?): FeedTextSize =
        FeedTextSize.entries.firstOrNull { it.name == saved } ?: FeedTextSize.MEDIUM

    private fun parts(saved: String?): List<MoneyPart> =
        saved.orEmpty().split(',').mapNotNull { key -> MoneyPart.entries.firstOrNull { it.key == key } }.distinct()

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
