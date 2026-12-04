# VMOX PLAY

Aplicación Android (Kotlin) que busca películas en la web y las reproduce en un
reproductor nativo propio (AndroidX Media3 / ExoPlayer), evitando redirecciones,
anuncios y ventanas emergentes.

## Cómo funciona

1. **Buscador** (`MainActivity`): el usuario escribe un título. La búsqueda usa, en este orden:
   - `CatalogApi`: API REST del sitio (`/api/rest/v1/search?q=...`), rápida y fiable.
   - `HttpSearchEngine`: descarga el HTML con OkHttp y lo interpreta con Jsoup (por si el sitio
     vuelve a renderizar en servidor).
   - `DomSearchEngine`: carga la búsqueda en un WebView real y extrae los resultados del DOM.
2. **Resultados**: cuadrícula con póster (Coil), título, año y tipo.
3. **Reproductor** (`PlayerActivity`):
   - Resuelve la página del reproductor incrustado de la ficha (`/api/rest/v1/content/{kind}/{slug}`).
   - Carga esa página en un WebView invisible (1×1). El player rechaza peticiones sin `Referer`
     de la web, así que el documento se descarga con OkHttp con las cabeceras correctas y se le
     sirve al WebView.
   - Sigue un iframe incrustado si lo hay.
   - **Pesca** la URL real del vídeo (`.m3u8` / `.mp4` / `.mpd`) interceptando las peticiones
     (`shouldInterceptRequest`) y con un pequeño script que engancha `<video>`, `HTMLMediaElement.src`,
     `MutationObserver` e iframes.
   - Reproduce en ExoPlayer con `User-Agent`, `Referer`, `Origin` y cookies para evitar el **403**.
   - Vacía el WebView al empezar la reproducción para que no suene nada por detrás.

## Estructura

```text
app/src/main/java/com/appsmarttechnology/vmoxplay/
├── MainActivity.kt              · buscador + cuadrícula de resultados
├── PlayerActivity.kt            · WebView invisible + sniffer + ExoPlayer
├── data/
│   ├── SourceConfig.kt          · dominio de la fuente y User-Agent
│   ├── CatalogApi.kt            · API REST (búsqueda y player_url)
│   ├── HttpSearchEngine.kt      · respaldo HTML + Jsoup
│   ├── DomSearchEngine.kt       · respaldo WebView + DOM
│   └── SearchResult.kt
└── ui/MovieAdapter.kt           · adaptador de la cuadrícula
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

- Verificado en emulador Android 14: búsqueda real con pósters y reproducción nativa de un
  `master.m3u8` con ExoPlayer.
- **Series**: la API no expone `player_url` para series; hay que elegir un episodio, algo que
  aún no está implementado. La app muestra el aviso y ofrece abrir la ficha en el navegador.
- Si el sitio cambia su HTML, sus selectores o el formato del player, el sniffer puede dejar de
  encontrar el vídeo; el panel de error permite recargar o abrir en el navegador.
- Los enlaces de vídeo caducan en horas: no se guardan, se pescan en cada reproducción.

## Aviso

La app no aloja contenido: consulta fuentes externas. El uso del catálogo y de los enlaces
depende de las condiciones de cada sitio y de la legislación aplicable; úsala solo con
contenido autorizado.
