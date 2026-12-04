package com.appsmarttechnology.vmoxplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpSearchEngineTest {

    private val html = """
        <html><body>
          <div class="module">
            <a href="/pelicula/madagascar-3-los-fugitivos-2012/" title="Madagascar 3: Los Fugitivos (2012)">
              <img data-src="https://cdn.example.com/madagascar3.jpg" alt="Madagascar 3" />
            </a>
            <a href="/serie/breaking-bad/" title="Breaking Bad">
              <img src="https://cdn.example.com/breaking.jpg" alt="Breaking Bad" />
            </a>
            <a href="/pelicula/madagascar-3-los-fugitivos-2012/">
              <img data-src="https://cdn.example.com/madagascar3.jpg" alt="Duplicado" />
            </a>
            <a href="/genero/animacion/">Animación</a>
          </div>
        </body></html>
    """.trimIndent()

    @Test
    fun `extrae solo fichas de pelicula y serie sin duplicados`() {
        val results = HttpSearchEngine.parse(html, "https://pelisplustv.online/?s=madagascar")

        assertEquals(2, results.size)
        assertEquals("Madagascar 3: Los Fugitivos (2012)", results[0].title)
        assertEquals("https://pelisplustv.online/pelicula/madagascar-3-los-fugitivos-2012/", results[0].pageUrl)
        assertEquals("2012", results[0].year)
        assertEquals("Película", results[0].kind)
        assertEquals("https://cdn.example.com/madagascar3.jpg", results[0].posterUrl)

        assertEquals("Breaking Bad", results[1].title)
        assertEquals("Serie", results[1].kind)
        assertEquals("https://cdn.example.com/breaking.jpg", results[1].posterUrl)
    }

    @Test
    fun `devuelve lista vacia cuando no hay fichas`() {
        val results = HttpSearchEngine.parse("<html><body><p>Nada</p></body></html>", "https://pelisplustv.online/")
        assertTrue(results.isEmpty())
    }
}
