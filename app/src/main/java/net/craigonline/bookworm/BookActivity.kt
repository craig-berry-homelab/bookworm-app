package net.craigonline.bookworm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import net.craigonline.bookworm.databinding.ActivityBookBinding
import org.json.JSONObject
import kotlin.math.roundToInt

class BookActivity : AppCompatActivity() {
    private lateinit var b: ActivityBookBinding
    private var id = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityBookBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.setNavigationOnClickListener { finish() }
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        id = intent.getIntExtra("id", 0)
        // Paint what the library list already knows, then fill in the details
        Library.book(id)?.let { show(it) }
        b.refresh.setOnRefreshListener { load() }
        load()
    }

    private fun show(book: Book) {
        b.title.text = book.title
        setLink(b.author, book.author) { AuthorActivity.start(this, book.author!!) }
        setLink(b.series, book.seriesLabel) {
            val asin = book.seriesAsin ?: Library.seriesAsin(book.series)
            if (asin != null) SeriesActivity.start(this, asin, book.series!!)
        }
        setStatus(book.status, book.libraryStatus)
        setPlay(book.absUrl, book.title)
        RowAdapter.loadImage(b.cover, book.cover, false, R.drawable.ic_book)
    }

    private fun setLink(view: android.widget.TextView, text: String?, onClick: () -> Unit) {
        view.text = text
        view.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
        view.setOnClickListener { onClick() }
    }

    private fun setStatus(status: String, libraryStatus: String) {
        b.status.text = status
        b.status.setTextColor(ContextCompat.getColor(this, if (libraryStatus == "owned") R.color.owned else R.color.wanted))
    }

    private fun setPlay(url: String?, title: String) {
        b.play.visibility = if (url == null) View.GONE else View.VISIBLE
        b.play.setOnClickListener { Abs.open(this, url, title) }
        b.play.setOnLongClickListener { url?.let { Abs.openUrl(this, it) }; true }
    }

    private fun load() {
        b.refresh.isRefreshing = true
        lifecycleScope.launch {
            try {
                val book = Api.get("/library/book/$id").getJSONObject("book")
                showDetail(book)
            } catch (e: Exception) {
                Snackbar.make(b.root, "Couldn't load: ${e.message}", Snackbar.LENGTH_LONG).show()
            } finally {
                b.refresh.isRefreshing = false
            }
        }
    }

    private fun showDetail(o: JSONObject) {
        val book = Book.from(o)
        val abs = o.optJSONObject("abs")
        show(book.copy(absUrl = abs?.str("play_url") ?: Library.book(id)?.absUrl))
        val facts = listOfNotNull(
            o.str("narrator")?.let { "Narrated by: $it" },
            book.runtime?.let { "Length: $it" },
            o.str("release_date")?.let { "Released: $it" },
            o.str("publisher")?.let { "Publisher: $it" },
            o.str("rating")?.let { "Rating: $it" },
            o.str("language")?.let { "Language: $it" },
            o.str("library_name")?.let { "Library: $it" },
            o.str("asin")?.let { "ASIN: $it" },
            o.str("file_path")?.let { "File: $it" },
        )
        b.facts.text = facts.joinToString("\n")
        b.summary.text = o.str("summary")?.let { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim() }
        val progress = abs?.optJSONArray("progress").objects()
        b.absProgress.text = progress.joinToString("\n") { p ->
            val who = p.str("user") ?: "Listener"
            if (p.optBoolean("finished")) "$who: finished"
            else "$who: ${(p.optDouble("progress", 0.0) * 100).roundToInt()}% listened"
        }
        b.absProgress.visibility = if (progress.isEmpty()) View.GONE else View.VISIBLE
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.detail, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.open_web) {
            Abs.openUrl(this, Api.webUrl("/library/?book=$id"))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        fun start(context: Context, id: Int) =
            context.startActivity(Intent(context, BookActivity::class.java).putExtra("id", id))
    }
}
