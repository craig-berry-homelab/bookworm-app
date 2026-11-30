package net.craigonline.bookworm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import org.json.JSONObject

class SeriesActivity : ListScreen() {
    private val asin by lazy { intent.getStringExtra("asin").orEmpty() }
    override val path get() = "/series/api/${Api.enc(asin)}/books"
    override val webPath get() = "/series/${Api.enc(asin)}"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.title = intent.getStringExtra("title")
    }

    override fun rows(o: JSONObject): List<Row> {
        val title = o.str("series_title") ?: intent.getStringExtra("title").orEmpty()
        supportActionBar?.title = title
        val st = o.optJSONObject("statistics")
        val total = st?.optInt("total_books") ?: 0
        val owned = st?.optInt("owned_books") ?: 0
        val author = o.str("primary_author")
        val books = o.optJSONArray("books").objects()
        val rows = mutableListOf<Row>(Row.Hero(
            "hero", title, link = author,
            stats = "$owned of $total in library" + (st?.optDouble("completion_percentage")?.let { " · ${it.toInt()}% complete" } ?: ""),
            body = o.str("series_description"),
            image = o.str("series_cover_url") ?: Library.seriesCover(asin),
            progress = if (total > 0) owned.toDouble() / total else null,
            onLink = author?.let { { AuthorActivity.start(this, it) } },
        ))
        books.forEach { e ->
            val seq = e.str("sequence")
            val sub = listOfNotNull(e.str("author").takeIf { it != author }, e.str("narrator")?.let { "Narrated by $it" })
                .joinToString(" · ").ifBlank { null }
            rows += entryRow(e, (if (seq != null) "#$seq  " else "") + (e.str("title") ?: "Untitled"), sub)
        }
        return rows
    }

    companion object {
        fun start(context: Context, asin: String, title: String) =
            context.startActivity(Intent(context, SeriesActivity::class.java).putExtra("asin", asin).putExtra("title", title))
    }
}
