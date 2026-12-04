package com.appsmarttechnology.vmoxplay.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.appsmarttechnology.vmoxplay.R
import com.appsmarttechnology.vmoxplay.data.HistoryEntry

/** Carrusel horizontal "Continuar viendo". */
class HistoryAdapter(
    private val onOpen: (HistoryEntry) -> Unit
) : RecyclerView.Adapter<HistoryAdapter.HistoryHolder>() {

    private val items = ArrayList<HistoryEntry>()

    fun submit(entries: List<HistoryEntry>) {
        items.clear()
        items.addAll(entries)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history, parent, false)
        return HistoryHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: HistoryHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class HistoryHolder(view: View) : RecyclerView.ViewHolder(view) {

        private val poster: ImageView = view.findViewById(R.id.imgHistoryPoster)
        private val title: TextView = view.findViewById(R.id.txtHistoryTitle)
        private val subtitle: TextView = view.findViewById(R.id.txtHistorySubtitle)
        private val progress: ProgressBar = view.findViewById(R.id.historyProgress)

        fun bind(entry: HistoryEntry) {
            title.text = entry.title
            subtitle.text = listOfNotNull(
                entry.subtitle?.takeIf { it.isNotBlank() },
                TimeText.format(entry.positionMs)
            ).joinToString(" · ")
            progress.progress = (entry.progress * 100).toInt()
            poster.load(entry.posterUrl) {
                placeholder(R.color.panel_high)
                error(R.color.panel_high)
                crossfade(true)
            }
            itemView.setOnClickListener { onOpen(entry) }
        }
    }
}
