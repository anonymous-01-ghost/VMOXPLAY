# VMOX PLAY — Plan de desarrollo y estructura

> Estado: Etapa 1 en desarrollo. UI, búsqueda local, filtros, favoritos, historial, ajustes, repositorios desacoplados y pantalla Media3 con clip técnico de demostración implementados. Compilación completa, pruebas CI y APK aún no validadas.  
> Orden acordado: primero terminar la aplicación Android; después crear la librería independiente y conectarla como dependencia.  
> Restricción de infraestructura: VMOX PLAY no tendrá backend ni servidores propios para alojar catálogo o vídeo.

## 1. Objetivo

Desarrollar una aplicación Android para descubrir películas y series, consultar sus fichas, explorar temporadas y episodios y reproducir contenido dentro de la propia aplicación.

La búsqueda y obtención de fuentes se implementará posteriormente en una librería independiente, distribuida como dependencia Gradle y conectada a la aplicación una vez que la APK base esté terminada.

La librería no se creará como módulo local de este repositorio durante la primera etapa.

## 2. Decisiones de arquitectura

1. **Aplicación primero:** la primera fase se concentra en la APK, su interfaz, navegación, experiencia de catálogo y reproductor.
2. **Librería después:** VMOX Library tendrá su propio repositorio, ciclo de versiones y distribución como dependencia.
3. **Sin backend propio:** no se desarrollará una API central ni infraestructura propia para almacenar o retransmitir películas.
4. **Conexiones externas:** la futura librería se conectará directamente a fuentes externas compatibles y autorizadas. Los servicios externos pueden tener su propia infraestructura.
5. **Reproducción nativa:** Media3/ExoPlayer será la base del reproductor Android, sujeto a compatibilidad con los formatos y condiciones de cada fuente.
6. **Integración desacoplada:** la aplicación consumirá contratos/interfaces estables para que la librería pueda incorporarse sin rehacer la interfaz.
7. **Fuentes permitidas:** solo se implementarán integraciones con contenido cuya consulta y reproducción estén autorizadas. No se diseñarán mecanismos para eludir DRM, autenticación, controles de acceso o restricciones geográficas.

## 3. Alcance por etapas

### Etapa 1 — Construcción de la aplicación Android (prioridad actual)

**Objetivo:** terminar una APK base sólida antes de comenzar la librería.

- [ ] Revisar y estabilizar la configuración actual de Gradle, AGP, Kotlin y SDK.
- [ ] Definir identidad visual, tema, tipografía, colores y componentes reutilizables.
- [x] Construir pantalla principal y navegación inicial.
- [x] Implementar pantalla de búsqueda local y estado sin resultados. Pendientes los estados de carga y error para fuentes reales.
- [x] Diseñar catálogo y secciones de descubrimiento con datos de demostración claramente identificados.
- [x] Crear ficha inicial de película con datos de demostración.
- [x] Crear ficha inicial de serie, selector de temporadas y listado de episodios de demostración.
- [ ] Implementar detalles de contenido: sinopsis, año, duración, géneros y arte gráfico cuando exista información disponible.
- [x] Integrar reproductor Media3 con un clip técnico de demostración atribuido.
- [ ] Añadir controles, estados de reproducción, orientación y manejo del ciclo de vida.
- [x] Crear favoritos e historial local persistentes.
- [x] Crear ajustes y guardar preferencias locales.
- [ ] Añadir estados vacíos, errores, accesibilidad y adaptación a distintos tamaños de pantalla.
- [x] Escribir pruebas unitarias para filtros, búsqueda y repositorios. Pendiente ejecutarlas y añadir pruebas de interfaz.
- [ ] Generar APK de prueba y validar instalación, navegación y reproducción de prueba.

**Límite de esta etapa:** no se simulará una búsqueda real de fuentes externas. Hasta que exista VMOX Library, la interfaz utilizará datos locales/de demostración y el reproductor utilizará únicamente recursos de prueba autorizados. La app no debe presentar esos datos como un catálogo real conectado.

### Etapa 2 — Diseño y desarrollo de VMOX Library (repositorio independiente)

Se iniciará solo después de completar y validar la APK base.

