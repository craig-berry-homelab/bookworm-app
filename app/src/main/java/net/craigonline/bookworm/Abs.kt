package net.craigonline.bookworm

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * "Play in Audiobookshelf": like the website's headphones button, but prefers the Audiobookshelf
 * Android app when it's installed. That app has no deep link to a single item, so it opens at its
 * home screen with the title copied for its search; without the app the item opens in the browser.
 */
object Abs {
    const val PACKAGE = "com.audiobookshelf.app"

    fun installed(context: Context): Boolean =
        context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    fun open(context: Context, playUrl: String?, title: String?) {
        val launch = context.packageManager.getLaunchIntentForPackage(PACKAGE)
        if (launch != null) {
            if (!title.isNullOrBlank()) {
                val cm = context.getSystemService(ClipboardManager::class.java)
                cm?.setPrimaryClip(ClipData.newPlainText("Audiobook title", title))
            }
            Toast.makeText(context, "Opening Audiobookshelf — title copied for search", Toast.LENGTH_SHORT).show()
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            return
        }
        if (playUrl.isNullOrBlank()) {
            Toast.makeText(context, "This book isn't linked to Audiobookshelf", Toast.LENGTH_SHORT).show()
            return
        }
        openUrl(context, playUrl)
    }

    fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(context, "No app can open $url", Toast.LENGTH_SHORT).show()
        }
    }
}
