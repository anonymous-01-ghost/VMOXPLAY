package com.appsmarttechnology.vmoxplay.ui.home

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.appsmarttechnology.vmoxplay.data.catalog.CatalogFilters
import com.appsmarttechnology.vmoxplay.data.model.CatalogTitle
import com.appsmarttechnology.vmoxplay.data.model.Episode
import com.appsmarttechnology.vmoxplay.data.model.Season
import com.appsmarttechnology.vmoxplay.data.engine.MovEngineeRuntime
import com.appsmarttechnology.vmoxplay.data.engine.EngineCatalogEntry
import com.appsmarttechnology.vmoxplay.ui.player.PlayerScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val accent = Color(0xFF68D8D0)
private val page = Color(0xFF080B12)
private val panel = Color(0xFF121A27)
private val muted = Color(0xFF8995A7)
private val categoryOptions = listOf("Todo", "Películas")

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val repository = remember(context) { MovEngineeRuntime.flmsFreeRepository(context) }
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("vmox_user_library", Context.MODE_PRIVATE) }
    var catalog by remember { mutableStateOf(emptyList<CatalogTitle>()) }
    var entries by remember { mutableStateOf(emptyMap<String, EngineCatalogEntry>()) }
    var tab by remember { mutableStateOf("Inicio") }
    var category by remember { mutableStateOf("Todo") }
    var query by remember { mutableStateOf("") }
    var openedId by remember { mutableStateOf<String?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var playbackUrl by remember { mutableStateOf<String?>(null) }
    var playbackTitle by remember { mutableStateOf("") }
    var playbackMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf<String?>(null) }
    var detailSeasons by remember { mutableStateOf(emptyList<Season>()) }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", mutableSetOf<String>()).orEmpty().toSet()) }
    var history by remember {
        mutableStateOf(prefs.getString("history", "").orEmpty().split("||").filter { it.isNotBlank() }.distinct())
    }
    var autoNextEpisode by remember { mutableStateOf(prefs.getBoolean("auto_next_episode", true)) }

    LaunchedEffect(tab, query, repository) {
        if (tab == "Inicio" || tab == "Buscar") {
            if (query.isNotBlank()) delay(200)
            isLoading = true
            catalogError = null
            try {
                val results = repository.search(query)
                entries = results.associateBy { it.title.id }
                catalog = results.map { it.title }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException ||
                    error.message?.contains("canceled because it left the composition", ignoreCase = true) == true) {
                    return@LaunchedEffect
                }
                catalog = emptyList()
                entries = emptyMap()
                catalogError = error.message ?: "No se pudo consultar el catálogo. Comprueba tu conexión."
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(openedId, entries) {
        detailSeasons = emptyList()
        val selectedEntry = openedId?.let { entries[it] } ?: return@LaunchedEffect
        try {
            val details = repository.details(selectedEntry)
            if (details != null) {
                catalog = catalog.map { current ->
                    if (current.id == selectedEntry.title.id) details.title else current
                }
                detailSeasons = details.seasons
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException ||
                error.message?.contains("canceled because it left the composition", ignoreCase = true) == true) {
                return@LaunchedEffect
            }
            // Keep search metadata visible if the provider's details endpoint is unavailable.
        }
    }

    val opened = catalog.firstOrNull { it.id == openedId }
    val favoriteItems = catalog.filter { it.id in favorites }
    val historyItems = history.mapNotNull { id -> catalog.firstOrNull { it.id == id } }

    BackHandler(enabled = showPlayer || opened != null || tab != "Inicio") {
        when {
            showPlayer -> showPlayer = false
            opened != null -> openedId = null
            else -> tab = "Inicio"
        }
    }

    fun openTitle(item: CatalogTitle) {
        openedId = item.id
        history = (listOf(item.id) + history.filterNot { it == item.id }).take(20)
        prefs.edit().putString("history", history.joinToString("||")).apply()
    }
    fun toggleFavorite(item: CatalogTitle) {
        favorites = if (item.id in favorites) favorites - item.id else favorites + item.id
        prefs.edit().putStringSet("favorites", favorites.toSet()).apply()
    }
    fun playTitle(item: CatalogTitle) {
        val entry = entries[item.id]
        if (entry == null) {
            playbackMessage = "No se encontró la referencia del título. Vuelve a buscarlo."
            return
        }
        playbackMessage = "Buscando un archivo de reproducción con MOV-ENGINEE…"
        scope.launch {
            try {
                val asset = repository.playback(entry)
                if (asset == null) {
                    playbackMessage = "Este título no tiene un archivo de reproducción disponible en MOV-ENGINEE."
                } else {
                    playbackUrl = asset.url
                    playbackTitle = asset.title ?: item.name
                    playbackMessage = null
                    showPlayer = true
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException ||
                    error.message?.contains("canceled because it left the composition", ignoreCase = true) == true) {
                    return@launch
                }
                playbackMessage = error.message ?: "No se pudo resolver el archivo de reproducción."
            }
        }
    }

    Scaffold(
        containerColor = page,
        bottomBar = {
            if (!showPlayer && opened == null) {
                NavigationBar(containerColor = Color(0xFF101521), contentColor = Color.White) {
                    listOf("Inicio", "Buscar", "Favoritos", "Mi espacio", "Ajustes").forEachIndexed { index, label ->
                        val symbols = listOf("⌂", "⌕", "♡", "◉", "⚙")
                        NavigationBarItem(
                            selected = tab == label,
                            onClick = { tab = label; openedId = null },
                            icon = { Text(symbols[index], fontSize = 22.sp) },
                            label = { Text(label, fontSize = 10.sp) },
                            alwaysShowLabel = true
                        )
                    }
                }
            }
        }
    ) { padding ->
        when {
            showPlayer && playbackUrl != null -> PlayerScreen(
                url = playbackUrl!!,
                title = playbackTitle,
                onBack = { showPlayer = false },
                modifier = Modifier.padding(padding)
            )
            opened != null -> DetailsScreen(
                opened,
                opened.id in favorites,
                { toggleFavorite(opened) },
                detailSeasons,
                { openedId = null },
                { playTitle(opened) },
                playbackMessage,
                Modifier.padding(padding)
            )
            tab == "Buscar" -> SearchScreen(catalog, query, { query = it }, ::openTitle, isLoading, catalogError, Modifier.padding(padding))
            tab == "Favoritos" -> FavoritesScreen(favoriteItems, ::openTitle, ::toggleFavorite, Modifier.padding(padding))
            tab == "Mi espacio" -> MySpaceScreen(historyItems, ::openTitle, {
                history = emptyList()
                prefs.edit().remove("history").apply()
            }, { tab = "Ajustes" }, Modifier.padding(padding))
            tab == "Ajustes" -> SettingsScreen(
                autoNextEpisode = autoNextEpisode,
                onAutoNextChange = { enabled ->
                    autoNextEpisode = enabled
                    prefs.edit().putBoolean("auto_next_episode", enabled).apply()
                },
                onClearFavorites = {
                    favorites = emptySet()
                    prefs.edit().remove("favorites").apply()
                },
                onClearHistory = {
                    history = emptyList()
                    prefs.edit().remove("history").apply()
                },
                modifier = Modifier.padding(padding)
            )
            else -> HomeContent(catalog, category, { category = it }, { tab = "Buscar" }, ::openTitle, { tab = "Ajustes" }, isLoading, catalogError, Modifier.padding(padding))
        }
    }
}

@Composable
private fun HomeContent(titles: List<CatalogTitle>, category: String, onCategory: (String) -> Unit, onSearch: () -> Unit, onOpen: (CatalogTitle) -> Unit, onSettings: () -> Unit, isLoading: Boolean, error: String?, modifier: Modifier = Modifier) {
    val matches = CatalogFilters.filterByCategory(titles, category)
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("V", color = accent, fontSize = 27.sp, fontWeight = FontWeight.Black)
                    Text("MOX", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text(" PLAY", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Text("TU PRÓXIMA HISTORIA COMIENZA AQUÍ", color = Color(0xFF7F8A9E), fontSize = 8.sp, letterSpacing = 1.sp)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF182435)).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                Text("⚙", color = accent, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
        }
        SearchPreview(onSearch, Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(22.dp))
        Text("DESTACADO", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.padding(horizontal = 20.dp))
        val featured = titles.firstOrNull()
        HeroBanner(featured, { featured?.let(onOpen) }, Modifier.padding(horizontal = 20.dp).padding(top = 10.dp))
        Spacer(Modifier.height(24.dp))
        Text("Explora", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categoryOptions.forEach { item ->
                FilterChip(
                    selected = category == item,
                    onClick = { onCategory(item) },
                    label = { Text(item, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = accent, selectedLabelColor = Color(0xFF071116), containerColor = Color(0xFF151D2A), labelColor = Color(0xFFB7C1D0))
                )
            }
        }
        if (isLoading && titles.isEmpty()) {
            CircularProgressIndicator(color = accent, modifier = Modifier.padding(24.dp))
        }
        error?.let { Text(it, color = Color(0xFFFFA4A4), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        val movies = matches.filter { it.type == "Película" }
        val series = matches.filter { it.type == "Serie" }
        SectionHeader("Películas", "Buscar", onSearch)
        if (movies.isEmpty() && !isLoading) EmptyHint("No hay películas para mostrar. Busca un título o revisa tu conexión.") else if (!isLoading) PosterRow(movies, onOpen)
        Spacer(Modifier.height(18.dp))
        SectionHeader("Series", "Ver catálogo", onSearch)
        if (series.isEmpty() && !isLoading) EmptyHint("Esta fuente no tiene catálogo de series.") else if (!isLoading) PosterRow(series, onOpen)
        Text("Catálogo consultado mediante la librería MOV-ENGINEE.", color = Color(0xFF687487), fontSize = 10.sp, modifier = Modifier.padding(20.dp))
    }
}

@Composable
private fun SearchPreview(onSearch: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().height(50.dp).clickable(onClick = onSearch), shape = RoundedCornerShape(15.dp), color = Color(0xFF151D2A), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF263244))) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 15.dp)) {
            Text("⌕", color = accent, fontSize = 23.sp)
            Spacer(Modifier.width(10.dp))
            Text("Buscar películas y series...", color = Color(0xFF8491A4), fontSize = 13.sp)
        }
    }
}

