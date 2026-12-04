package com.appsmarttechnology.vmoxplay.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Descargas offline con el gestor de media3.
 *
 * El vídeo (HLS o progresivo) se guarda en una caché propia y se reproduce desde
 * ella sin red. La descarga avanza mientras la app está viva y se reanuda al abrirla.
 */
@UnstableApi
object DownloadStore {

    data class Entry(
        val id: String,
        val url: String,
        val title: String,
        val subtitle: String,
        val poster: String,
        val pageUrl: String,
        val historyKey: String,
        val state: Int,
        val percent: Float,
        val bytesDownloaded: Long
    ) {
        val isCompleted: Boolean get() = state == Download.STATE_COMPLETED
        val isFailed: Boolean get() = state == Download.STATE_FAILED
        val isActive: Boolean
            get() = state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING
    }

    private var cacheInstance: SimpleCache? = null
    private var databaseInstance: StandaloneDatabaseProvider? = null
    private var managerInstance: DownloadManager? = null

    /** Cabeceras de la última descarga: el CDN exige el Referer del reproductor concreto. */
    @Volatile
    private var headerProvider: () -> Map<String, String> = { SourceConfig.downloadHeaders() }

    private fun database(context: Context): StandaloneDatabaseProvider {
        databaseInstance?.let { return it }
        return StandaloneDatabaseProvider(context.applicationContext).also { databaseInstance = it }
    }

    private fun cache(context: Context): SimpleCache {
        cacheInstance?.let { return it }
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(base, "offline_media")
        return SimpleCache(dir, NoOpCacheEvictor(), database(context)).also { cacheInstance = it }
    }

    fun manager(context: Context): DownloadManager {
        managerInstance?.let { return it }
        val upstream = DataSource.Factory {
            DefaultHttpDataSource.Factory()
                .setUserAgent(SourceConfig.USER_AGENT)
                .setDefaultRequestProperties(headerProvider())
                .setAllowCrossProtocolRedirects(true)
                .createDataSource()
        }
        val downloadManager = DownloadManager(
            context.applicationContext,
            database(context),
            cache(context),
            upstream,
            Executors.newFixedThreadPool(4)
        )
        managerInstance = downloadManager
        downloadManager.resumeDownloads()
        return downloadManager
    }

    /** Envuelve el origen de datos con la caché: si está descargado, se reproduce sin red. */
    fun playbackDataSourceFactory(
        context: Context,
        upstream: DataSource.Factory
    ): DataSource.Factory = CacheDataSource.Factory()
        .setCache(cache(context))
        .setUpstreamDataSourceFactory(upstream)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    fun start(
        context: Context,
        url: String,
        title: String,
        subtitle: String,
        poster: String,
        pageUrl: String,
        historyKey: String,
        headers: Map<String, String> = SourceConfig.downloadHeaders()
    ): String? = runCatching {
        if (url.isBlank()) return null
        headerProvider = { headers }
        val id = "vmox-" + historyKey.hashCode().toUInt().toString(16)
        val downloadManager = manager(context)

        // Si ya existía, se reemplaza por la nueva descarga.
        runCatching {
            if (downloadManager.downloadIndex.getDownload(id) != null) {
                downloadManager.removeDownload(id)
            }
        }

        val metadata = JSONObject().apply {
            put("title", title)
            put("subtitle", subtitle)
            put("poster", poster)
            put("pageUrl", pageUrl)
            put("historyKey", historyKey)
        }.toString().toByteArray()

        val mimeType = when {
            url.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
            url.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
            else -> MimeTypes.VIDEO_MP4
        }

        val request = DownloadRequest.Builder(id, Uri.parse(url))
            .setMimeType(mimeType)
            .setData(metadata)
            .build()
        downloadManager.addDownload(request)
        id
    }.getOrNull()

    fun entries(context: Context): List<Entry> {
        val downloadManager = manager(context)
        val cursor = runCatching { downloadManager.downloadIndex.getDownloads() }.getOrNull()
            ?: return emptyList()
        val items = ArrayList<Entry>()
        try {
            while (cursor.moveToNext()) {
                val download = cursor.download
                val metadata = runCatching {
                    JSONObject(String(download.request.data ?: ByteArray(0)))
                }.getOrNull()
                items += Entry(
                    id = download.request.id,
                    url = download.request.uri.toString(),
                    title = metadata?.optString("title").orEmpty().ifBlank { "Sin título" },
                    subtitle = metadata?.optString("subtitle").orEmpty(),
                    poster = metadata?.optString("poster").orEmpty(),
                    pageUrl = metadata?.optString("pageUrl").orEmpty(),
                    historyKey = metadata?.optString("historyKey").orEmpty()
                        .ifBlank { download.request.uri.toString() },
                    state = download.state,
                    percent = download.percentDownloaded,
                    bytesDownloaded = download.bytesDownloaded
                )
            }
        } finally {
            cursor.close()
        }
        // Activas primero, luego completadas y fallidas.
        return items.sortedWith(compareBy({ stateOrder(it.state) }, { it.title }))
    }

    fun remove(context: Context, id: String) {
        runCatching { manager(context).removeDownload(id) }
    }

    fun resume(context: Context) {
        runCatching { manager(context).resumeDownloads() }
    }

    private fun stateOrder(state: Int): Int = when (state) {
        Download.STATE_DOWNLOADING, Download.STATE_QUEUED -> 0
        Download.STATE_COMPLETED -> 1
        else -> 2
    }
}
