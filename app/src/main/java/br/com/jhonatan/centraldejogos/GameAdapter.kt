package br.com.jhonatan.centraldejogos

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class ListItem {
    data class Header(
        val title: String,
        val expandable: Boolean = false,
        val expanded: Boolean = false
    ) : ListItem()
    data class Game(val entry: AppEntry, val icon: Drawable?, val playTimeMs: Long) : ListItem()
}

class GameAdapter(
    private var items: List<ListItem>,
    private val onClick: (AppEntry) -> Unit,
    private val onLongClick: (AppEntry) -> Unit,
    private val onHeaderClick: () -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val TYPE_HEADER = 0
        const val TYPE_GAME = 1
    }

    fun update(newItems: List<ListItem>) {
        // Evita redesenhar a lista inteira quando nada mudou.
        if (newItems == items) return
        items = newItems
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int) = when (items[position]) {
        is ListItem.Header -> TYPE_HEADER
        is ListItem.Game -> TYPE_GAME
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(inf.inflate(R.layout.item_header, parent, false))
        } else {
            GameVH(inf.inflate(R.layout.item_game, parent, false))
        }
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is ListItem.Header -> (holder as HeaderVH).bind(item, onHeaderClick)
            is ListItem.Game -> (holder as GameVH).bind(item, onClick, onLongClick)
        }
    }

    class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
        private val title: TextView = v.findViewById(R.id.headerTitle)
        fun bind(h: ListItem.Header, onClick: () -> Unit) {
            val arrow = when {
                !h.expandable -> ""
                h.expanded -> "  ▾"
                else -> "  ▸"
            }
            title.text = h.title + arrow
            if (h.expandable) {
                itemView.setOnClickListener { onClick() }
            } else {
                itemView.setOnClickListener(null)
                itemView.isClickable = false
            }
        }
    }

    class GameVH(v: View) : RecyclerView.ViewHolder(v) {
        private val icon: ImageView = v.findViewById(R.id.gameIcon)
        private val name: TextView = v.findViewById(R.id.gameName)
        private val time: TextView = v.findViewById(R.id.gameTime)

        fun bind(item: ListItem.Game, onClick: (AppEntry) -> Unit, onLongClick: (AppEntry) -> Unit) {
            val entry = item.entry
            if (item.icon != null) icon.setImageDrawable(item.icon)
            else icon.setImageResource(R.drawable.ic_game_pad)
            name.text = entry.label
            time.text = if (item.playTimeMs > 0) formatDuration(item.playTimeMs) else "ainda não jogado"
            itemView.setOnClickListener { onClick(entry) }
            itemView.setOnLongClickListener { onLongClick(entry); true }
        }
    }
}

class HistoryAdapter(private var items: List<GameSession>) :
    RecyclerView.Adapter<HistoryAdapter.VH>() {

    fun update(newItems: List<GameSession>) {
        items = newItems
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.sessionTitle)
        val sub: TextView = v.findViewById(R.id.sessionSub)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_session, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        holder.title.text = "${s.label} — ${formatDuration(s.end - s.start)}"
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR"))
        holder.sub.text = "${fmt.format(Date(s.end))} • Modo ${s.mode}"
    }
}
