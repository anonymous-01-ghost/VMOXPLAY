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
import com.appsmarttechnology.vmoxplay.data.DownloadStore

/** Lista de descargas offline con su progreso. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DownloadAdapter(
    private val onPlay: (DownloadStore.Entry) -> Unit,
    private val onDelete: (DownloadStore.Entry) -> Unit
) : RecyclerView.Adapter<DownloadAdapter.DownloadHolder>() {

    private val items = ArrayList<DownloadStore.Entry>()

    fun submit(entries: List<DownloadStore.Entry>) {
        items.clear()
        items.addAll(entries)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DownloadHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_download, parent, false)
        return DownloadHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: DownloadHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class DownloadHolder(view: View) : RecyclerView.ViewHolder(view) {

        private val poster: ImageView = view.findViewById(R.id.imgDownloadPoster)
        private val title: TextView = view.findViewById(R.id.txtDownloadTitle)
        private val subtitle: TextView = view.findViewById(R.id.txtDownloadSubtitle)
        private val progress: ProgressBar = view.findViewById(R.id.downloadProgress)
        private val status: TextView = view.findViewById(R.id.txtDownloadStatus)
        private val delete: TextView = view.findViewById(R.id.btnDownloadDelete)

        fun bind(entry: DownloadStore.Entry) {
            title.text = entry.title
            subtitle.text = entry.subtitle.ifBlank { "Vídeo" }
            subtitle.visibility = if (entry.subtitle.isBlank()) View.GONE else View.VISIBLE
            poster.load(entry.poster) {
                placeholder(R.color.panel_high)
                error(R.color.panel_high)
            }

            val percent = (entry.percent.coerceIn(0f, 1f) * 100).toInt()
            progress.progress = if (entry.isCompleted) 100 else percent
            val megabytes = entry.bytesDownloaded / (1024L * 1024L)

            status.text = when {
                entry.isCompleted -> "Descargado · ${megabytes} MB · toca para ver"
                entry.isFailed -> "Error de descarga · toca para reintentar"
                entry.state == androidx.media3.exoplayer.offline.Download.STATE_QUEUED ->
                    "En cola…"

                percent >= 100 -> "Finalizando… ${megabytes} MB"
                else -> "Descargando… $percent % · ${megabytes} MB"
            }
            status.setTextColor(
                itemView.context.getColor(
                    if (entry.isFailed) R.color.danger else R.color.accent
                )
            )

            itemView.setOnClickListener { onPlay(entry) }
            delete.setOnClickListener { onDelete(entry) }
        }
    }
}
