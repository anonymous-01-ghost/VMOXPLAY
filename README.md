# VMOX PLAY

Aplicación Android (Kotlin) que busca películas y series en la web y las reproduce en un
reproductor nativo propio (AndroidX Media3 / ExoPlayer), evitando redirecciones, anuncios y
ventanas emergentes.

## Cómo funciona

1. **Buscador** (`MainActivity`): el usuario escribe un título. La búsqueda usa, en este orden:
   - `CatalogApi`: API REST del sitio (`/api/rest/v1/search?q=...`), rápida y fiable.
   - `HttpSearchEngine`: descarga el HTML con OkHttp y lo interpreta con Jsoup (por si el sitio
     vuelve a renderizar en servidor).
   - `DomSearchEngine`: carga la búsqueda en un WebView real y extrae los resultados del DOM.
   - Además muestra **Continuar viendo** con el historial local (póster, capítulo y progreso).
2. **Ficha** (`DetailActivity`):
   - Película: fondo, póster, metadatos, géneros, sinopsis, reparto y botón de reproducción
     (que pasa a ser *Reanudar desde mm:ss* si hay progreso guardado).
   - Serie: selector de temporadas y listado de episodios (miniatura, título, duración y sinopsis);
     cada episodio trae su propio enlace de reproductor.
3. **Reproductor** (`PlayerActivity`):
   - Resuelve la página del reproductor incrustado de la ficha (`/api/rest/v1/content/{kind}/{slug}`)
     o usa directamente el enlace del episodio.
   - Carga esa página en un WebView invisible (1×1). El player rechaza peticiones sin `Referer`
     de la web, así que el documento se descarga con OkHttp con las cabeceras correctas y se le
     sirve al WebView.
   - Sigue un iframe incrustado si lo hay.
   - **Pesca** la URL real del vídeo (`.m3u8` / `.mp4` / `.mpd`) interceptando las peticiones
     (`shouldInterceptRequest`) y con un pequeño script que engancha `<video>`, `HTMLMediaElement.src`,
     `MutationObserver` e iframes.
   - Reproduce en ExoPlayer con `User-Agent`, `Referer`, `Origin` y cookies para evitar el **403**.
   - Vacía el WebView al empezar la reproducción para que no suene nada por detrás.

## Controles del reproductor

| Herramienta | Qué hace |
|---|---|
| **Calidad** | Lista las resoluciones disponibles en el stream (`Auto`, `1080p`, `720p`…) y fija la elegida |
| **Velocidad** | 0.5×, 0.75×, 1×, 1.25×, 1.5× y 2×; se recuerda entre sesiones |
| **Orientación** | Ciclo automático → horizontal → vertical (se suelta al entrar en PiP) |
| **PiP** | Ventana flotante; también entra sola al salir de la app mientras reproduce |

El progreso se guarda cada 5 segundos y al salir, y la ficha ofrece reanudar donde se quedó.

## Estructura

```text
app/src/main/java/com/appsmarttechnology/vmoxplay/
├── MainActivity.kt              · buscador + "Continuar viendo"
├── DetailActivity.kt            · ficha de película/serie con temporadas y episodios
├── PlayerActivity.kt            · WebView invisible, sniffer, ExoPlayer y ajustes
├── data/
│   ├── SourceConfig.kt          · dominio de la fuente y User-Agent
│   ├── CatalogApi.kt            · API REST (búsqueda, fichas, episodios, player_url)
│   ├── HttpSearchEngine.kt      · respaldo HTML + Jsoup
│   ├── DomSearchEngine.kt       · respaldo WebView + DOM
│   ├── HistoryStore.kt          · historial local con progreso
│   ├── TitleDetails.kt          · modelo de ficha
│   ├── EpisodeItem.kt           · modelo de episodio
│   └── SearchResult.kt
└── ui/
    ├── MovieAdapter.kt          · cuadrícula de resultados
    ├── HistoryAdapter.kt        · carrusel de historial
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

- Verificado en emulador Android 14: búsqueda con pósters, fichas de película y serie, listado de
  episodios, reproducción del `master.m3u8` con ExoPlayer, cambio de calidad y velocidad,
  orientación bloqueada, ventana flotante (PiP) e historial con reanudación.
- Si el sitio cambia su API, su HTML o su player, la app puede dejar de encontrar el vídeo.
- Los enlaces de vídeo caducan en horas: no se guardan, se pescan en cada reproducción.
- Algunos episodios pueden estar marcados como no disponibles por el propio sitio.

## Aviso

La app no aloja contenido: consulta fuentes externas. El uso del catálogo y de los enlaces
depende de las condiciones de cada sitio y de la legislación aplicable; úsala solo con
contenido autorizado.
