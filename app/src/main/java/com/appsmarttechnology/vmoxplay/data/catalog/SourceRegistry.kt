package com.appsmarttechnology.vmoxplay.data.catalog

/** Plataforma de la que proviene una fuente. */
enum class SourceKind { PELISPLUS, NEXTJS }

/**
 * Una página/servidor de contenido.
 *
 * El identificador se usa en la base local y en la etiqueta que se muestra en las
 * tarjetas de resultados (P1, v1, v2…).
 */
data class Source(
    val id: String,
    val label: String,
    val name: String,
    val domain: String,
    val kind: SourceKind,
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
        kind = SourceKind.PELISPLUS
    )

    /** Páginas adicionales (plataforma Next.js). Aún sin proveedor implementado. */
    val NEXTJS_SOURCES = listOf(
        Source("v1", "v1", "321MoviesFree", "ww20.321moviesfree.com", SourceKind.NEXTJS),
        Source("v2", "v2", "PeliculaPlay", "peliculaplay.com", SourceKind.NEXTJS),
        Source("v3", "v3", "123Pelicula", "ver.123pelicula.com", SourceKind.NEXTJS),
        Source("v4", "v4", "Cuevana4BR", "es.cuevana4br.com", SourceKind.NEXTJS),
        Source("v5", "v5", "123FlmsFree", "ww1.123flmsfree.com", SourceKind.NEXTJS),
        Source("v6", "v6", "DramasFree", "www3.dramasfree.com", SourceKind.NEXTJS),
        Source("v7", "v7", "PlaysPelis", "video.playspelis.com", SourceKind.NEXTJS),
        Source("v8", "v8", "Cuevana19", "play.cuevana19.com", SourceKind.NEXTJS),
        Source("v9", "v9", "SoloLatino", "latino.solo-latino.com", SourceKind.NEXTJS)
    )

    /** Fuentes activas: la original + las que se vayan verificando. */
    val all: List<Source> = listOf(PELISPLUS) + NEXTJS_SOURCES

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
