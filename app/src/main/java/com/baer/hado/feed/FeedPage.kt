package com.baer.hado.feed

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A page of the People or Money web app, shown in a window of this app: the phone's browser draws it as a
 * custom tab on top of this app, so the sign-in is the browser's own and Back returns to where the tap came
 * from. The app itself never reads the page.
 */
object FeedPage {
    /** Asks the browser for a custom tab. The value is an empty binder; its presence is what counts. */
    const val EXTRA_SESSION = "android.support.customtabs.extra.SESSION"

    /** The service a browser declares when it can show custom tabs. */
    const val TAB_SERVICE = "android.support.customtabs.action.CustomTabsService"

    /** 1 shows the page's title above its address. */
    const val EXTRA_TITLE_VISIBILITY = "android.support.customtabs.extra.TITLE_VISIBILITY"

    /** 2 leaves the share button out. */
    const val EXTRA_SHARE_STATE = "androidx.browser.customtabs.extra.SHARE_STATE"

    /**
     * True when [url] is a page of one of the [savedAddresses]: https, and the same host and port as an
     * address the person saved for a widget. Anything else is not opened.
     */
    fun allowed(url: String?, savedAddresses: List<String?>): Boolean {
        val page = url?.toHttpUrlOrNull() ?: return false
        if (!page.isHttps || page.username.isNotEmpty() || page.password.isNotEmpty()) return false
        return savedAddresses.any { saved ->
            val home = saved?.let(FeedAddress::normalize)?.toHttpUrlOrNull()
            home != null && home.host == page.host && home.port == page.port
        }
    }
}
