package com.appsmarttechnology.vmoxplay

import com.appsmarttechnology.vmoxplay.data.catalog.HtmlSourceEngine
import com.appsmarttechnology.vmoxplay.data.catalog.Source
import com.appsmarttechnology.vmoxplay.data.catalog.SourceKind
import com.appsmarttechnology.vmoxplay.data.catalog.SourceRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprueba el parser HTML contra copias reales de las páginas de búsqueda
 * (guardadas en `src/test/resources`), sin depender de la red.
 */
class HtmlSourceEngineTest {

    private fun html(name: String): String =
        javaClass.classLoader!!.getResource(name)!!.readText()

    private fun expected(sourceId: String): Pair<String, String> =
        SourceRegistry.byId(sourceId)!!.let { it.id to it.label }

    @Test
    fun `pelisplusto devuelve resultados con etiqueta v1`() {
        val source = Source("v1", "v1", "PelisPlus.to", "pelisplusto.fun", SourceKind.HTML, detailPaths = listOf("/pelicula/", "/serie/"))
        val results = HtmlSourceEngine.parse(source, html("v1_pelisplusto.html"), "https://pelisplusto.fun/?s=madagascar")

        assertTrue("sin resultados para ${source.label}", results.isNotEmpty())
        assertTrue(results.all { it.sourceId == "v1" && it.sourceLabel == "v1" })
        assertTrue(results.any { it.title.contains("madagascar", ignoreCase = true) })
        assertNotNull(results.first().pageUrl)
    }

    @Test
    fun `icuevana3 devuelve resultados con etiqueta v2`() {
        val source = Source("v2", "v2", "Cuevana3", "icuevana3.org", SourceKind.HTML, detailPaths = listOf("/peliculas/", "/series/"))
        val results = HtmlSourceEngine.parse(source, html("v2_icuevana3.html"), "https://icuevana3.org/?s=madagascar")

        assertTrue("sin resultados para ${source.label}", results.isNotEmpty())
        assertTrue(results.all { it.sourceId == "v2" && it.sourceLabel == "v2" })
        assertTrue(results.any { it.title.contains("madagascar", ignoreCase = true) })
    }

    @Test
    fun `cuevana3v devuelve resultados con etiqueta v3`() {
        val source = SourceRegistry.byId("v3")!!
        val results = HtmlSourceEngine.parse(source, html("v3_cuevana3v.html"), "https://cuevana3v.pro/explorar?s=madagascar")

        assertTrue("sin resultados para ${source.label}", results.isNotEmpty())
        assertTrue(results.all { it.sourceId == "v3" && it.sourceLabel == "v3" })
        assertTrue(results.any { it.title.contains("madagascar", ignoreCase = true) })
    }
}
