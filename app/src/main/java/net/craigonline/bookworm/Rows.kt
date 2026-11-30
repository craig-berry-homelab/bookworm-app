package net.craigonline.bookworm

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import coil.transform.RoundedCornersTransformation
import net.craigonline.bookworm.databinding.ItemHeaderBinding
import net.craigonline.bookworm.databinding.ItemHeroBinding
import net.craigonline.bookworm.databinding.ItemRowBinding

enum class Tone { OWNED, WANTED, MISSING, NONE }

sealed class Row(open val key: String) {
    data class Header(override val key: String, val text: String, val onClick: (() -> Unit)? = null) : Row(key)

    data class Hero(
        override val key: String,
        val title: String,
        val link: String? = null,
        val stats: String? = null,
        val body: String? = null,
        val image: String? = null,
        val circle: Boolean = false,
        val progress: Double? = null,
        val onLink: (() -> Unit)? = null,
    ) : Row(key)

    data class Item(
        override val key: String,
        val title: String,
        val subtitle: String? = null,
        val meta: String? = null,
        val image: String? = null,
        val badge: String? = null,
        val tone: Tone = Tone.NONE,
        val dim: Boolean = false,
        val circle: Boolean = false,
        val progress: Double? = null,
        val onAction: (() -> Unit)? = null,
        val onClick: (() -> Unit)? = null,
    ) : Row(key)
}

fun bookRow(b: Book, context: android.content.Context, showAuthor: Boolean = true): Row.Item {
    val sub = listOfNotNull(if (showAuthor) b.author else null, b.seriesLabel).joinToString(" · ")
    val meta = listOfNotNull(b.narrator?.let { "Narrated by $it" }, b.runtime,
        if (b.absState == "finished") "Finished ✓" else null).joinToString(" · ")
    return Row.Item(
        key = "b${b.id}", title = b.title, subtitle = sub.ifBlank { null }, meta = meta.ifBlank { null },
        image = b.cover, badge = b.status.ifBlank { null },
        tone = if (b.libraryStatus == "owned") Tone.OWNED else Tone.WANTED,
        progress = b.absProgress.takeIf { b.absState == "in_progress" },
        onAction = b.absUrl?.let { url -> { Abs.open(context, url, b.title) } },
        onClick = { BookActivity.start(context, b.id) },
    )
}

class RowAdapter : ListAdapter<Row, RecyclerView.ViewHolder>(Diff) {
    private object Diff : DiffUtil.ItemCallback<Row>() {
        override fun areItemsTheSame(a: Row, b: Row) = a.key == b.key && a::class == b::class
        override fun areContentsTheSame(a: Row, b: Row) = a == b
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        is Row.Header -> 0
        is Row.Hero -> 1
        is Row.Item -> 2
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return when (viewType) {
            0 -> object : RecyclerView.ViewHolder(ItemHeaderBinding.inflate(inf, parent, false).root) {}
            1 -> HeroHolder(ItemHeroBinding.inflate(inf, parent, false))
            else -> ItemHolder(ItemRowBinding.inflate(inf, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is Row.Header -> ItemHeaderBinding.bind(holder.itemView).header.apply {
                text = row.text
                isClickable = row.onClick != null
                setOnClickListener(row.onClick?.let { f -> View.OnClickListener { f() } })
            }
            is Row.Hero -> (holder as HeroHolder).bind(row)
            is Row.Item -> (holder as ItemHolder).bind(row)
        }
    }

    class HeroHolder(private val b: ItemHeroBinding) : RecyclerView.ViewHolder(b.root) {
        private var expanded = false
        fun bind(r: Row.Hero) {
            b.title.text = r.title
            b.link.text = r.link
            b.link.visibility = if (r.link.isNullOrBlank()) View.GONE else View.VISIBLE
            b.link.setOnClickListener(r.onLink?.let { f -> View.OnClickListener { f() } })
            b.stats.text = r.stats
            b.stats.visibility = if (r.stats.isNullOrBlank()) View.GONE else View.VISIBLE
            b.body.text = r.body?.let { HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim() }
            b.body.visibility = if (r.body.isNullOrBlank()) View.GONE else View.VISIBLE
            b.body.maxLines = if (expanded) Int.MAX_VALUE else 4
            b.body.setOnClickListener {
                expanded = !expanded
                b.body.maxLines = if (expanded) Int.MAX_VALUE else 4
            }
            b.progress.visibility = if (r.progress == null) View.GONE else View.VISIBLE
            r.progress?.let { b.progress.progress = (it * 1000).toInt() }
            loadImage(b.image, r.image, r.circle, R.drawable.ic_book)
        }
    }

    class ItemHolder(private val b: ItemRowBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(r: Row.Item) {
            val ctx = b.root.context
            b.title.text = r.title
            b.subtitle.text = r.subtitle
            b.subtitle.visibility = if (r.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
            b.meta.text = r.meta
            b.badge.text = r.badge
            b.badge.visibility = if (r.badge.isNullOrBlank()) View.GONE else View.VISIBLE
            val color = when (r.tone) {
                Tone.OWNED -> R.color.owned
                Tone.WANTED -> R.color.wanted
                Tone.MISSING -> R.color.missing
                Tone.NONE -> null
            }
            if (color != null) b.badge.setTextColor(ContextCompat.getColor(ctx, color))
            b.progress.visibility = if (r.progress == null) View.GONE else View.VISIBLE
            r.progress?.let { b.progress.progress = (it * 1000).toInt().coerceIn(0, 1000) }
            b.action.visibility = if (r.onAction == null) View.GONE else View.VISIBLE
            b.action.setOnClickListener { r.onAction?.invoke() }
            b.root.alpha = if (r.dim) 0.55f else 1f
            b.root.setOnClickListener { r.onClick?.invoke() }
            b.root.isClickable = r.onClick != null
            loadImage(b.cover, r.image, r.circle, if (r.circle) R.drawable.ic_person else R.drawable.ic_book)
        }
    }

    companion object {
        fun loadImage(view: android.widget.ImageView, url: String?, circle: Boolean, placeholder: Int) {
            view.load(Api.abs(url)) {
                placeholder(placeholder)
                error(placeholder)
                fallback(placeholder)
                transformations(if (circle) CircleCropTransformation() else RoundedCornersTransformation(12f))
            }
        }
    }
}
