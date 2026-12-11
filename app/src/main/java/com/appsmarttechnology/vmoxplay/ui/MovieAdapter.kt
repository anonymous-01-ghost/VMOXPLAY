package com.appsmarttechnology.vmoxplay.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.appsmarttechnology.vmoxplay.R
import com.appsmarttechnology.vmoxplay.data.SearchResult

/** Cuadrícula de resultados de búsqueda con póster, título y año. */
class MovieAdapter(
    private val onOpen: (SearchResult) -> Unit,
    /** En las galerías por sección no hace falta la etiqueta de tipo. */
    private val showKind: Boolean = true
) : RecyclerView.Adapter<MovieAdapter.MovieHolder>() {

    private val items = ArrayList<SearchResult>()

    fun submit(results: List<SearchResult>) {
        items.clear()
        items.addAll(results)
        notifyDataSetChanged()
    }

    /** Añade resultados de otra página, evitando duplicados. */
    fun append(results: List<SearchResult>) {
        val known = items.map { it.pageUrl }.toHashSet()
        val fresh = results.filter { it.pageUrl.isNotBlank() && known.add(it.pageUrl) }
        if (fresh.isEmpty()) return
        val start = items.size
        items.addAll(fresh)
        notifyItemRangeInserted(start, fresh.size)
    }

    fun isEmpty(): Boolean = items.isEmpty()

    fun currentItems(): List<SearchResult> = items.toList()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MovieHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_movie, parent, false)
        return MovieHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: MovieHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class MovieHolder(view: View) : RecyclerView.ViewHolder(view) {

        private val poster: ImageView = view.findViewById(R.id.imgPoster)
        private val title: TextView = view.findViewById(R.id.txtTitle)
        private val meta: TextView = view.findViewById(R.id.txtMeta)
        private val kind: TextView = view.findViewById(R.id.txtKind)
        private val source: TextView = view.findViewById(R.id.txtSource)

        fun bind(item: SearchResult) {
            title.text = item.title
            meta.text = listOfNotNull(item.year, if (showKind) item.kind else null)
                .joinToString(" · ")
            kind.text = item.kind
            kind.visibility = if (showKind) View.VISIBLE else View.GONE
            source.text = item.sourceLabel
            source.visibility = if (item.sourceLabel.isNullOrBlank()) View.GONE else View.VISIBLE
            poster.load(item.posterUrl) {
                placeholder(R.color.panel_high)
                error(R.color.panel_high)
                crossfade(true)
            }
            itemView.setOnClickListener { onOpen(item) }
        }
    }
}
