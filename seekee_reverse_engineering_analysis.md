# Análisis de Ingeniería Inversa Detallado y Arquitectura: Aplicación SEEKEE (`com.enzo.paulo`)

> [!NOTE]
> Este documento contiene el análisis técnico completo de la arquitectura, conectividad, red de servidores, mecanismos de extracción multimedia de **SEEKEE** (v2.20.0) y la propuesta de arquitectura basada en librerías extractoras dinámicas sin servidor (estilo NewPipe/Cloudstream).

---

## 1. Ficha Técnica General
- **Nombre comercial**: SEEKEE / Buscari
- **Nombre de paquete (Package Name)**: `com.enzo.paulo`
- **Versión analizada**: `2.20.0` (VersionCode: `304`)
- **Target SDK**: Android 15 (API level 36) | **Min SDK**: API 24 (Android 7.0)
- **Arquitectura de Software**: Modular desacoplada mediante **ARouter** (`com.enzo.model_web`, `com.enzo.library_base`, `com.enzo.model_ai`, `com.enzo.model_adplugin`).

---

## 2. Resumen Ejecutivo de Arquitectura y Flujo

SEEKEE opera como un **agregador multimedia híbrido con motor de extracción (sniffing) de video local**. La aplicación **no aloja archivos de video en sus propios servidores de almacenamiento masivo**; en su lugar, utiliza un servidor backend de catálogo para ubicar páginas web externas y ejecuta un navegador embebido con inyección de código JavaScript para extraer los enlaces directos de los reproductores web.

```mermaid
flowchart TD
    subgraph "1. Servidores Backend SEEKEE"
        API[API Rest / Cluster SEEKEE] -->|Catálogo y URL de Página Web| APP[App SEEKEE en Teléfono]
        API -->|Reglas de Proxy / VPN| PROXY[Módulo Proxy/VPN]
    end

    subgraph "2. Dispositivo del Usuario (App Nativa)"
        APP -->|Abre en segundo plano| WV[CustomWebView - Engine Web]
        WV -->|Inyecta Scripts JS| JS[float_video.js / web_video_takeover.js]
        JS -->|Extrae URL .m3u8 / .mp4| JSB[Bridge JS: quan_function.postMessage]
        JSB --> PLAYER[Reproductor Nativo ExoPlayer]
    end

    subgraph "3. Servidores Externos de Terceros"
        PLAYER -->|Conexión DIRECTA de Streaming| CDN[CDN / Servidor Externo de la Película]
        CDN -->|Transmisión de Video HD/4K| PLAYER
    end
```

---

## 3. Infraestructura y Red de Servidores

| Tipo de Servidor | Propietario | Cantidad | Función Principal |
| :--- | :--- | :--- | :--- |
| **Servidores API / Backend** | SEEKEE | 1 Cluster principal (con CDN/Load Balancer) | Provee catálogo, búsquedas, tendencias, respuestas A2UI e inteligencia artificial (`com.enzo.model_ai`). |
| **Nodos Proxy / VPN** | SEEKEE / Proveedores | Múltiples nodos regionales dinámicos | Redirigen peticiones de red si una página web de películas está bloqueada en el país del usuario (`VpnRouteRuleDto`). |
| **Servidores de Hosting de Video** | Páginas externas (Terceros) | Cientos / Ilimitados (Global) | Alojan los archivos `.mp4` / `.m3u8` reales (ej. 123movies, Google Drive, Akamai, Cloudflare). |

---

## 4. Ciclo de Vida de Conexión al Reproducir una Película

Cuando el usuario selecciona y reproduce un contenido en SEEKEE, la conexión se ejecuta en **3 fases bien definidas**:

### Fase 1: Consulta de Metadatos y Catálogo (Servidor Backend SEEKEE)
1. El teléfono envía una petición HTTP REST a la API de SEEKEE (`com.enzo.library_base.api`).
2. El servidor responde con los metadatos de la película y la URL de la página web de terceros donde se aloja el reproductor (`SourcePageUrlResp`).

### Fase 2: Navegación Invisible y Extracción Local (App en el Teléfono)
1. La app crea una instancia de `CustomWebView` en memoria.
2. Si el sitio web requiere evasión de geobloqueo, activa el módulo `BrowserProxy` (`com.enzo.model_web.proxy`).
3. El WebView carga la página web del tercero e inyecta localmente los scripts de extracción (`assets/float_video.js` y `assets/web_video_takeover.js`).
4. El script intercepta las etiquetas HTML `<video>` y las peticiones `fetch`/`XHR`, pausa la reproducción web e identifica el stream real (`.m3u8` o `.mp4`).
5. El script envía la URL extraída al código Kotlin/Java mediante la interfaz nativa `quan_function.postMessage`.

