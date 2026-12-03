package com.appsmarttechnology.vmoxplay.data.engine

import com.vmox.enginee.VMOXLibrary
import com.vmox.enginee.network.ProviderHttpResponse
import com.vmox.enginee.network.ProviderHttpTransport
import com.vmox.enginee.network.ProviderRequestPolicy
import com.vmox.enginee.network.SafeProviderClient
import com.vmox.enginee.playback.PlaybackResolver
import com.vmox.enginee.registry.SourceRegistry
import com.vmox.enginee.source.MediaSource
import com.vmox.enginee.source.InternetArchiveSource
import com.vmox.enginee.source.FlmsFreeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android transport for MOV-ENGINEE. Requests are executed on the IO dispatcher.
 *
 * Automatic redirects are disabled so a redirect cannot silently move a request
 * to a host that was not approved by ProviderRequestPolicy.
 */
class AndroidProviderHttpTransport : ProviderHttpTransport {

    override suspend fun get(
        url: String,
        headers: Map<String, String>
    ): ProviderHttpResponse = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            useCaches = false
            doInput = true
            if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                setRequestProperty("User-Agent", "VMOXPLAY/1.0 (Android; MOV-ENGINEE)")
            }
            headers.forEach { (name, value) ->
                setRequestProperty(name, value)
            }
        }

        try {
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val body = stream?.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(BUFFER_SIZE)
                var totalBytes = 0

                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break

                    totalBytes += count
                    require(totalBytes <= MAX_RESPONSE_BYTES) {
                        "Provider response exceeded the allowed size"
                    }
                    output.write(buffer, 0, count)
                }

                output.toByteArray().toString(Charsets.UTF_8)
            }.orEmpty()

            val responseHeaders = connection.headerFields
                .mapNotNull { (name, values) ->
                    name?.let { it to values.orEmpty().joinToString(", ") }
                }
                .toMap()

            ProviderHttpResponse(
                statusCode = statusCode,
                headers = responseHeaders,
                body = body
            )
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        const val BUFFER_SIZE = 8 * 1024
    }
}

/**
 * Construction helpers for the Android host. Supply only providers that use
 * documented or otherwise authorized catalog/playback interfaces.
 */
object MovEngineeRuntime {

    fun httpClient(allowedHosts: Set<String>): SafeProviderClient =
        SafeProviderClient(
            transport = AndroidProviderHttpTransport(),
            policy = ProviderRequestPolicy(allowedHosts)
        )


    fun internetArchiveRepository(): MovEngineeCatalogRepository {
        val client = httpClient(setOf("archive.org"))
        val source = InternetArchiveSource(client)
        return catalogRepository(
            sources = listOf(source),
            playbackResolvers = listOf(source)
        )
    }

    fun flmsFreeRepository(): MovEngineeCatalogRepository {
        val client = httpClient(setOf("ww8.123moviesfree.net"))
        val source = FlmsFreeSource(client)
        return catalogRepository(
            sources = listOf(source),
            playbackResolvers = listOf(source)
        )
    }

    fun combinedRepository(): MovEngineeCatalogRepository {
        val client = httpClient(setOf("archive.org", "ww8.123moviesfree.net"))
        val archiveSource = InternetArchiveSource(client)
        val flmsSource = FlmsFreeSource(client)
        return catalogRepository(
            sources = listOf(archiveSource, flmsSource),
            playbackResolvers = listOf(archiveSource, flmsSource)
        )
    }

    fun catalogRepository(
        sources: List<MediaSource>,
        playbackResolvers: List<PlaybackResolver> = emptyList()
    ): MovEngineeCatalogRepository {
        val registry = SourceRegistry()

        sources.forEach { source -> registry.register(source) }
        playbackResolvers.forEach { resolver -> registry.register(resolver) }

        return MovEngineeCatalogRepository(VMOXLibrary(registry))
    }
}