- [ ] Crear un repositorio independiente para VMOX Library.
- [ ] Definir API pública, modelos y contratos de búsqueda.
- [ ] Diseñar arquitectura de adaptadores para fuentes externas.
- [ ] Implementar búsqueda y normalización de resultados en fuentes autorizadas.
- [ ] Implementar obtención de opciones de reproducción compatibles y autorizadas.
- [ ] Añadir cancelación, timeouts, reintentos controlados y errores tipados.
- [ ] Añadir pruebas unitarias y pruebas de integración por adaptador.
- [ ] Definir versionado semántico y compatibilidad.
- [ ] Preparar publicación de artefactos Maven/Gradle en un repositorio de paquetes.
- [ ] Documentar instalación, configuración y uso.

**La librería será externa:** no se copiará su código fuente dentro del repositorio de la aplicación. VMOX PLAY la consumirá mediante una coordenada de dependencia versionada.

### Etapa 3 — Integración de la librería en VMOX PLAY

- [ ] Incorporar la dependencia publicada de VMOX Library.
- [ ] Implementar el adaptador de la capa de datos de la app hacia la API pública de la librería.
- [ ] Sustituir progresivamente los datos de demostración por resultados reales autorizados.
- [ ] Conectar búsqueda, ficha y selección de fuente.
- [ ] Entregar al reproductor únicamente opciones compatibles y autorizadas.
- [ ] Verificar errores de red, fuente no disponible, formato incompatible y cancelación.
- [ ] Validar que la interfaz no dependa de detalles internos de los extractores.
- [ ] Generar APK integrada y ejecutar pruebas completas.

### Etapa 4 — Estabilización y publicación

- [ ] Pruebas en dispositivos Android reales.
- [ ] Revisión de consumo de memoria, batería y red.
- [ ] Revisión de permisos, privacidad y seguridad.
- [ ] Revisión de licencias, derechos y condiciones de uso de cada fuente.
- [ ] Pruebas de regresión.
- [ ] Preparar versión release y documentación de publicación.

## 4. Estructura inicial del repositorio VMOXPLAY

La siguiente es la estructura objetivo de la aplicación durante la Etapa 1. No implica crear ahora módulos de librería independientes dentro de este repositorio.

```text
VMOXPLAY/
├── app/
│   └── src/
│       ├── main/
│       │   ├── java/com/appsmarttechnology/vmoxplay/
│       │   │   ├── MainActivity.kt
│       │   │   ├── VMOXPlayApp.kt
│       │   │   ├── navigation/
│       │   │   │   ├── AppNavHost.kt
│       │   │   │   └── Screen.kt
│       │   │   ├── core/
│       │   │   │   ├── common/
│       │   │   │   ├── designsystem/
│       │   │   │   └── model/
│       │   │   ├── feature/
│       │   │   │   ├── home/
│       │   │   │   ├── search/
│       │   │   │   ├── catalog/
│       │   │   │   ├── details/
│       │   │   │   ├── series/
│       │   │   │   ├── player/
│       │   │   │   ├── favorites/
│       │   │   │   ├── history/
│       │   │   │   └── settings/
│       │   │   ├── data/
│       │   │   │   ├── demo/
│       │   │   │   ├── repository/
│       │   │   │   └── local/
│       │   │   └── integration/
│       │   │       └── library/
│       │   │           └── VMOX Library se conectará aquí en Etapa 3
│       │   ├── res/
│       │   └── AndroidManifest.xml
│       ├── test/
│       └── androidTest/
├── gradle/
│   └── libs.versions.toml
├── build.gradle.kts
├── settings.gradle.kts
├── app/build.gradle.kts
├── seekee_reverse_engineering_analysis.md
└── VMOX_PLAY_PLAN_AND_STRUCTURE.md
```

La carpeta `integration/library` representa el punto de integración futuro; no contendrá todavía el código de la librería ni una dependencia ficticia.

## 5. Estructura futura del repositorio independiente VMOX Library

Esta estructura se creará en otro repositorio cuando comience la Etapa 2. Es una propuesta inicial, pendiente de concretar según la API pública:

```text
VMOX-Library/
├── library/
│   └── src/
│       ├── main/
│       │   └── kotlin/
│       │       └── .../
│       └── test/
├── samples/
├── docs/
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

La librería tendrá una API pública pequeña y estable. Los adaptadores y detalles de cada fuente permanecerán internos siempre que sea posible.

## 6. Contrato de integración previsto

La aplicación deberá depender de abstracciones, no de implementaciones concretas de cada fuente.

Responsabilidades conceptuales:

- **Search:** recibe una consulta y devuelve resultados normalizados.
- **Catalog:** entrega metadatos de películas, series, temporadas y episodios cuando estén disponibles.
- **Sources:** representa las opciones de fuentes autorizadas asociadas a un contenido.
- **Playback:** entrega al reproductor una opción compatible, con los metadatos técnicos necesarios y permitidos.
- **Errors:** comunica errores tipados, cancelación y ausencia de resultados.

Los nombres definitivos, tipos Kotlin y firmas se decidirán al diseñar la API de VMOX Library; no se fijan implementaciones prematuras en la APK.

## 7. Criterios para considerar terminada cada etapa

### Etapa 1 terminada cuando

- La APK instala y abre correctamente.
- La navegación principal está completa.
- Las pantallas de película y serie funcionan con datos de demostración.
- El reproductor reproduce un recurso de prueba autorizado.
- Favoritos e historial persisten localmente.
- Los estados de carga, vacío y error están implementados.
- Las pruebas principales pasan.
- La estructura está preparada para integrar la librería sin reescribir las pantallas.

### Etapa 2 terminada cuando

- La librería se construye y publica independientemente.
- Su API está documentada y versionada.
- Los adaptadores implementados pasan sus pruebas.
- Solo se conectan fuentes autorizadas y compatibles.

### Etapa 3 terminada cuando

- La app resuelve búsquedas mediante la dependencia publicada.
- Los resultados se muestran correctamente.
- Las opciones compatibles se pueden enviar al reproductor.
- Los errores y estados de fuente se manejan sin bloquear la app.

## 8. Reglas de trabajo del proyecto

- Mantener separada la aplicación de la futura librería.
- No crear servidores propios para catálogo, almacenamiento o retransmisión.
- No añadir dependencias sin revisar compatibilidad con las versiones actuales del proyecto.
- No reemplazar componentes funcionales sin necesidad.
- Mantener los cambios pequeños, verificables y compilables.
- Actualizar este documento cuando se aprueben cambios de alcance o arquitectura.
- No marcar una etapa como terminada sin ejecutar y verificar sus criterios de aceptación.

## 9. Próximo paso

Continuar la Etapa 1: completar los estados de búsqueda, preferencias y pantallas de detalle; integrar el reproductor Media3 con un recurso de prueba autorizado; ejecutar pruebas y compilar/validar la APK. La creación de VMOX Library queda expresamente aplazada hasta que la APK base esté terminada.


## 10. Avance de implementación — 2 de diciembre de 2026

La Etapa 1 continúa en desarrollo. En la rama `main` ya se han incorporado:

- Pantalla principal con identidad visual VMOX PLAY y navegación inferior.
- Catálogo local ficticio separado en `data/demo/DemoCatalog.kt`, con películas y series diferenciadas.
- Modelo `CatalogTitle` independiente en `data/model/CatalogTitle.kt`.
- Búsqueda local por título, género y tipo.
- Filtros de catálogo reutilizables para Todo, Películas, Series y géneros.
- Fichas de detalle de demostración.
- Favoritos persistentes en preferencias locales del dispositivo.
- Historial local de fichas consultadas, con opción para borrarlo.
- Pruebas unitarias para los filtros del catálogo.
- Flujo de GitHub Actions añadido para ejecutar pruebas, compilar la APK debug y publicar el artefacto de compilación.

**No verificado todavía:** no se ha confirmado una compilación exitosa ni la ejecución satisfactoria de las pruebas. La automatización se acaba de incorporar y necesita completar su primera ejecución en GitHub Actions. La reproducción integrada, ficha completa de serie/temporadas/episodios, ajustes y validación en un dispositivo siguen pendientes.

El siguiente bloque de trabajo debe completar los flujos de detalle de películas y series, y posteriormente integrar un reproductor de prueba con Media3 usando únicamente un recurso autorizado. VMOX Library continúa aplazada hasta terminar y validar la APK base.


## 11. Ampliación de fichas de series — 2 de diciembre de 2026

Se añadió una estructura de demostración independiente para temporadas y episodios en `data/demo/DemoSeries.kt`. Las fichas de series muestran un selector de temporada y el listado de episodios correspondiente; cada episodio presenta número, título, duración de ejemplo y descripción ficticia. Las fichas consumen ahora el campo de sinopsis del modelo.

Estos datos siguen siendo ficticios y no representan episodios reales ni enlaces de reproducción. El botón de reproducción continúa deshabilitado hasta incorporar Media3 y un recurso de prueba autorizado.

La primera versión del flujo de CI está guardada en `.github/workflows/android.yml`, y las pruebas unitarias de filtros están en `app/src/test`. La consulta de ejecuciones de GitHub Actions aún no devuelve una ejecución asociada a los commits recientes; por tanto, la compilación y los tests continúan **sin validar**. No se marca la APK como generada.


## 12. Revisión técnica complementaria — 2 de diciembre de 2026

- Los modelos, el catálogo local, los filtros y la estructura de temporadas/episodios pasaron una compilación Kotlin aislada y comprobaciones básicas de conteo y filtrado.
- Los colores ARGB se conservan como valores de 32 bits en `Long` y se convierten a `Int` al crear los objetos `Color` de Compose.
- Se añadió ejecución manual (`workflow_dispatch`) al flujo Android CI.

Esta validación aislada **no equivale** a compilar la aplicación Android completa. El entorno actual no dispone de Android SDK ni de una ejecución Gradle del proyecto; GitHub Actions todavía no muestra una ejecución para estos cambios. La compilación Compose, los tests JUnit del proyecto y la generación de APK permanecen pendientes de validación en Android Studio o en una ejecución CI real.


## 13. Ajustes y búsqueda local — 2 de diciembre de 2026

Se añadió la pantalla **Ajustes**, accesible desde la navegación inferior, desde el acceso superior de la pantalla de inicio y desde Mi espacio. Incluye:

- Preferencia persistente para reproducción automática del siguiente episodio, preparada para el futuro reproductor.
- Confirmación antes de borrar favoritos e historial locales.
- Información de versión y explicación del estado de demostración del catálogo.
- Persistencia de la preferencia mediante `SharedPreferences`.

También se extrajo la búsqueda a `data/catalog/CatalogSearch.kt`. Ahora busca por título, género, tipo y año, ignora mayúsculas/minúsculas y espacios sobrantes. Se añadieron pruebas unitarias para búsquedas vacías, título, género, tipo y año.

La pantalla de ajustes y la navegación se verificaron por inspección del archivo guardado. La ejecución completa de Gradle, Compose y JUnit sigue pendiente de un resultado de GitHub Actions; todavía no hay una APK verificada.


## 14. Primer reproductor integrado — 2 de diciembre de 2026

Se incorporó la primera pantalla de reproducción con **AndroidX Media3 / ExoPlayer 1.11.1**, versión estable indicada en la documentación oficial consultada. Se añadieron las dependencias `media3-exoplayer`, `media3-ui` y `lifecycle-runtime-compose`, además del permiso de Internet para cargar el clip de prueba.

La ficha de cada título ofrece ahora **Probar reproductor con vídeo de muestra**. Abre una pantalla separada con controles de reproducción, pausa y búsqueda, gestión del ciclo de vida (pausa al salir de la app y reanudación si estaba reproduciendo), liberación del reproductor al abandonar la pantalla y opción de reintento si falla la carga.

El vídeo de prueba es Big Buck Bunny, identificado en pantalla como clip independiente de demostración y atribuido a Blender Foundation bajo Creative Commons Attribution 3.0. No se presenta como la película o serie seleccionada. El reproductor no está conectado a fuentes de películas o series reales.

**Pendiente de validar:** la resolución de dependencias, compilación Android, reproducción en dispositivo y ejecución de pruebas deben confirmarse mediante Android Studio o GitHub Actions. La consulta de ejecuciones todavía no devuelve una ejecución para los commits recientes; por tanto, no se afirma que la APK esté compilada.


## 15. Separación de fuentes de datos — 2 de diciembre de 2026

Se añadieron contratos independientes para `CatalogRepository` y `SeriesRepository`. Las implementaciones actuales (`DemoCatalogRepository` y `DemoSeriesRepository`) suministran únicamente los datos ficticios. La pantalla principal ya consume los repositorios y dejó de importar directamente las listas de demostración; los modelos `Season` y `Episode` viven en la capa de datos/modelos.

Se añadieron pruebas unitarias para comprobar que el catálogo de demostración tiene ocho títulos con identificadores únicos y que el repositorio de series devuelve temporadas para una serie conocida y una lista vacía para un identificador desconocido. Esta separación deja una frontera clara para integrar más adelante una fuente de catálogo autorizada sin acoplar las pantallas a su implementación.

Las pruebas todavía deben ejecutarse en Gradle/CI. Durante la revisión se corrigió el tipo de la colección de temporadas para que utilice el modelo compartido `Season`.


## 16. Repositorios de catálogo y series — 2 de diciembre de 2026

- La pantalla de inicio y búsqueda reciben el catálogo a través de `CatalogRepository`, actualmente implementado por `DemoCatalogRepository`.
- Las fichas de series reciben temporadas a través de `SeriesRepository`, actualmente implementado por `DemoSeriesRepository`.
- Los modelos compartidos `Season` y `Episode` se encuentran en `data/model/SeriesSeason.kt`.
- Se agregaron pruebas para el tamaño e identificadores del catálogo, temporadas conocidas y series desconocidas.
- La UI ya no importa directamente las listas ficticias de películas/series: utiliza las implementaciones de repositorio.

La aplicación queda preparada para sustituir el proveedor de demostración por otra fuente de catálogo, sin acoplar la interfaz a esa fuente. Esto no crea todavía VMOX Library ni una conexión de red.

## 17. Navegación, destacado y corrección de CI — 2 de diciembre de 2026

Se aplicaron estos ajustes en la aplicación:

- Se añadió navegación de retroceso del sistema: desde el reproductor vuelve a la ficha, desde una ficha vuelve a la pestaña anterior y desde una pestaña secundaria vuelve a Inicio.
- El reproductor de demostración recibe el modificador de contenido de Scaffold, para respetar las áreas seguras e insets del sistema.
- El banner destacado obtiene nombre, año, género, tipo y colores del primer elemento del catálogo, en lugar de tener el nombre de una película escrito directamente en el componente.
- Las filas de episodios muestran su número y ya no presentan un símbolo de reproducción que pudiera confundirse con un control funcional.

### Diagnóstico de GitHub Actions

Se revisó el registro de la ejecución fallida [46941981720](https://github.com/anonymous-01-ghost/VMOXPLAY/actions/runs/46941981720). El job se detenía en **Set up Android SDK**, antes de ejecutar Gradle, porque android-actions/setup-android@v3 intentaba instalar el paquete obsoleto tools; sdkmanager devolvía "Failed to find package 'tools'".

Se actualizó .github/workflows/android.yml para solicitar explícitamente platform-tools y platforms;android-37, evitando el paquete obsoleto.

**Estado de validación:** el arreglo del workflow está guardado en main, pero todavía no hay una ejecución de GitHub Actions asociada al commit que contiene la corrección. Por tanto, aún no sabemos si la plataforma SDK y la compilación Gradle pasan después de este cambio. La APK continúa sin validar.


## 18. Corrección de compileSdk — 2 de diciembre de 2026

El registro de compilación local mostró que seis artefactos AndroidX Compose 1.13.1 requieren compilar contra Android API 37.1 o superior. El proyecto estaba configurado con API 37.0, por lo que fallaba en `:app:checkDebugAarMetadata` antes de completar el empaquetado. Se actualizó `app/build.gradle.kts` para usar `release(37) { minorApiLevel = 1 }`, manteniendo `targetSdk = 37` y `minSdk = 29`. La actualización afecta al SDK de compilación y no eleva la versión mínima de Android compatible ni cambia por sí sola el comportamiento de destino.

La documentación oficial de Android describe esta sintaxis para fijar un nivel de API secundario mediante `minorApiLevel`. La API 37.1 requiere AGP 9.3.1 o superior; el proyecto usa AGP 9.5.3. La validación final requiere instalar la plataforma Android 37.1 en el entorno local/CI y volver a ejecutar `testDebugUnitTest assembleDebug`.

El registro también muestra una advertencia separada: el NDK local 28.2.13676358 carece de `source.properties`. No es la causa del fallo AAR actual y debe revisarse si persiste después de resolver el SDK de compilación.

**Estado:** corrección de configuración guardada; compilación completa y APK todavía pendientes de una nueva ejecución verificable.


## 19. Inicio de integración de MOV-ENGINEE — 3 de diciembre de 2026

Se comenzó la integración del artefacto independiente sin eliminar el catálogo local de demostración ni cambiar el reproductor existente:

- La dependencia Android de MOV-ENGINEE está declarada mediante JitPack y fijada al commit verificado `8521ca3409a0e6c164858b04e820a4264fdd824c`.
- El POM Android y el AAR de esa versión fueron recuperados desde JitPack; el AAR descargado (41,442 bytes) pasó la validación de integridad ZIP.
- Se añadió `data/engine/MovEngineeCatalogRepository.kt`, que convierte los elementos normalizados del motor al modelo `CatalogTitle` de la app, conservando el elemento de origen para detalles y resolución de reproducción.
- Se añadió `data/engine/AndroidProviderHttpTransport.kt`: ejecuta peticiones en IO, establece timeouts, limita cuerpos a 4 MB y desactiva redirecciones automáticas.
- Se añadió `MovEngineeRuntime` para crear clientes HTTPS con lista explícita de hosts y el repositorio a partir de adaptadores registrados.
- Se agregaron pruebas unitarias para mapear películas y series al modelo de UI.
- El CI instala el paquete de SDK `platforms;android-37.1`, consistente con el `compileSdk` minor API configurado, y ejecuta el wrapper con Bash para evitar el error de permisos de `gradlew`.

**Validación confirmada:** GitHub Actions completó correctamente las pruebas unitarias, `assembleDebug` y la carga del APK. La ejecución `47091367684` validó el commit de integración `b314d78160b1407457b16c8361c2261deb7496b9`. La ejecución posterior `47091520430`, que incluye el ajuste de concurrencia del workflow, también terminó con éxito. El artefacto APK Debug de la ejecución de integración se publicó como `vmox-play-debug` (aprox. 14.9 MB).

**Límite funcional actual:** no se ha registrado un adaptador de catálogo de un proveedor real. El puente y el transporte ya están preparados, pero la interfaz continúa mostrando datos ficticios de demostración. Solo se conectarán proveedores con acceso de catálogo y reproducción documentado o autorizado; no se añadirá un mecanismo para eludir DRM, autenticación, controles de acceso o restricciones geográficas.


## 20. Guía de adaptadores de proveedores — 3 de diciembre de 2026

Se añadió en MOV-ENGINEE el documento `docs/PROVIDER_ADAPTER_GUIDE.md`. Define los requisitos para integrar una fuente de catálogo mediante interfaces documentadas o autorizadas:

- Información técnica y permisos que deben obtenerse antes de escribir un adaptador.
- Implementación de `MediaSource` y separación de URL builders y parser.
- Registro desde la aplicación Android con una lista explícita de hosts permitidos.
- Separación entre acceso al catálogo y resolución de reproducción.
- Lista de pruebas para paginación, errores, datos malformados, límites y protección de credenciales.

También se actualizó el README de MOV-ENGINEE para reflejar la integración real y los resultados de CI. No se añadió un proveedor concreto ni se inventaron endpoints: el catálogo visible de VMOX PLAY sigue siendo demostrativo hasta disponer de una interfaz de proveedor autorizada.

**Siguiente fase técnica:** implementar y probar un adaptador concreto únicamente cuando se disponga de documentación oficial o autorización del proveedor. Después se podrá conectar la búsqueda a la UI sin sustituir ni romper el catálogo demo existente.
