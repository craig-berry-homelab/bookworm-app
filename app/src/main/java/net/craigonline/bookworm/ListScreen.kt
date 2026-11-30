package net.craigonline.bookworm

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import net.craigonline.bookworm.databinding.ActivityListBinding
import org.json.JSONObject

/** Shared shell for the author and series pages: toolbar, pull-to-refresh, list of rows. */
abstract class ListScreen : AppCompatActivity() {
    protected lateinit var b: ActivityListBinding
    protected val adapter = RowAdapter()

    abstract val path: String
    abstract val webPath: String
    abstract fun rows(o: JSONObject): List<Row>
    open fun placeholder(): List<Row> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityListBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        b.toolbar.setNavigationOnClickListener { finish() }
        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
        adapter.submitList(placeholder())
        b.refresh.setOnRefreshListener { load() }
        load()
    }

    private fun load() {
        b.refresh.isRefreshing = true
        lifecycleScope.launch {
            try {
                adapter.submitList(rows(Api.get(path)))
            } catch (e: Exception) {
                Snackbar.make(b.root, "Couldn't load: ${e.message}", Snackbar.LENGTH_LONG)
                    .setAction("Retry") { load() }.show()
            } finally {
                b.refresh.isRefreshing = false
            }
        }
    }

    /** A catalogue/series entry: owned ones open the library book, missing ones open Audible. */
    protected fun entryRow(e: JSONObject, title: String, subtitle: String?): Row.Item {
        val inLibrary = e.optBoolean("in_library")
        val bookId = e.optInt("library_book_id", 0).takeIf { it > 0 }
        val lib = bookId?.let { Library.book(it) }
        val asin = e.str("asin")
        val badge = when {
            lib != null -> lib.status
            inLibrary -> e.str("status") ?: "In library"
            else -> "Missing"
        }
        return Row.Item(
            key = "e${asin ?: title}", title = title, subtitle = subtitle,
            meta = listOfNotNull(runtimeText(e.opt("runtime")), e.str("release_date")?.take(4),
                if (lib?.absState == "finished") "Finished ✓" else null).joinToString(" · ").ifBlank { null },
            image = lib?.cover ?: e.str("cover_image"),
            badge = badge,
            tone = when {
                lib?.libraryStatus == "owned" -> Tone.OWNED
                inLibrary -> Tone.WANTED
                else -> Tone.MISSING
            },
            dim = !inLibrary,
            progress = lib?.absProgress?.takeIf { lib.absState == "in_progress" },
            onAction = lib?.absUrl?.let { url -> { Abs.open(this, url, lib.title) } },
            onClick = when {
                bookId != null -> { -> BookActivity.start(this, bookId) }
                asin != null -> { -> Abs.openUrl(this, "https://www.audible.com/pd/$asin") }
                else -> null
            },
        )
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.detail, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.open_web) {
            Abs.openUrl(this, Api.webUrl(webPath))
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