@Composable
private fun HeroBanner(item: CatalogTitle?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bannerColors = if (item == null) {
        listOf(Color(0xFF253E50), Color(0xFF151B2A), Color(0xFF392D37))
    } else {
        listOf(Color(item.startColor.toInt()), Color(item.endColor.toInt()), Color(0xFF151B2A))
    }
    Box(
        modifier.fillMaxWidth()
            .height(205.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(bannerColors))
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier.align(Alignment.CenterEnd)
                .padding(end = 22.dp)
                .size(120.dp, 165.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(item?.startColor?.toInt() ?: 0xFFD18A55.toInt()),
                            Color(item?.endColor?.toInt() ?: 0xFF182B43.toInt())
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(item?.initial ?: "V", color = Color.White.copy(alpha = 0.18f), fontSize = 100.sp, fontWeight = FontWeight.Black)
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 20.dp, end = 130.dp)) {
            Surface(color = accent, shape = RoundedCornerShape(5.dp)) {
                Text("SELECCIÓN VMOX", color = Color(0xFF071116), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(
                item?.name ?: "DESCUBRE TU PRÓXIMA HISTORIA",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                item?.let { "${it.year} · ${it.genre} · ${it.type}" } ?: "Catálogo de películas abiertas",
                color = Color(0xFFBEC8D4),
                fontSize = 9.sp,
                modifier = Modifier.padding(top = 5.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text("ⓘ  Ver detalles", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 13.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action, color = accent, fontSize = 11.sp) }
    }
}

@Composable
private fun PosterRow(items: List<CatalogTitle>, onOpen: (CatalogTitle) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { item ->
            Column(Modifier.width(126.dp).clickable { onOpen(item) }) {
                DemoPoster(item, Modifier.fillMaxWidth().height(168.dp))
                Spacer(Modifier.height(8.dp))
                Text(item.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.year + " · " + item.type, color = Color(0xFF8290A4), fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun DemoPoster(item: CatalogTitle, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(13.dp)).background(Brush.linearGradient(listOf(Color(item.startColor.toInt()), Color(item.endColor.toInt())))), contentAlignment = Alignment.Center) {
        Text(item.initial, color = Color.White.copy(alpha = 0.22f), fontSize = 82.sp, fontWeight = FontWeight.Black)
        Surface(Modifier.align(Alignment.TopEnd).padding(7.dp), color = Color(0xCC101722), shape = RoundedCornerShape(6.dp)) {
            Text("★ " + item.rating, color = Color(0xFFFFD477), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
        }
        Text("MOV-ENGINEE", color = Color.White.copy(alpha = 0.65f), fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(9.dp))
    }
}

@Composable
private fun SearchScreen(titles: List<CatalogTitle>, query: String, onQuery: (String) -> Unit, onOpen: (CatalogTitle) -> Unit, isLoading: Boolean, error: String?, modifier: Modifier = Modifier) {
    val results = titles
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Buscar", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Busca películas y títulos a través de la librería MOV-ENGINEE.", color = muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
        OutlinedTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Escribe una película o género...", color = Color(0xFF758196)) },
            leadingIcon = { Text("⌕", color = accent, fontSize = 22.sp) }, shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = accent, unfocusedBorderColor = Color(0xFF293548), cursorColor = accent, focusedContainerColor = panel, unfocusedContainerColor = panel)
        )
        Spacer(Modifier.height(22.dp))
        Text(if (query.isBlank()) "Películas disponibles" else "Resultados (" + results.size + ")", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        if (isLoading) {
            CircularProgressIndicator(color = accent, modifier = Modifier.padding(vertical = 24.dp))
        }
        error?.let {
            Text(it, color = Color(0xFFFFA4A4), fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
        }
        if (!isLoading && results.isEmpty()) {
            EmptyHint("No se encontraron películas para tu búsqueda.")
        } else if (!isLoading) {
            results.forEach { MediaRow(it) { onOpen(it) } }
        }
        Text("Búsqueda impulsada por la librería MOV-ENGINEE.", color = Color(0xFF687487), fontSize = 10.sp, modifier = Modifier.padding(vertical = 18.dp))
    }
}

@Composable
private fun FavoritesScreen(items: List<CatalogTitle>, onOpen: (CatalogTitle) -> Unit, onRemove: (CatalogTitle) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Favoritos", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Tu lista queda guardada en este dispositivo.", color = muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 22.dp))
        if (items.isEmpty()) EmptyState("Tu lista está vacía", "Abre una ficha y pulsa “Añadir a favoritos” para guardar una película o serie.", "♡", Modifier.fillMaxWidth().height(330.dp))
        else items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { MediaRow(item) { onOpen(item) } }
                TextButton(onClick = { onRemove(item) }) { Text("Quitar", color = Color(0xFFE39A9A), fontSize = 11.sp) }
            }
        }
    }
}

