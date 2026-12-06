package com.appsmarttechnology.vmoxplay.data.catalog

/** Plataforma de la que proviene una fuente. */
enum class SourceKind {
    /** API REST propia (sitio original). */
    PELISPLUS,

    /** HTML clásico: se pide la página de búsqueda y se lee con Jsoup. */
    HTML,

    /** Aplicación Next.js que solo se puede leer con el WebView. */
    NEXTJS
}

/**
 * Una página/servidor de contenido.
 *
 * [searchPath] es la ruta del buscador y el texto se añade al final ya codificado.
 * [detailPaths] son las partes de la URL que identifican una ficha (película/serie).
 */
data class Source(
    val id: String,
    val label: String,
    val name: String,
    val domain: String,
    val kind: SourceKind,
    val searchPath: String = "/?s=",
    val detailPaths: List<String> = listOf("/pelicula/", "/serie/"),
    /** El vídeo solo se puede ver pasando por la página (su player no es extraíble). */
    val webPlayer: Boolean = false,
    val enabled: Boolean = true,
    /** Solo se consulta cuando se ha verificado que la página carga y busca bien. */
    val verified: Boolean = false
)

object SourceRegistry {

    /** Fuente original (API REST propia). */
    val PELISPLUS = Source(
        id = "p1",
        label = "P1",
        name = "PelisPlus",
        domain = "pelisplustv.online",
        kind = SourceKind.PELISPLUS,
        verified = true
    )

    /** Latanime: anime en español latino y subtitulado. Requiere DNS sin bloqueo. */
    val LATANIME = Source(
        id = "lat",
        label = "LAT",
        name = "Latanime",
        domain = "latanime.org",
        kind = SourceKind.HTML,
        searchPath = "/buscar?q=",
        detailPaths = listOf("/anime/"),
        verified = true
    )

    /** TioAnime: anime subtitulado (español). Búsqueda por directorio. */
    val TIOANIME = Source(
        id = "tio",
        label = "TIO",
        name = "TioAnime",
        domain = "tioanime.com",
        kind = SourceKind.HTML,
        searchPath = "/directorio?q=",
        detailPaths = listOf("/ver/"),
        verified = true
    )

    /** Pluto TV (servicio oficial gratuito): búsqueda por HTML y player en WebView. */
    val PLUTO = Source(
        id = "ptv",
        label = "PTV",
        name = "Pluto TV",
        domain = "pluto.tv",
        kind = SourceKind.HTML,
        searchPath = "/latam/search?q=",
        detailPaths = listOf("/latam/movies/", "/latam/shows/"),
        webPlayer = true,
        verified = true
    )

    /** Páginas comprobadas por HTML (rápidas: sin WebView). */
    val HTML_SOURCES = listOf(
        Source(
            "v1", "v1", "PelisPlus.to", "pelisplusto.fun", SourceKind.HTML,
            searchPath = "/?s=",
            detailPaths = listOf("/pelicula/", "/serie/"),
            verified = true
        ),
        Source(
            "v2", "v2", "Cuevana3", "icuevana3.org", SourceKind.HTML,
            searchPath = "/?s=",
            detailPaths = listOf("/peliculas/", "/series/"),
            verified = true
        ),
        Source(
            "v3", "v3", "Cuevana3V", "cuevana3v.pro", SourceKind.HTML,
            searchPath = "/explorar?s=",
            detailPaths = listOf("/pelicula/", "/serie/"),
            verified = true
        )
    )

    /** Pendientes de verificar (la red o el sitio no dejan leerlos todavía). */
    val PENDING_SOURCES = listOf(
        Source(
            "v4", "v4", "PelisPlus Lat", "pelisplus-lat.com", SourceKind.HTML,
            searchPath = "/?s=",
            detailPaths = listOf("/pelicula/", "/serie/")
        ),
        Source(
            "v5", "v5", "Cuevanar", "cue-vana3.org", SourceKind.HTML,
            searchPath = "/?s=",
            detailPaths = listOf("/pelicula/", "/serie/")
        )
    )

    /** Fuentes activas. */
    val all: List<Source> = listOf(PELISPLUS) + HTML_SOURCES + listOf(LATANIME, TIOANIME, PLUTO) + PENDING_SOURCES

    /** Páginas que de verdad se consultan al buscar (verificadas). */
    val searchable: List<Source> = all.filter { it.enabled && it.verified }

    fun byId(id: String?): Source? = id?.let { sourceId -> all.firstOrNull { it.id == sourceId } }

    fun byHost(host: String?): Source? {
        if (host.isNullOrBlank()) return null
        val clean = host.removePrefix("www.").lowercase()
        return all.firstOrNull { source ->
            val domain = source.domain.removePrefix("www.").lowercase()
            clean == domain || clean.endsWith(".$domain")
        }
    }

    fun labelOfHost(host: String?): String? = byHost(host)?.label
}
