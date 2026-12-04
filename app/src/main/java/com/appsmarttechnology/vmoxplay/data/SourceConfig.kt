package com.appsmarttechnology.vmoxplay.data

/**
 * Punto único de configuración de la fuente.
 *
 * Si el sitio cambia de dominio, solo hay que actualizar [BASE_URL].
 */
object SourceConfig {

    const val BASE_URL: String = "https://pelisplustv.online"

    const val USER_AGENT: String =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    /** Cabecera Referer que esperan la mayoría de CDN de vídeo. */
    fun refererFor(pageUrl: String): String {
        val host = runCatching { android.net.Uri.parse(pageUrl).host }.getOrNull()
        return if (host.isNullOrBlank()) "$BASE_URL/" else "https://$host/"
    }

    /** Cabeceras usadas al descargar vídeo (el CDN exige Referer del reproductor). */
    fun downloadHeaders(): Map<String, String> = mapOf(
        "Referer" to "$BASE_URL/",
        "Origin" to BASE_URL,
        "Accept" to "*/*"
    )
}