@Composable
private fun MySpaceScreen(items: List<CatalogTitle>, onOpen: (CatalogTitle) -> Unit, onClear: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Mi espacio", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Tu actividad dentro de VMOX PLAY.", color = muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 22.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF142332)), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("TU ACTIVIDAD", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(8.dp))
                Text(items.size.toString() + " títulos consultados recientemente", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("El historial se conserva localmente en este dispositivo.", color = muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vistos recientemente", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            if (items.isNotEmpty()) TextButton(onClick = onClear) { Text("Borrar", color = Color(0xFFE39A9A), fontSize = 11.sp) }
        }
        if (items.isEmpty()) EmptyHint("Todavía no has abierto ninguna ficha.")
        else items.forEach { MediaRow(it) { onOpen(it) } }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Abrir ajustes", color = accent)
        }
        Text("VMOX PLAY · Versión inicial", color = Color(0xFF687487), fontSize = 10.sp)
    }
}

@Composable
private fun MediaRow(item: CatalogTitle, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(13.dp)).background(panel).clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        DemoPoster(item, Modifier.size(62.dp, 78.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(item.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.year + " · " + item.type + " · " + item.genre, color = Color(0xFF8D9AAF), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("★ " + item.rating, color = Color(0xFFFFD477), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Text("›", color = accent, fontSize = 25.sp)
    }
}

@Composable
private fun DetailsScreen(item: CatalogTitle, isFavorite: Boolean, onFavorite: () -> Unit, seasons: List<Season>, onBack: () -> Unit, onPlay: () -> Unit, playbackMessage: String?, modifier: Modifier = Modifier) {
    var selectedSeason by remember(item.id, seasons) { mutableStateOf(seasons.firstOrNull()?.number ?: 1) }
    val visibleSeason = seasons.firstOrNull { it.number == selectedSeason } ?: seasons.firstOrNull()

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("‹  Volver", color = accent, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 8.dp))
        DemoPoster(item, Modifier.fillMaxWidth().height(330.dp))
        Spacer(Modifier.height(20.dp))
        Text(item.name, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text(item.year + " · " + item.type + " · " + item.genre, color = Color(0xFF9BA8B9), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Text("★ " + item.rating, color = Color(0xFFFFD477), fontSize = 12.sp, modifier = Modifier.padding(top = 7.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            item.synopsis,
            color = Color(0xFFB5C0CE), fontSize = 14.sp, lineHeight = 21.sp
        )

        if (item.type == "Serie") {
            Spacer(Modifier.height(24.dp))
            Text("Temporadas", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (seasons.isEmpty()) {
                EmptyHint("Esta fuente no proporciona temporadas para este título.")
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 14.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    seasons.forEach { season ->
                        FilterChip(
                            selected = selectedSeason == season.number,
                            onClick = { selectedSeason = season.number },
                            label = { Text("Temporada " + season.number) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor = Color(0xFF071116)
                            )
                        )
                    }
                }
                visibleSeason?.episodes?.forEach { episode ->
                    EpisodeRow(episode)
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onFavorite,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isFavorite) Color(0xFF263747) else accent,
                contentColor = if (isFavorite) Color.White else Color(0xFF071116)
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (isFavorite) "♥   Guardado en favoritos" else "♡   Añadir a favoritos", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onPlay,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A3440), contentColor = accent),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("▶   Reproducir título", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        playbackMessage?.let { Text(it, color = Color(0xFF9DB8C4), fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp)) }
    }
}

@Composable
private fun EpisodeRow(episode: Episode) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(panel).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF203343)),
            contentAlignment = Alignment.Center
        ) {
            Text(episode.number.toString(), color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text("E" + episode.number + " · " + episode.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(episode.duration, color = accent, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
            Text(episode.synopsis, color = muted, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 5.dp))
        }
    }
}