### Fase 3: Transmisión Directa del Video (Teléfono <---> Servidor de Terceros)
1. La app entrega la URL extraída al reproductor nativo `ExoPlayer`.
2. **La conexión de video es DIRECTA entre el teléfono del usuario y el servidor/CDN del tercero**.
3. ExoPlayer simula encabezados HTTP (`Referer` y `User-Agent`) para pasar desapercibido ante la CDN del tercero.
4. *Ventaja*: SEEKEE no gasta ancho de banda ni almacenamiento masivo de video en sus servidores.

---

## 5. Componentes de Software Clave e Ingeniería de Extracción

### A. Motor de Sniffing y JS Bridge
- `assets/float_video.js`: Desactiva la reproducción por defecto en el WebView, silencia el video web y notifica clics o eventos de reproducción hacia la app nativa.
- `assets/web_video_takeover.js` & `assets/web_video_takeover_start.js`: Administra la comunicación de fotogramas e intercepción de objetos de medios.
- `assets/reader/site-adapters.js`: Contiene limpiadores de HTML y adaptadores para eliminar publicidad e integrar texto de sitios de entretenimiento.

### B. Módulo Proxy / VPN Integrado
- Ubicación: `com.enzo.model_web.proxy`
- Clases principales: `BrowserProxy`, `VpnSessionController`, `VpnRouteRuleDto`.
- Función: Permite enrutar el tráfico de navegación a través de nodos proxy administrados cuando los servidores web de origen aplican bloqueos por región IP.

### C. Motor de Renderizado A2UI
- Archivo: `assets/a2ui/seekee-catalog.json`
- Función: Especificación de UI declarativa que permite al servidor de SEEKEE alterar la apariencia de las fichas, episodios y tarjetas de películas dinámicamente.

### D. Reproducción y Gestor de Descargas
- Reproductor: ExoPlayer / Media3 para soporte HLS (`.m3u8`), DASH y MP4.
- Gestor de descargas: `OkDownload` (`com.liulishuo.okdownload`) para descarga multihilo de streams capturados.

---

## 6. Alternativa de Arquitectura para tu App (Estilo NewPipe / Cloudstream)

Si deseas crear tu propia app similar (**VMOX PLAY**) sin necesidad de depender de servidores backend propios ni pagar costos de hosting, puedes implementar una **Librería Extractor Dinámica en Cliente**:

```mermaid
flowchart LR
    A[App Android Nativa] -->|1. Busca en sitios de películas| B[Librería Extractor local Jsoup/OkHttp]
    B -->|2. Parsea HTML / JSON del sitio web| C[Páginas / Sitios Web Externos]
    C -->|3. Retorna código de la página| B
    B -->|4. Extrae URL del stream .m3u8 / .mp4| A
    A -->|5. Reproducción nativa| D[ExoPlayer / Media3]
```

### ¿Cómo actualizar los extractores sin actualizar el APK?

Para solucionar el problema de que los sitios web cambien su código HTML sin obligar al usuario a actualizar la app desde la tienda:

1. **Motor de Plugins/Extensiones en JS/JSON (Estilo Cloudstream)**:
   - La app incluye un ejecutor JavaScript (ej. QuickJS o V8).
   - Las reglas de cada sitio de películas se guardan en pequeños archivos `.js` o `.json` alojados en GitHub/CDN.
   - Al abrir la app, esta descarga silenciosamente la última versión de las extensiones (archivos de ~10 KB) y las ejecuta en memoria.

2. **Carga Dinámica DEX (`DexClassLoader`)**:
   - Compilas los extractores en un archivo `.dex` / `.jar` independiente.
   - La app descarga el archivo `.dex` actualizado desde un repositorio o servidor estático y lo ejecuta mediante `DexClassLoader`.

---

## 7. Tabla Comparativa: SEEKEE vs. Tu App (Estilo NewPipe/Cloudstream)

| Característica | SEEKEE (Servidor + CustomWebView) | Tu App (Librería Extractor Dinámica) |
| :--- | :--- | :--- |
| **Búsqueda / Catálogo** | Servidor Backend propio de SEEKEE | **Librería local en el teléfono (Jsoup/OkHttp)** |
| **Costo de Servidores** | Medio / Alto (requiere mantenimiento) | **$0 (100% ejecutable localmente)** |
| **Velocidad de Extracción** | Lenta (Carga WebView completo con recursos) | **Ultra rápida (Peticiones HTTP directas)** |
| **Actualización sin APK** | Modifican su servidor | **Descarga de Plugins JS/JSON al iniciar la app** |
| **Privacidad** | Mediana | **Alta (No hay servidor intermedio)** |

---

## 8. Conclusión
SEEKEE opera como un **buscador/catálogo centralizado en su servidor backend, mientras que la extracción y reproducción del video se realizan de forma local en el dispositivo del usuario directamente con las CDNs de terceros**.

Para el desarrollo de tu app (**VMOX PLAY**), la arquitectura basada en **Librería Extractor Dinámica (estilo NewPipe/Cloudstream)** es la más eficiente, económica ($0 costos de servidor) y escalable.
