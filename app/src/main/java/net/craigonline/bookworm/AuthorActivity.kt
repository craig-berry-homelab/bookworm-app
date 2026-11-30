package net.craigonline.bookworm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import org.json.JSONObject
import kotlin.math.roundToInt

class AuthorActivity : ListScreen() {
    private val name by lazy { intent.getStringExtra("name").orEmpty() }
    override val path get() = "/authors/api/${Api.enc(name)}/detail"
    override val webPath get() = "/authors/${Api.enc(name)}"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.title = name
    }

    // While the catalogue loads (it can take a few seconds), show the author's library books
    override fun placeholder(): List<Row> {
        val books = Library.books.filter { it.author == name }
            .sortedWith(compareBy({ it.series?.lowercase() ?: "~" }, { seqNumber(it.sequence) }, { it.title.lowercase() }))
        if (books.isEmpty()) return emptyList()
        val a = Library.authors.firstOrNull { it.optString("name") == name }
        return listOf(Row.Hero("hero", name, stats = "${books.size} in library", image = a?.str("author_image"), circle = true)) +
            books.map { bookRow(it, this, showAuthor = false) }
    }

    override fun rows(o: JSONObject): List<Row> {
        val a = o.getJSONObject("author")
        val cat = o.getJSONObject("catalogue")
        val size = cat.optInt("catalogue_size")
        val inLibrary = a.optInt("book_count")
        val stats = listOfNotNull(
            "$inLibrary in library · ${a.optInt("owned_count")} owned",
            if (size > 0) "${cat.optDouble("coverage_percentage", 0.0).roundToInt()}% of $size catalogue titles" else null,
            a.optInt("total_hours").takeIf { it > 0 }?.let { "${it}h of listening" },
            cat.str("catalogue_error")?.let { "Catalogue unavailable: $it" },
        ).joinToString("\n")
        val rows = mutableListOf<Row>(Row.Hero("hero", name, stats = stats, body = a.str("author_bio"),
            image = a.str("author_image"), circle = true))

        val seriesCatalog = cat.optJSONObject("series_catalog")
        seriesCatalog?.keys()?.forEach { seriesName ->
            val entries = seriesCatalog.optJSONArray(seriesName).objects()
            val owned = entries.count { it.optBoolean("in_library") }
            val asin = Library.seriesAsin(seriesName)
            rows += Row.Header("h$seriesName", "$seriesName  ·  $owned/${entries.size}" + if (asin != null) "  ›" else "",
                onClick = asin?.let { { SeriesActivity.start(this, it, seriesName) } })
            entries.forEach { e ->
                val seq = e.str("sequence")
                rows += entryRow(e, (if (seq != null) "#$seq  " else "") + (e.str("title") ?: "Untitled"), null)
            }
        }
        val standalone = cat.optJSONArray("standalone_catalog").objects()
        if (standalone.isNotEmpty()) {
            rows += Row.Header("hstandalone", "Standalone  ·  ${standalone.count { it.optBoolean("in_library") }}/${standalone.size}")
            standalone.forEach { e -> rows += entryRow(e, e.str("title") ?: "Untitled", null) }
        }
        return rows
    }

    companion object {
        fun start(context: Context, name: String) =
            context.startActivity(Intent(context, AuthorActivity::class.java).putExtra("name", name))
    }
}
