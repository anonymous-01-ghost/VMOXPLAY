package com.appsmarttechnology.vmoxplay.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class DemoTitle(
    val name: String,
    val year: String,
    val genre: String,
    val rating: String,
    val colors: List<Color>,
    val label: String
)

private val demoTitles = listOf(
    DemoTitle("Duna: Parte Dos", "2024", "Ciencia ficción", "8.5", listOf(Color(0xFFB66A3C), Color(0xFF382D43)), "D"),
    DemoTitle("Interestelar", "2014", "Ciencia ficción", "8.7", listOf(Color(0xFF315B75), Color(0xFF101D35)), "I"),
    DemoTitle("La ciudad perdida", "2022", "Aventura", "6.1", listOf(Color(0xFF4F765B), Color(0xFF1B2932)), "C"),
    DemoTitle("El gran viaje", "2025", "Drama", "7.8", listOf(Color(0xFF9B5261), Color(0xFF29223E)), "V")
)

private val categories = listOf("Todo", "Películas", "Series", "Acción", "Drama", "Ciencia ficción")

@Composable
fun HomeScreen() {
    var selectedTab by remember { mutableStateOf("Inicio") }
    var selectedCategory by remember { mutableStateOf("Todo") }
    var searchText by remember { mutableStateOf("") }
    var selectedTitle by remember { mutableStateOf<DemoTitle?>(null) }

    Scaffold(
        containerColor = Color(0xFF080B12),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF101521), contentColor = Color.White) {
                listOf("Inicio", "Buscar", "Favoritos", "Mi espacio").forEachIndexed { index, item ->
                    val glyph = listOf("⌂", "⌕", "♡", "◉")[index]
                    NavigationBarItem(
                        selected = selectedTab == item,
                        onClick = { selectedTab = item; selectedTitle = null },
                        icon = { Text(glyph, fontSize = 22.sp, fontWeight = FontWeight.Medium) },
                        label = { Text(item, fontSize = 10.sp) },
                        alwaysShowLabel = true
                    )
                }
            }
        }
    ) { innerPadding ->
        if (selectedTitle != null) {
            TitleDetails(
                title = selectedTitle!!,
                onBack = { selectedTitle = null },
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            when (selectedTab) {
                "Buscar" -> SearchContent(
                    query = searchText,
                    onQueryChange = { searchText = it },
                    onTitleClick = { selectedTitle = it },
                    modifier = Modifier.padding(innerPadding)
                )
                "Favoritos" -> EmptySection(
                    title = "Tu lista personal",
                    message = "Guarda aquí las películas y series que quieras ver más tarde.",
                    symbol = "♡",
                    modifier = Modifier.padding(innerPadding)
                )
                "Mi espacio" -> EmptySection(
                    title = "Tu espacio",
                    message = "Aquí encontrarás tu historial, preferencias y ajustes de VMOX PLAY.",
                    symbol = "◉",
                    modifier = Modifier.padding(innerPadding)
                )
                else -> HomeContent(
                    selectedCategory = selectedCategory,
                    onCategoryChange = { selectedCategory = it },
                    onSearchClick = { selectedTab = "Buscar" },
                    onTitleClick = { selectedTitle = it },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }
    }
}

@Composable
private fun HomeContent(
    selectedCategory: String,
    onCategoryChange: (String) -> Unit,
    onSearchClick: () -> Unit,
    onTitleClick: (DemoTitle) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("V", color = Color(0xFF68D8D0), fontSize = 27.sp, fontWeight = FontWeight.Black)
                    Text("MOX", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    Text(" PLAY", color = Color(0xFF68D8D0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Text("TU PRÓXIMA HISTORIA COMIENZA AQUÍ", color = Color(0xFF7F8A9E), fontSize = 8.sp, letterSpacing = 1.1.sp)
            }
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF182435)),
                contentAlignment = Alignment.Center
            ) {
                Text("V", color = Color(0xFF68D8D0), fontWeight = FontWeight.Bold)
            }
        }

        SearchBarPreview(onClick = onSearchClick, modifier = Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(22.dp))

        Text("DESTACADO", color = Color(0xFF68D8D0), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, modifier = Modifier.padding(horizontal = 20.dp))
        HeroBanner(onClick = { onTitleClick(demoTitles[0]) }, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 10.dp))
        Spacer(Modifier.height(25.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Explora", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("Descubre algo nuevo", color = Color(0xFF7F8A9E), fontSize = 11.sp)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { onCategoryChange(category) },
                    label = { Text(category, fontSize = 12.sp) },
                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF68D8D0),
                        selectedLabelColor = Color(0xFF071116),
                        containerColor = Color(0xFF151D2A),
                        labelColor = Color(0xFFB7C1D0)
                    )
                )
            }
        }

        SectionHeader(title = "Populares ahora", action = "Ver todo")
        MovieRow(
            titles = if (selectedCategory == "Todo" || selectedCategory == "Películas") demoTitles else demoTitles.filter { it.genre.contains(selectedCategory, true) }.ifEmpty { demoTitles },
            onTitleClick = onTitleClick
        )
        Spacer(Modifier.height(22.dp))
        SectionHeader(title = "Para tu próxima sesión", action = "Explorar")
        MovieRow(titles = demoTitles.reversed(), onTitleClick = onTitleClick)
        Spacer(Modifier.height(24.dp))
        Text(
            "Catálogo de demostración · Las fuentes reales se conectarán en una etapa posterior.",
            color = Color(0xFF687487),
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SearchBarPreview(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().height(50.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        color = Color(0xFF151D2A),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF263244))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 15.dp)) {
            Text("⌕", color = Color(0xFF68D8D0), fontSize = 23.sp)
            Spacer(Modifier.width(10.dp))
            Text("Buscar películas y series...", color = Color(0xFF8491A4), fontSize = 13.sp)
        }
    }
}