@Composable
private fun SettingsScreen(
    autoNextEpisode: Boolean,
    onAutoNextChange: (Boolean) -> Unit,
    onClearFavorites: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("Ajustes", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Configura tu experiencia en VMOX PLAY.", color = muted, fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 22.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Reproducir siguiente episodio", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Preferencia guardada para cuando se active la reproducción continua de episodios.", color = muted, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 5.dp))
                }
                Switch(checked = autoNextEpisode, onCheckedChange = onAutoNextChange)
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("DATOS LOCALES", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { showClearDialog = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFE5A0A0))
        ) {
            Text("Borrar favoritos e historial")
        }
        Spacer(Modifier.height(22.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF142332)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Acerca de VMOX PLAY", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Versión 1.0 · Etapa inicial", color = accent, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                Text(
                    "El catálogo y la reproducción se consultan a través de la librería MOV-ENGINEE y sus fuentes de medios asociadas.",
                    color = muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 10.dp)
                )
                Text("Tus favoritos y tu historial se almacenan localmente en este dispositivo.", color = muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Borrar datos locales") },
            text = { Text("Se eliminarán todos tus favoritos y el historial guardado en este dispositivo. Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    onClearFavorites()
                    onClearHistory()
                    showClearDialog = false
                }) { Text("Borrar", color = Color(0xFFE39A9A)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancelar") }
            },
            containerColor = Color(0xFF182333),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFB7C1D0)
        )
    }
}

@Composable
private fun EmptyHint(message: String) {
    Text(message, color = muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun EmptyState(title: String, message: String, symbol: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(76.dp).clip(CircleShape).background(Color(0xFF142332)), contentAlignment = Alignment.Center) {
            Text(symbol, color = accent, fontSize = 35.sp)
        }
        Spacer(Modifier.height(20.dp))
        Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(message, color = muted, fontSize = 13.sp, lineHeight = 20.sp)
    }
}
