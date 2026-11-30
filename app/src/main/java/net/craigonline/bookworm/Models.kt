package net.craigonline.bookworm

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.str(name: String): String? {
    if (!has(name) || isNull(name)) return null
    val v = opt(name)?.toString()?.trim() ?: return null
    return v.takeUnless { it.isEmpty() || it == "N/A" || it == "null" || it.equals("Unknown", true) }
}

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** "12h 5m" from minutes (the API sends minutes as a number) or the stored text. */
fun runtimeText(raw: Any?): String? {
    val s = raw?.toString()?.trim().orEmpty()
    val minutes = s.toDoubleOrNull()?.toInt()
    if (minutes != null) {
        if (minutes <= 0) return null
        val h = minutes / 60; val m = minutes % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }
    return s.takeUnless { it.isEmpty() || it.startsWith("0 hrs 0") }
}

/** True when every word of the query appears in at least one of the fields. */
fun matchesWords(query: String, vararg fields: String?): Boolean {
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    return words.all { w -> fields.any { it?.lowercase()?.contains(w) == true } }
}

fun seqNumber(seq: String?): Double = seq?.trim()?.toDoubleOrNull() ?: 9999.0

data class Book(
    val id: Int,
    val title: String,
    val author: String?,
    val narrator: String?,
    val series: String?,
    val sequence: String?,
    val seriesAsin: String?,
    val cover: String?,
    val status: String,
    val libraryStatus: String,
    val runtime: String?,
    val dateAdded: String,
    val release: String?,
    val absUrl: String?,
    val absState: String?,
    val absProgress: Double,
) {
    val seriesLabel: String?
        get() = series?.let { s -> sequence?.let { "$s #$it" } ?: s }

    fun matches(q: String): Boolean = matchesWords(q, title, author, narrator, series)

    companion object {
        fun from(o: JSONObject) = Book(
            id = o.optInt("id"),
            title = o.str("title") ?: "Untitled",
            author = o.str("author"),
            narrator = o.str("narrator"),
            series = o.str("series"),
            sequence = o.str("sequence"),
            seriesAsin = o.str("series_asin"),
            cover = o.str("cover_image"),
            status = o.str("status") ?: "",
            libraryStatus = (o.str("library_status") ?: "").lowercase(),
            runtime = runtimeText(o.opt("runtime")),
            dateAdded = o.optString("date_added", ""),
            release = o.str("release_date"),
            absUrl = o.str("abs_play_url"),
            absState = o.str("abs_state"),
            absProgress = o.optDouble("abs_progress", 0.0).takeUnless { it.isNaN() } ?: 0.0,
        )
    }
}

/** The library list, kept in memory and shared between screens. */
object Library {
    var books: List<Book> = emptyList()
    var authors: List<JSONObject> = emptyList()
    var series: List<JSONObject> = emptyList()

    fun book(id: Int) = books.firstOrNull { it.id == id }

    /** Series ASIN by series name, from the library's books. */
    fun seriesAsin(name: String?): String? =
        if (name == null) null else books.firstOrNull { it.series.equals(name, true) && it.seriesAsin != null }?.seriesAsin

    fun seriesCover(asin: String): String? =
        books.filter { it.seriesAsin == asin && it.cover != null }.minByOrNull { seqNumber(it.sequence) }?.cover

    fun seriesAuthor(asin: String): String? =
        books.filter { it.seriesAsin == asin }.groupingBy { it.author }.eachCount().maxByOrNull { it.value }?.key
}