@Composable
private fun HeroBanner(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF253E50), Color(0xFF151B2A), Color(0xFF392D37))))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 22.dp).size(width = 120.dp, height = 165.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFD18A55), Color(0xFF47344A), Color(0xFF182B43)))),
            contentAlignment = Alignment.Center
        ) {
            Text("D", color = Color.White.copy(alpha = 0.18f), fontSize = 100.sp, fontWeight = FontWeight.Black)
        }
        Column(modifier = Modifier.align(Alignment.CenterStart).padding(start = 20.dp, end = 130.dp)) {
            Surface(color = Color(0xFF68D8D0), shape = RoundedCornerShape(5.dp)) {
                Text("SELECCIÓN VMOX", color = Color(0xFF071116), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text("DUNA: PARTE DOS", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp)
            Spacer(Modifier.height(5.dp))
            Text("2024  ·  Ciencia ficción  ·  2 h 46 min", color = Color(0xFFBEC8D4), fontSize = 9.sp, maxLines = 2)
            Spacer(Modifier.height(13.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("▶", color = Color(0xFF68D8D0), fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Text("Ver detalles", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, action: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = {}) { Text(action, color = Color(0xFF68D8D0), fontSize = 11.sp) }
    }
}

@Composable
private fun MovieRow(titles: List<DemoTitle>, onTitleClick: (DemoTitle) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        titles.forEach { title ->
            Column(modifier = Modifier.width(126.dp).clickable { onTitleClick(title) }) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(13.dp))
                        .background(Brush.linearGradient(title.colors)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(title.label, color = Color.White.copy(alpha = 0.22f), fontSize = 82.sp, fontWeight = FontWeight.Black)
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).padding(7.dp),
                        color = Color(0xCC101722),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("★ ${title.rating}", color = Color(0xFFFFD477), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                    }
                    Text("DEMO", color = Color.White.copy(alpha = 0.65f), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.align(Alignment.BottomStart).padding(9.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text(title.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${title.year} · ${title.genre}", color = Color(0xFF8290A4), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchContent(
    query: String,
    onQueryChange: (String) -> Unit,
    onTitleClick: (DemoTitle) -> Unit,
    modifier: Modifier = Modifier
) {
    val results = demoTitles.filter { it.name.contains(query, ignoreCase = true) || it.genre.contains(query, ignoreCase = true) }
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(24.dp))
        Text("Buscar", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Text("Encuentra tu próxima película o serie.", color = Color(0xFF8995A7), fontSize = 13.sp, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Título, género...", color = Color(0xFF758196)) },
            leadingIcon = { Text("⌕", color = Color(0xFF68D8D0), fontSize = 22.sp) },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF68D8D0),
                unfocusedBorderColor = Color(0xFF293548),
                cursorColor = Color(0xFF68D8D0),
                focusedContainerColor = Color(0xFF121A27),
                unfocusedContainerColor = Color(0xFF121A27)
            )
        )
        Spacer(Modifier.height(22.dp))
        Text(if (query.isBlank()) "Títulos de ejemplo" else "Resultados", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        if (results.isEmpty()) {
            Text("No hay coincidencias en los datos de demostración.", color = Color(0xFF8995A7), fontSize = 13.sp)
        } else {
            results.forEach { title ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(13.dp))
                        .background(Color(0xFF121A27)).clickable { onTitleClick(title) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(62.dp, 78.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(title.colors)), contentAlignment = Alignment.Center) {
                        Text(title.label, color = Color.White.copy(alpha = 0.35f), fontSize = 35.sp, fontWeight = FontWeight.Black)
                    }
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(title.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("${title.year} · ${title.genre}", color = Color(0xFF8D9AAF), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        Text("★ ${title.rating}", color = Color(0xFFFFD477), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    Text("›", color = Color(0xFF68D8D0), fontSize = 25.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptySection(title: String, message: String, symbol: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(modifier = Modifier.size(76.dp).clip(CircleShape).background(Color(0xFF142332)), contentAlignment = Alignment.Center) {
            Text(symbol, color = Color(0xFF68D8D0), fontSize = 35.sp)
        }
        Spacer(Modifier.height(20.dp))
        Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(message, color = Color(0xFF8995A7), fontSize = 13.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun TitleDetails(title: DemoTitle, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("‹  Volver", color = Color(0xFF68D8D0), fontSize = 14.sp, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 8.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(330.dp).clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(title.colors)),
            contentAlignment = Alignment.Center
        ) {
            Text(title.label, color = Color.White.copy(alpha = 0.22f), fontSize = 170.sp, fontWeight = FontWeight.Black)
            Text("ARTE DE DEMOSTRACIÓN", color = Color.White.copy(alpha = 0.7f), fontSize = 9.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(15.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title.name, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("${title.year}  ·  ${title.genre}  ·  ★ ${title.rating}", color = Color(0xFF9BA8B9), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(18.dp))
        Text("Una historia para descubrir. Esta ficha utiliza información de demostración y se completará cuando conectemos el catálogo.", color = Color(0xFFB5C0CE), fontSize = 14.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF68D8D0), contentColor = Color(0xFF071116)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("▶   Reproducción de prueba próximamente", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Text("La reproducción se habilitará con recursos de prueba autorizados en la siguiente iteración.", color = Color(0xFF78869A), fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
    }
}
