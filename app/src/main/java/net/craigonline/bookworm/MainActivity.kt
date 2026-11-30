package net.craigonline.bookworm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.craigonline.bookworm.databinding.ActivityMainBinding
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private val adapter = RowAdapter()
    private var tab = Tab.LIBRARY
    private var query = ""
    private var searchView: SearchView? = null
    private val prefs by lazy { getSharedPreferences("ui", Context.MODE_PRIVATE) }
    private val loaded = mutableSetOf<Tab>()

    enum class Tab(val title: Int, val sorts: List<String>) {
        LIBRARY(R.string.library, listOf("Title", "Author", "Series", "Recently added", "Release date")),
        AUTHORS(R.string.authors, listOf("Name", "Most books", "Most hours")),
        SERIES(R.string.series, listOf("Name", "Most books", "Least complete")),
        CALENDAR(R.string.calendar, listOf("Soonest first", "Latest first")),
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Api.signedIn) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
        b.refresh.setOnRefreshListener { load(tab, force = true) }
        b.nav.setOnItemSelectedListener { item ->
            val t = when (item.itemId) {
                R.id.tab_authors -> Tab.AUTHORS
                R.id.tab_series -> Tab.SERIES
                R.id.tab_calendar -> Tab.CALENDAR
                else -> Tab.LIBRARY
            }
            if (t != tab) {
                tab = t
                b.list.scrollToPosition(0)
                showTab()
            }
            true
        }
        b.nav.setOnItemReselectedListener { b.list.smoothScrollToPosition(0) }
        b.filters.check(when (prefs.getString("filter", "all")) {
            "owned" -> R.id.fOwned; "wanted" -> R.id.fWanted; "listening" -> R.id.fListening; else -> R.id.fAll
        })
        b.filters.setOnCheckedStateChangeListener { _, ids ->
            prefs.edit().putString("filter", when (ids.firstOrNull()) {
                R.id.fOwned -> "owned"; R.id.fWanted -> "wanted"; R.id.fListening -> "listening"; else -> "all"
            }).apply()
            render()
        }
        b.seriesFilters.check(when (prefs.getString("series_filter", "all")) {
            "incomplete" -> R.id.sIncomplete; "complete" -> R.id.sComplete; else -> R.id.sAll
        })
        b.seriesFilters.setOnCheckedStateChangeListener { _, ids ->
            prefs.edit().putString("series_filter", when (ids.firstOrNull()) {
                R.id.sIncomplete -> "incomplete"; R.id.sComplete -> "complete"; else -> "all"
            }).apply()
            render()
        }
        b.calendarFilters.check(if (prefs.getBoolean("calendar_recent", false)) R.id.cRecent else R.id.cUpcoming)
        b.calendarFilters.setOnCheckedStateChangeListener { _, ids ->
            prefs.edit().putBoolean("calendar_recent", ids.firstOrNull() == R.id.cRecent).apply()
            render()
            b.list.scrollToPosition(0)
        }
        b.cWatch.setOnClickListener { pickWatch() }
        lifecycleScope.launch {
            // Show the last known lists straight away, then refresh from the server
            Api.cached("books")?.let { Library.books = it.optJSONArray("books").objects().map(Book::from) }
            Api.cached("authors")?.let { Library.authors = it.optJSONArray("authors").objects() }
            Api.cached("series")?.let { Library.series = it.optJSONArray("series").objects() }
            Api.cached("calendar")?.let { setCalendar(it) }
            showTab()
        }
    }

    /** Back from Settings: pick up any changed filters, sorts and calendar choices. */
    override fun onRestart() {
        super.onRestart()
        if (!Api.signedIn) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        syncFilterChips()
        updateWatchChip()
        render()
    }

    private fun syncFilterChips() {
        b.filters.check(when (prefs.getString("filter", "all")) {
            "owned" -> R.id.fOwned; "wanted" -> R.id.fWanted; "listening" -> R.id.fListening; else -> R.id.fAll
        })
        b.seriesFilters.check(when (prefs.getString("series_filter", "all")) {
            "incomplete" -> R.id.sIncomplete; "complete" -> R.id.sComplete; else -> R.id.sAll
        })
        b.calendarFilters.check(if (prefs.getBoolean("calendar_recent", false)) R.id.cRecent else R.id.cUpcoming)
    }

    private fun showTab() {
        b.toolbar.setTitle(tab.title)
        b.filters.visibility = if (tab == Tab.LIBRARY) View.VISIBLE else View.GONE
        b.seriesFilters.visibility = if (tab == Tab.SERIES) View.VISIBLE else View.GONE
        b.calendarFilters.visibility = if (tab == Tab.CALENDAR) View.VISIBLE else View.GONE
        searchView?.queryHint = "Search ${getString(tab.title).lowercase()}"
        render()
        if (tab !in loaded) load(tab)
    }

    private fun load(t: Tab, force: Boolean = false) {
        if (!force && t in loaded) return
        b.refresh.isRefreshing = true
        lifecycleScope.launch {
            try {
                when (t) {
                    Tab.LIBRARY -> {
                        val o = Api.getCached("/library/api/books", "books")
                        Library.books = withContext(Dispatchers.Default) { o.optJSONArray("books").objects().map(Book::from) }
                    }
                    Tab.AUTHORS -> Library.authors = Api.getCached("/authors/api/list?include_stats=true&sort=name", "authors")
                        .optJSONArray("authors").objects()
                    Tab.SERIES -> Library.series = Api.getCached("/series/api/list", "series").optJSONArray("series").objects()
                    Tab.CALENDAR -> {
                        // The API allows up to 400 days: the last 30 and the next 365
                        val today = LocalDate.now()
                        setCalendar(Api.getCached("/api/calendar?start=${today.minusDays(30)}&end=${today.plusDays(365)}", "calendar"))
                    }
                }
                loaded += t
                if (t == tab) render()
            } catch (e: AuthException) {
                startActivity(Intent(this@MainActivity, LoginActivity::class.java).putExtra("error", e.message))
                finish()
            } catch (e: Exception) {
                Snackbar.make(b.root, "Couldn't load: ${e.message}", Snackbar.LENGTH_LONG)
                    .setAction("Retry") { load(t, true) }.show()
            } finally {
                if (t == tab) b.refresh.isRefreshing = false
            }
        }
    }

    private fun sortIndex() = prefs.getInt("sort_${tab.name}", 0).coerceIn(0, tab.sorts.size - 1)

    private fun render() {
        val rows: List<Row> = when (tab) {
            Tab.LIBRARY -> libraryRows()
            Tab.AUTHORS -> authorRows()
            Tab.SERIES -> seriesRows()
            Tab.CALENDAR -> calendarRows()
        }
        adapter.submitList(rows)
    }

    private fun libraryRows(): List<Row> {
        val filter = prefs.getString("filter", "all")
        var list = Library.books.filter { bk ->
            when (filter) {
                "owned" -> bk.libraryStatus == "owned"
                "wanted" -> bk.libraryStatus != "owned"
                "listening" -> bk.absState == "in_progress"
                else -> true
            } && bk.matches(query)
        }
        list = when (sortIndex()) {
            1 -> list.sortedWith(compareBy({ it.author?.lowercase() ?: "~" }, { it.series?.lowercase() ?: "~" }, { seqNumber(it.sequence) }, { it.title.lowercase() }))
            2 -> list.sortedWith(compareBy({ it.series?.lowercase() ?: "~" }, { seqNumber(it.sequence) }, { it.title.lowercase() }))
            3 -> list.sortedByDescending { it.dateAdded }
            4 -> list.sortedByDescending { it.release ?: "" }
            else -> list.sortedBy { it.title.lowercase().removePrefix("the ").trimStart('\'', '"') }
        }
        b.summary.text = summary(list.size, Library.books.size, "book")
        return list.map { bookRow(it, this) }
    }

    private fun authorRows(): List<Row> {
        var list = Library.authors.filter { a ->
            matchesWords(query, a.optString("name")) ||
                Library.books.any { it.author == a.optString("name") && matchesWords(query, it.author, it.series) }
        }
        list = when (sortIndex()) {
            1 -> list.sortedByDescending { it.optInt("book_count") }
            2 -> list.sortedByDescending { it.optInt("total_hours") }
            else -> list.sortedBy { it.optString("name").lowercase() }
        }
        b.summary.text = summary(list.size, Library.authors.size, "author")
        return list.map { a ->
            val name = a.optString("name")
            val books = a.optInt("book_count")
            val series = a.optInt("series_count")
            Row.Item(
                key = "a$name", title = name,
                subtitle = listOfNotNull("$books book${if (books == 1) "" else "s"}",
                    if (series > 0) "$series series" else null).joinToString(" · "),
                meta = listOfNotNull(
                    a.optInt("owned_count").let { if (a.has("owned_count")) "$it owned" else null },
                    a.optInt("total_hours").takeIf { it > 0 }?.let { "${it}h" }).joinToString(" · "),
                image = a.str("author_image") ?: a.str("cover_image"), circle = true,
                onClick = { AuthorActivity.start(this, name) },
            )
        }
    }

    private fun seriesRows(): List<Row> {
        val completion = prefs.getString("series_filter", "all")
        var list = Library.series.filter { s ->
            val complete = s.optInt("missing_books", s.optInt("total_books") - s.optInt("owned_books")) <= 0
            when (completion) {
                "incomplete" -> !complete
                "complete" -> complete
                else -> true
            } && matchesWords(query, s.optString("series_title"), Library.seriesAuthor(s.optString("series_asin")))
        }
        list = when (sortIndex()) {
            1 -> list.sortedByDescending { it.optInt("total_books") }
            2 -> list.sortedBy { it.optDouble("completion_percentage", 0.0) }
            else -> list.sortedBy { it.optString("series_title").lowercase().removePrefix("the ") }
        }
        b.summary.text = summary(list.size, Library.series.size, "series")
        return list.map { s -> seriesRow(this, s) }
    }

    private var calendar: List<JSONObject> = emptyList()
    private var watches: List<JSONObject> = emptyList()

    private fun setCalendar(o: JSONObject) {
        calendar = o.optJSONArray("entries").objects()
        watches = o.optJSONArray("watches").objects()
        updateWatchChip()
    }

    private fun updateWatchChip() {
        val id = prefs.getInt("calendar_watch", 0)
        b.cWatch.text = watches.firstOrNull { it.optInt("id") == id }?.optString("label") ?: "All watches"
    }

    private fun pickWatch() {
        if (watches.isEmpty()) {
            Snackbar.make(b.root, "No release watches yet — add them on the website's Release Calendar", Snackbar.LENGTH_LONG).show()
            return
        }
        val labels = listOf("All watches") + watches.map { w -> "${w.optString("label")} (${w.optInt("titles")})" }
        val current = watches.indexOfFirst { it.optInt("id") == prefs.getInt("calendar_watch", 0) } + 1
        AlertDialog.Builder(this).setTitle("Show releases from")
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, which ->
                prefs.edit().putInt("calendar_watch", if (which == 0) 0 else watches[which - 1].optInt("id")).apply()
                d.dismiss()
                updateWatchChip()
                render()
                b.list.scrollToPosition(0)
            }.show()
    }

    private fun calendarRows(): List<Row> {
        val today = LocalDate.now().toString()
        val recent = prefs.getBoolean("calendar_recent", false)
        val watch = prefs.getInt("calendar_watch", 0)
        var list = calendar.filter { e ->
            val date = e.optString("release_date")
            (if (recent) date < today else date >= today) &&
                (watch == 0 || e.optJSONArray("watch_ids")?.let { ids -> (0 until ids.length()).any { ids.optInt(it) == watch } } == true) &&
                matchesWords(query, e.str("title"), e.str("subtitle"), e.str("authors"), e.str("narrators"), e.str("series"))
        }
        // Upcoming reads soonest first; recently released reads newest first
        val newestFirst = (sortIndex() == 1) != recent
        list = if (newestFirst) list.sortedByDescending { it.optString("release_date") } else list.sortedBy { it.optString("release_date") }
        b.summary.text = summary(list.size, calendar.size, if (recent) "recent release" else "upcoming release")
        val rows = mutableListOf<Row>()
        var month = ""
        for (e in list) {
            val date = runCatching { LocalDate.parse(e.optString("release_date").take(10)) }.getOrNull()
            val m = date?.format(DateTimeFormatter.ofPattern("MMMM yyyy")) ?: "Unknown date"
            if (m != month) {
                month = m
                rows += Row.Header("m$m", m)
            }
            rows += calendarRow(e, date)
        }
        return rows
    }

    private fun calendarRow(e: JSONObject, date: LocalDate?): Row.Item {
        val bookId = e.optInt("book_id", 0).takeIf { it > 0 }
        val asin = e.str("asin")
        val series = e.str("series")?.let { s -> e.str("sequence")?.let { "$s #$it" } ?: s }
        val title = e.str("title") ?: "Untitled"
        val days = date?.let { ChronoUnit.DAYS.between(LocalDate.now(), it) }
        val badge = when {
            bookId != null -> "In library"
            days == 0L -> "Today"
            days != null && days in 1..7 -> "In $days day${if (days == 1L) "" else "s"}"
            else -> null
        }
        return Row.Item(
            key = "c${asin ?: title}", title = title,
            subtitle = listOfNotNull(e.str("authors"), series ?: e.str("subtitle")).joinToString(" · ").ifBlank { null },
            meta = listOfNotNull(date?.format(DateTimeFormatter.ofPattern("EEE d MMM")),
                runtimeText(e.opt("runtime_min")), e.str("narrators")?.let { "Narrated by $it" }).joinToString(" · "),
            image = e.str("cover_url"), badge = badge,
            tone = if (bookId != null) Tone.OWNED else Tone.WANTED,
            onClick = when {
                bookId != null -> { -> BookActivity.start(this, bookId) }
                asin != null -> { -> Abs.openUrl(this, "https://www.audible.com/pd/$asin") }
                else -> null
            },
        )
    }

    private fun summary(shown: Int, total: Int, noun: String): String {
        val n = if (tab == Tab.CALENDAR || shown != total) shown else total
        val word = if (noun == "series" || n == 1) noun else "${noun}s"
        return when {
            tab == Tab.CALENDAR || shown == total -> "$n $word"
            else -> "$shown of $total ${if (noun == "series" || total == 1) noun else "${noun}s"}"
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        val sv = menu.findItem(R.id.search).actionView as SearchView
        searchView = sv
        sv.queryHint = "Search ${getString(tab.title).lowercase()}"
        sv.maxWidth = Int.MAX_VALUE
        sv.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(q: String?): Boolean { sv.clearFocus(); return true }
            override fun onQueryTextChange(q: String?): Boolean {
                query = q.orEmpty()
                render()
                return true
            }
        })
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.sort -> AlertDialog.Builder(this)
                .setTitle("Sort ${getString(tab.title).lowercase()} by")
                .setSingleChoiceItems(tab.sorts.toTypedArray(), sortIndex()) { d, which ->
                    prefs.edit().putInt("sort_${tab.name}", which).apply()
                    d.dismiss()
                    render()
                    b.list.scrollToPosition(0)
                }.show()
            R.id.open_web -> Abs.openUrl(this, Api.webUrl(when (tab) {
                Tab.LIBRARY -> "/library/"; Tab.AUTHORS -> "/authors/"; Tab.SERIES -> "/series/"; Tab.CALENDAR -> "/calendar"
            }))
            R.id.settings -> SettingsActivity.start(this)
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    companion object {
        fun seriesRow(context: Context, s: JSONObject): Row.Item {
            val asin = s.optString("series_asin")
            val total = s.optInt("total_books")
            val owned = s.optInt("owned_books")
            val missing = s.optInt("missing_books", total - owned)
            return Row.Item(
                key = "s$asin", title = s.optString("series_title"),
                subtitle = Library.seriesAuthor(asin),
                meta = "$owned of $total in library",
                badge = if (missing <= 0) "Complete" else "$missing missing",
                tone = if (missing <= 0) Tone.OWNED else Tone.WANTED,
                image = s.str("cover_url") ?: Library.seriesCover(asin),
                progress = if (total > 0) owned.toDouble() / total else null,
                onClick = { SeriesActivity.start(context, asin, s.optString("series_title")) },
            )
        }
    }
}
