package com.appsmarttechnology.vmoxplay.data.demo

import com.appsmarttechnology.vmoxplay.data.model.Episode
import com.appsmarttechnology.vmoxplay.data.model.Season

// Temporadas y episodios ficticios para validar la experiencia de series.
val demoSeriesSeasons: Map<String, List<DemoSeason>> = mapOf(
    "orbita-final" to listOf(
        Season(1, listOf(
            Episode(1, "La señal", "42 min", "El equipo recibe una transmisión sin origen identificado."),
            Episode(2, "Punto de encuentro", "39 min", "Una pista cambia el rumbo de la misión."),
            Episode(3, "Gravedad cero", "44 min", "La tripulación debe reorganizar sus planes."),
            Episode(4, "Límite exterior", "41 min", "Una decisión pone a prueba la confianza del grupo.")
        )),
        Season(2, listOf(
            Episode(1, "Nuevo horizonte", "43 min", "Comienza una etapa inesperada para la tripulación."),
            Episode(2, "Ecos", "40 min", "Una señal conocida vuelve a aparecer.")
        ))
    ),
    "codigo-nebula" to listOf(
        Season(1, listOf(
            Episode(1, "Inicio de sesión", "38 min", "Un descubrimiento digital abre una investigación."),
            Episode(2, "Acceso denegado", "41 min", "El equipo encuentra una nueva barrera."),
            Episode(3, "La clave", "40 min", "Las piezas del caso comienzan a encajar.")
        ))
    ),
    "norte-sur" to listOf(
        Season(1, listOf(
            Episode(1, "Dos caminos", "46 min", "Dos familias reciben noticias inesperadas."),
            Episode(2, "Regreso", "43 min", "Un reencuentro cambia los planes."),
            Episode(3, "Decisiones", "45 min", "Una elección afecta a todos.")
        )),
        Season(2, listOf(
            Episode(1, "Después de la tormenta", "44 min", "Los personajes intentan comenzar de nuevo."),
            Episode(2, "Nuevos acuerdos", "42 min", "Surgen alianzas difíciles.")
        ))
    )
)
