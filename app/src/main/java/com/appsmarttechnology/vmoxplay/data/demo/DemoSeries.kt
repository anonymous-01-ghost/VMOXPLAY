package com.appsmarttechnology.vmoxplay.data.demo

data class DemoEpisode(
    val number: Int,
    val name: String,
    val duration: String,
    val synopsis: String
)

data class DemoSeason(
    val number: Int,
    val episodes: List<DemoEpisode>
)

// Temporadas y episodios ficticios para validar la experiencia de series.
val demoSeriesSeasons: Map<String, List<DemoSeason>> = mapOf(
    "orbita-final" to listOf(
        DemoSeason(1, listOf(
            DemoEpisode(1, "La señal", "42 min", "El equipo recibe una transmisión sin origen identificado."),
            DemoEpisode(2, "Punto de encuentro", "39 min", "Una pista cambia el rumbo de la misión."),
            DemoEpisode(3, "Gravedad cero", "44 min", "La tripulación debe reorganizar sus planes."),
            DemoEpisode(4, "Límite exterior", "41 min", "Una decisión pone a prueba la confianza del grupo.")
        )),
        DemoSeason(2, listOf(
            DemoEpisode(1, "Nuevo horizonte", "43 min", "Comienza una etapa inesperada para la tripulación."),
            DemoEpisode(2, "Ecos", "40 min", "Una señal conocida vuelve a aparecer.")
        ))
    ),
    "codigo-nebula" to listOf(
        DemoSeason(1, listOf(
            DemoEpisode(1, "Inicio de sesión", "38 min", "Un descubrimiento digital abre una investigación."),
            DemoEpisode(2, "Acceso denegado", "41 min", "El equipo encuentra una nueva barrera."),
            DemoEpisode(3, "La clave", "40 min", "Las piezas del caso comienzan a encajar.")
        ))
    ),
    "norte-sur" to listOf(
        DemoSeason(1, listOf(
            DemoEpisode(1, "Dos caminos", "46 min", "Dos familias reciben noticias inesperadas."),
            DemoEpisode(2, "Regreso", "43 min", "Un reencuentro cambia los planes."),
            DemoEpisode(3, "Decisiones", "45 min", "Una elección afecta a todos.")
        )),
        DemoSeason(2, listOf(
            DemoEpisode(1, "Después de la tormenta", "44 min", "Los personajes intentan comenzar de nuevo."),
            DemoEpisode(2, "Nuevos acuerdos", "42 min", "Surgen alianzas difíciles.")
        ))
    )
)
