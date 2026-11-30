package net.craigonline.bookworm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.divider.MaterialDivider
import kotlinx.coroutines.launch
import net.craigonline.bookworm.databinding.ActivitySettingsBinding
import org.json.JSONObject

/**
 * The app's one settings page: server and account, how the lists are filtered and sorted, and
 * which release watches the calendar shows. Values live in the same "ui" preferences that the
 * quick controls on the main screen use, so the two always agree.
 */
class SettingsActivity : AppCompatActivity() {
    private lateinit var b: ActivitySettingsBinding
    private val prefs by lazy { getSharedPreferences("ui", Context.MODE_PRIVATE) }
    private var watches: List<JSONObject> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        b.toolbar.setNavigationOnClickListener { finish() }
        render()
        lifecycleScope.launch {
            watches = Api.cached("calendar")?.optJSONArray("watches").objects()
            render()
        }
    }

    private fun render() {
        val c = b.content
        c.removeAllViews()

        header("Server")
        item("Server address", Api.server) { changeServer() }
        item("Signed in as", Api.username ?: "—")
        item("Open website", "Open ${Api.server} in the browser") { Abs.openUrl(this, Api.webUrl("/")) }
        item(getString(R.string.sign_out), "Sign out of this server on this phone") { signOut() }

        header("Library")
        choice("Show", "filter", "all", listOf("all" to "All books", "owned" to "Owned", "wanted" to "Wanted", "listening" to "Listening"))
        sort("Sort by", MainActivity.Tab.LIBRARY)

        header("Authors")
        sort("Sort by", MainActivity.Tab.AUTHORS)

        header("Series")
        choice("Show", "series_filter", "all", listOf("all" to "All series", "incomplete" to "Incomplete", "complete" to "Complete"))
        sort("Sort by", MainActivity.Tab.SERIES)

        header("Calendar")
        val recent = prefs.getBoolean("calendar_recent", false)
        val periods = listOf("Upcoming releases", "Recently released")
        item("Show", periods[if (recent) 1 else 0]) {
            pick("Show", periods, if (recent) 1 else 0) { prefs.edit().putBoolean("calendar_recent", it == 1).apply() }
        }
        val watchId = prefs.getInt("calendar_watch", 0)
        item("Show releases from", watches.firstOrNull { it.optInt("id") == watchId }?.optString("label") ?: "All watches") { pickWatch() }
        sort("Order", MainActivity.Tab.CALENDAR)

        header("About")
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        item("Version", "Bookworm $version")
    }

    private fun sort(title: String, tab: MainActivity.Tab) {
        val i = prefs.getInt("sort_${tab.name}", 0).coerceIn(0, tab.sorts.size - 1)
        item(title, tab.sorts[i]) { pick(title, tab.sorts, i) { prefs.edit().putInt("sort_${tab.name}", it).apply() } }
    }

    private fun choice(title: String, key: String, default: String, options: List<Pair<String, String>>) {
        val i = options.indexOfFirst { it.first == prefs.getString(key, default) }.coerceAtLeast(0)
        item(title, options[i].second) {
            pick(title, options.map { it.second }, i) { prefs.edit().putString(key, options[it].first).apply() }
        }
    }

    private fun pick(title: String, labels: List<String>, current: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, which ->
                onPick(which)
                d.dismiss()
                render()
            }.show()
    }

    private fun pickWatch() {
        if (watches.isEmpty()) {
            AlertDialog.Builder(this).setMessage("No release watches yet. Add them on the website's Release Calendar, then open the Calendar tab once.")
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        val labels = listOf("All watches") + watches.map { w -> "${w.optString("label")} (${w.optInt("titles")})" }
        val current = watches.indexOfFirst { it.optInt("id") == prefs.getInt("calendar_watch", 0) } + 1
        pick("Show releases from", labels, current) {
            prefs.edit().putInt("calendar_watch", if (it == 0) 0 else watches[it - 1].optInt("id")).apply()
        }
    }

    private fun changeServer() {
        AlertDialog.Builder(this).setTitle("Change server")
            .setMessage("To use a different server, sign out of ${Api.server} and sign in to the new one.")
            .setPositiveButton("Sign out") { _, _ -> toLogin() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun signOut() {
        AlertDialog.Builder(this).setMessage("Sign out of ${Api.server}?")
            .setPositiveButton(getString(R.string.sign_out)) { _, _ -> toLogin() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun toLogin() {
        Api.signOut()
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    // --- simple list building ---

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun attr(id: Int): Int = TypedValue().also { theme.resolveAttribute(id, it, true) }.resourceId

    private fun header(text: String) {
        if (b.content.childCount > 0) b.content.addView(MaterialDivider(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) }
        })
        b.content.addView(TextView(this).apply {
            this.text = text
            setTextAppearance(attr(com.google.android.material.R.attr.textAppearanceTitleSmall))
            setTextColor(getColor(R.color.brand))
            setPadding(dp(16), dp(16), dp(16), dp(4))
            isFocusable = false
            ViewCompat.setAccessibilityHeading(this, true)
        })
    }

    private fun item(title: String, summary: String, onClick: (() -> Unit)? = null) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(56)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            if (onClick != null) {
                setBackgroundResource(attr(android.R.attr.selectableItemBackground))
                setOnClickListener { onClick() }
            }
        }
        row.addView(TextView(this).apply {
            text = title
            setTextAppearance(attr(com.google.android.material.R.attr.textAppearanceBodyLarge))
        })
        row.addView(TextView(this).apply {
            text = summary
            setTextAppearance(attr(com.google.android.material.R.attr.textAppearanceBodyMedium))
            alpha = 0.7f
            visibility = if (summary.isBlank()) View.GONE else View.VISIBLE
        })
        b.content.addView(row)
    }

    companion object {
        fun start(context: Context) = context.startActivity(Intent(context, SettingsActivity::class.java))
    }
}
