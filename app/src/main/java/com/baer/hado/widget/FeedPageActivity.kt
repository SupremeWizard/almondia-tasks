package com.baer.hado.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.baer.hado.BuildConfig
import com.baer.hado.R
import com.baer.hado.feed.FeedKind
import com.baer.hado.feed.FeedPage
import com.baer.hado.feed.FeedStore

/**
 * Shows a page of the People or Money web app inside this app. It has no screen of its own: it asks the
 * phone's browser for a custom tab, which opens on top of it in this app's window, and closes itself when
 * the person comes back from the page.
 */
class FeedPageActivity : Activity() {
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        opened = savedInstanceState?.getBoolean(STATE_OPENED) ?: false
    }

    override fun onResume() {
        super.onResume()
        if (opened) {
            // Back from the page.
            finish()
            return
        }
        opened = true
        val url = intent?.dataString
        val store = FeedStore(this)
        if (!FeedPage.allowed(url, FeedKind.entries.map { store.address(it) })) {
            Log.w("HAdo", "Not a page of a saved web app, not opened")
            finish()
            return
        }
        try {
            startActivity(pageIntent(Uri.parse(url)).setPackage(tabBrowser()))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.feed_page_no_browser, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    /**
     * The browser that should draw the page: the phone's default one, or else any that can show a page inside
     * another app. Named outright, because without a name Android hands the address to the web app itself
     * when that is installed on the home screen. Null when no browser offers it; then Android picks.
     */
    private fun tabBrowser(): String? {
        val anyPage = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val default = packageManager.resolveActivity(anyPage, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val able = packageManager.queryIntentServices(Intent(FeedPage.TAB_SERVICE), 0)
            .mapNotNull { it.serviceInfo?.packageName }
        return default?.takeIf { it in able } ?: able.firstOrNull()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_OPENED, opened)
    }

    companion object {
        private const val STATE_OPENED = "opened"

        /** The tap of a widget: one page window at a time, so a new tap replaces the page before it. */
        fun intent(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .setClassName(BuildConfig.APPLICATION_ID, FeedPageActivity::class.java.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        /** What the browser gets: the page, as a custom tab in this app's window. */
        internal fun pageIntent(page: Uri): Intent = Intent(Intent.ACTION_VIEW, page).apply {
            putExtras(Bundle().apply { putBinder(FeedPage.EXTRA_SESSION, null) })
            putExtra(FeedPage.EXTRA_TITLE_VISIBILITY, 1)
            putExtra(FeedPage.EXTRA_SHARE_STATE, 2)
        }
    }
}
