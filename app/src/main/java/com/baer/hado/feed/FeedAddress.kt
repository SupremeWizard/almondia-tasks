package com.baer.hado.feed

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object FeedAddress {
    /** Money opens its form for a new check on this page, also after a sign-in. */
    const val ADD_CHECK = "/?check=new"

    /** The same form, opened on its step for a picture of the check. Money reads the picture; this app never sees it. */
    const val CHECK_PHOTO = "/?check=photo"

    /** A page of the web app at the saved [address]. [path] is fixed or a checked id, never text from a feed. */
    fun page(address: String, path: String): String = address.trimEnd('/') + path

    /** "money.example.com/" as "https://money.example.com"; null when it is not an https address. */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val url = (if (text.contains("://")) text else "https://$text").toHttpUrlOrNull() ?: return null
        // The token goes with every request, so never over plain http.
        if (!url.isHttps || !url.host.contains('.') || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        return "https://${url.host}" + if (url.port == 443) "" else ":${url.port}"
    }

    /** The address next to [serverUrl]: https://home.example.com gives https://people.example.com. */
    fun sibling(serverUrl: String?, name: String): String? {
        val host = serverUrl?.toHttpUrlOrNull()?.takeIf { it.isHttps }?.host ?: return null
        if (host.contains(':') || host.all { it.isDigit() || it == '.' }) return null
        val parts = host.split('.')
        return if (parts.size < 3) null else "https://$name." + parts.drop(1).joinToString(".")
    }
}
