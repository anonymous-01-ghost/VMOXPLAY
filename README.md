# VMOX PLAY

Aplicación Android (Kotlin) que busca películas y series en la web y las reproduce en un
reproductor nativo propio (AndroidX Media3 / ExoPlayer), evitando redirecciones, anuncios y
ventanas emergentes.

## Cómo funciona

1. **Portada** (`MainActivity`) con cuatro pestañas:
   - **Películas** y **Series**: catálogo paginado desde la API del sitio; al llegar al final
     de la lista se carga la página siguiente. El buscador filtra dentro de la pestaña activa.
   - **Descargas**: vídeos disponibles sin conexión, con progreso y opción de borrar.
   - **Mi lista**: favoritos guardados y carrusel **Continuar viendo** con el historial.
2. **Buscador**: usa, en este orden:
   - `CatalogApi`: API REST del sitio (`/api/rest/v1/search?q=...`), rápida y fiable.
   - `HttpSearchEngine`: descarga el HTML con OkHttp y lo interpreta con Jsoup.
   - `DomSearchEngine`: carga la búsqueda en un WebView real y extrae los resultados del DOM.
3. **Ficha** (`DetailActivity`):
   - Película: fondo, póster, metadatos, géneros, sinopsis, reparto, botón de reproducción
     (que pasa a ser *Reanudar desde mm:ss* si hay progreso) y botón ☆ para favoritos.
   - Serie: selector de temporadas y listado de episodios con su propio enlace de reproductor.
4. **Reproductor** (`PlayerActivity`):
   - Resuelve la página del reproductor incrustado (`/api/rest/v1/content/{kind}/{slug}`) o usa
     directamente el enlace del episodio o la descarga.
   - Carga la página en un WebView invisible (1×1). El player rechaza peticiones sin `Referer`
     de la web, así que el documento se descarga con OkHttp con las cabeceras correctas y se le
     sirve al WebView; después sigue el iframe incrustado si lo hay.
   - **Pesca** la URL real del vídeo (`.m3u8` / `.mp4` / `.mpd`) interceptando las peticiones
     (`shouldInterceptRequest`) y con un script que engancha `<video>`, `HTMLMediaElement.src`,
     `MutationObserver` e iframes.
   - Reproduce en ExoPlayer con `User-Agent`, `Referer`, `Origin` y cookies para evitar el **403**.
   - Vacía el WebView al empezar la reproducción para que no suene nada por detrás.
   - Al terminar un episodio, **reproduce el siguiente automáticamente** con cuenta atrás de 5 s
     (se puede cancelar tocando el aviso).

## Controles del reproductor

| Herramienta | Qué hace |
|---|---|
| **Calidad** | Lista las resoluciones del stream (`Auto`, `720p`, `480p`…) y fija la elegida |
| **Velocidad** | 0.5×, 0.75×, 1×, 1.25×, 1.5× y 2×; se recuerda entre sesiones |
| **Subs** | Activa o desactiva los subtítulos incrustados en el stream |
| **⛶ Pantalla completa** | Gira a horizontal, oculta las barras y llena la pantalla (zoom) |
| **⤓ Descargar** | Guarda el vídeo (la variante de menor peso) para verlo sin conexión |
| **PiP** | Ventana flotante; también entra sola al salir de la app mientras reproduce |

El progreso se guarda cada 5 segundos y al salir; la ficha y "Mi lista" permiten reanudar.

## Descargas sin conexión

- `DownloadStore` usa el gestor de descargas de Media3 con una caché propia en
  `Android/data/<paquete>/files/offline_media`.
- Al descargar un HLS se elige la variante de menor bitrate para que ocupe menos.
- La reproducción pasa por `CacheDataSource`, así que un vídeo descargado se ve sin red.
- Las descargas se reanudan al volver a abrir la app (no hay servicio en segundo plano).

## Estructura

```text
app/src/main/java/com/appsmarttechnology/vmoxplay/
├── MainActivity.kt              · portada con pestañas, búsqueda, favoritos y descargas
├── DetailActivity.kt            · ficha con temporadas, episodios y favoritos
├── PlayerActivity.kt            · sniffer, ExoPlayer, calidad, subs, descarga, PiP y pantalla completa
├── data/
│   ├── SourceConfig.kt          · dominio de la fuente, User-Agent y cabeceras
│   ├── CatalogApi.kt            · API REST (búsqueda, catálogo paginado, fichas, episodios)
│   ├── CatalogPage.kt           · página de catálogo + siguiente página
│   ├── HttpSearchEngine.kt      · respaldo HTML + Jsoup
│   ├── DomSearchEngine.kt       · respaldo WebView + DOM
│   ├── HistoryStore.kt          · historial local con progreso
│   ├── FavoritesStore.kt        · favoritos locales
│   ├── DownloadStore.kt         · descargas offline (Media3) y caché de reproducción
│   ├── TitleDetails.kt          · modelo de ficha
│   ├── EpisodeItem.kt           · modelo de episodio
│   └── SearchResult.kt
└── ui/
    ├── MovieAdapter.kt          · cuadrícula del catálogo/resultados
    ├── HistoryAdapter.kt        · carrusel "Continuar viendo"
    ├── DownloadAdapter.kt       · lista de descargas con progreso
    └── TimeText.kt              · formato de tiempos
```

## Configuración de la fuente

Todo el dominio vive en `data/SourceConfig.kt` (`BASE_URL`). Si el sitio cambia de dominio,
solo hay que actualizar esa constante.

## Compilar

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Estado y limitaciones conocidas

- Verificado en emulador Android 14: pestañas con catálogo paginado, búsqueda, fichas de película
  y serie, favoritos, episodios, reproducción con ExoPlayer, calidad, velocidad, subtítulos,
  pantalla completa horizontal, PiP, historial con reanudación, autosiguiente de episodios,
  descarga completa (627 MB) y **reproducción sin conexión** con la red desactivada.
- Las descargas solo guardan la variante de menor calidad del stream.
- Si el sistema mata la app durante una descarga, se reanuda al abrirla de nuevo.
- Los subtítulos dependen de que el stream los incluya.
- Si el sitio cambia su API, su HTML o su player, la app puede dejar de encontrar el vídeo.
- Los enlaces de vídeo caducan en horas: no se guardan, se pescan en cada reproducción.

## Aviso

La app no aloja contenido: consulta fuentes externas. El uso del catálogo y de los enlaces
depende de las condiciones de cada sitio y de la legislación aplicable; úsala solo con
contenido autorizado.
