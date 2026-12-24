package `in`.asli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.asli.app.AsliViewModel
import `in`.asli.app.R
import `in`.asli.app.ShopItem
import `in`.asli.app.ShopState
import `in`.asli.app.ui.theme.colour
import `in`.asli.core.Assessment
import `in`.asli.core.Concern
import `in`.asli.core.Nutrient
import `in`.asli.core.Shelf
import `in`.asli.core.Shop
import `in`.asli.core.Verdict

/**
 * The shop floor: search first, a compact scan banner, shelves of real packs with their grade,
 * harmful packs up front, and the whole bundled catalogue below.
 */
@Composable
fun HomeScreen(
    model: AsliViewModel,
    onOpen: (String) -> Unit,
    onScan: () -> Unit,
    onHistory: () -> Unit,
    onYou: () -> Unit,
) {
    val shop by model.shop.collectAsStateWithLifecycle()
    val concerns by model.concerns.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var shelfName by rememberSaveable { mutableStateOf("") }
    val shelf = Shelf.entries.firstOrNull { it.name == shelfName }
    val focus = LocalFocusManager.current

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 2.dp),
        ) {
            HomeHeader(onHistory = onHistory, onYou = onYou)
            SearchField(
                query = query,
                onQuery = { query = it },
                onScan = { focus.clearFocus(); onScan() },
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp),
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f).imePadding()) {
            when {
                shop.loading -> LoadingShelf()
                query.isNotBlank() -> SearchResults(
                    query = query,
                    items = shop.items,
                    onOpen = { focus.clearFocus(); onOpen(it) },
                    onScan = { focus.clearFocus(); onScan() },
                )
                else -> Browse(
                    shop = shop,
                    concerns = concerns,
                    selectedShelf = shelf,
                    onShelf = { shelfName = it?.name.orEmpty() },
                    onOpen = onOpen,
                    onScan = onScan,
                    onYou = onYou,
                )
            }
        }
    }
}

@Composable
private fun HomeHeader(onHistory: () -> Unit, onYou: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
            Text("asli", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Read the pack, not the ad.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp, bottom = 4.dp),
            )
        }
        IconAction(R.drawable.ic_history, "History", onClick = onHistory)
        IconAction(R.drawable.ic_person, "Your health profile", onClick = onYou)
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onScan: () -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.fillMaxWidth().height(50.dp).testTag("home-search"),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxSize().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface, shape).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_search), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            "Search Parle-G, Maggi, atta…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (query.isNotEmpty()) {
                    IconAction(R.drawable.ic_close, "Clear search", tint = MaterialTheme.colorScheme.onSurfaceVariant) { onQuery("") }
                } else {
                    IconAction(R.drawable.ic_camera, "Scan a barcode", onClick = onScan)
                }
            }
        },
    )
}

@Composable
private fun LoadingShelf() {
    Column(
        Modifier.fillMaxSize().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Gap(14.dp)
        Text("Stocking the shelves…", style = MaterialTheme.typography.titleMedium)
        Text("Checking every pack on this phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Browse(
    shop: ShopState,
    concerns: Set<Concern>,
    selectedShelf: Shelf?,
    onShelf: (Shelf?) -> Unit,
    onOpen: (String) -> Unit,
    onScan: () -> Unit,
    onYou: () -> Unit,
) {
    val gridItems = remember(shop.items, selectedShelf) {
        if (selectedShelf == null) shop.items else shop.items.filter { it.shelf == selectedShelf }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().navigationBarsPadding().testTag("home-grid"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
    ) {
        if (selectedShelf == null) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "scan-banner") {
                ScanBanner(onScan, Modifier.padding(horizontal = 20.dp))
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "chips") {
            CategoryChips(selected = selectedShelf, onSelect = onShelf)
        }
        if (selectedShelf == null) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "personal") {
                PersonalStrip(concerns, shop.flaggedCount, onYou, Modifier.padding(horizontal = 20.dp))
            }
            if (shop.personal.isNotEmpty()) rail("For you", "flagged for your profile", shop.personal, onOpen, personal = true)
            rail("Harmful to watch", "worst first", shop.harmful, onOpen)
            rail("Good picks", "fully checked", shop.good, onOpen)
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "grid-header") {
            HomeSectionHeader(
                title = selectedShelf?.label ?: "All products",
                aside = "${gridItems.size} packs · good first",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }
        items(count = gridItems.size, key = { gridItems[it].product.barcode }, span = { GridItemSpan(1) }) { index ->
            val item = gridItems[index]
            ProductCard(
                item = item,
                onClick = { onOpen(item.product.barcode) },
                modifier = Modifier.fillMaxWidth().padding(
                    start = if (index % 2 == 0) 20.dp else 0.dp,
                    end = if (index % 2 == 1) 20.dp else 0.dp,
                ),
            )
        }
    }
}

private fun LazyGridScope.rail(title: String, aside: String, items: List<ShopItem>, onOpen: (String) -> Unit, personal: Boolean = false) {
    if (items.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }, key = "rail-$title") {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            HomeSectionHeader(title, aside, Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(10.dp))
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(count = items.size, key = { items[it].product.barcode }) { index ->
                    val item = items[index]
                    ProductCard(
                        item = item,
                        alert = if (personal) item.alerts.firstOrNull()?.message else null,
                        onClick = { onOpen(item.product.barcode) },
                        modifier = Modifier.width(164.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(title: String, aside: String?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp)) {
        HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
            if (aside != null) Text(aside, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ScanBanner(onScan: () -> Unit, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(16.dp)
    val bg = if (dark) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0xFF17150F)
    val fg = if (dark) MaterialTheme.colorScheme.onSurface else Color(0xFFF6F3EC)
    Row(
        modifier.fillMaxWidth().clip(shape).background(bg).clickable(role = Role.Button, onClick = onScan).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_camera), contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Scan a pack", style = MaterialTheme.typography.titleLarge, color = fg)
            Text("Barcode or label. Works offline.", style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.74f))
        }
        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = fg.copy(alpha = 0.85f))
    }
}

@Composable
private fun CategoryChips(selected: Shelf?, onSelect: (Shelf?) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "All") { CategoryChip("All", selected == null) { onSelect(null) } }
        items(count = Shelf.entries.size, key = { Shelf.entries[it].name }) { index ->
            val s = Shelf.entries[index]
            CategoryChip(s.label, selected == s) { onSelect(s) }
        }
    }
}

@Composable
private fun CategoryChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val bg = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerLow
    val fg = if (isSelected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
    val border = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.height(48.dp).clip(shape).clickable(role = Role.Button, onClick = onClick).semantics { selected = isSelected },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.clip(shape).background(bg).border(1.dp, border, shape).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
        }
    }
}

@Composable
private fun PersonalStrip(concerns: Set<Concern>, flagged: Int, onYou: () -> Unit, modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.secondaryContainer
    val fg = MaterialTheme.colorScheme.onSecondaryContainer
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(bg).clickable(role = Role.Button, onClick = onYou)
            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
    ) {
        if (concerns.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_person), contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Make it yours", style = MaterialTheme.typography.titleSmall, color = fg)
                    Text(
                        "Diabetes, allergies, Jain diet — we'll flag packs for you.",
                        style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.78f),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text("Set up", style = MaterialTheme.typography.labelLarge, color = fg)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            flagged == 0 -> "No packs flagged for you yet"
                            flagged == 1 -> "1 pack flagged for you"
                            else -> "$flagged packs flagged for you"
                        },
                        style = MaterialTheme.typography.titleSmall, color = fg,
                    )
                    Text("Warnings never change a pack's score.", style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.78f))
                }
                Text("Edit", style = MaterialTheme.typography.labelLarge, color = fg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                concerns.sortedBy { it.ordinal }.forEach { c ->
                    val chipShape = RoundedCornerShape(50)
                    Text(
                        c.label, style = MaterialTheme.typography.labelMedium, color = fg,
                        modifier = Modifier.clip(chipShape).background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, chipShape).padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductCard(item: ShopItem, modifier: Modifier = Modifier, alert: String? = null, onClick: () -> Unit) {
    val p = item.product
    val a = item.assessment
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(128.dp)) {
            PackPhoto(p.imageUrl, p.name, Modifier.fillMaxSize())
            if (item.alerts.isNotEmpty()) ForYouBadge(Modifier.align(Alignment.TopStart))
        }
        Spacer(Modifier.height(8.dp))
        GradePill(a)
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        Box(Modifier.fillMaxWidth().height(18.dp * fontScale)) {
            val meta = packMeta(p)
            if (meta.isNotEmpty()) {
                Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(32.dp * fontScale)) {
            WarningLine(a, Modifier.fillMaxWidth(), maxLines = 2)
        }
        if (alert != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 4.dp, end = 5.dp)) { Dot(Verdict.LIMIT.colour) }
                Text(alert, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ForYouBadge(modifier: Modifier = Modifier, compact: Boolean = false) {
    Text(
        "FOR YOU",
        color = Color(0xFFF6F3EC),
        fontSize = if (compact) 8.sp else 10.sp,
        lineHeight = if (compact) 10.sp else 12.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.5.sp,
        modifier = modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF17150F))
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 2.dp else 3.dp),
    )
}

@Composable
private fun GradePill(a: Assessment, modifier: Modifier = Modifier) {
    val short = when (a.verdict) {
        Verdict.GOOD -> "Good"
        Verdict.OKAY -> "Okay"
        Verdict.LIMIT -> "Limit"
        Verdict.AVOID -> "Avoid"
        Verdict.UNKNOWN -> "No data"
        Verdict.NOT_RATED -> "Cooking"
    }
    val label = a.score?.let { "$it · $short" } ?: short
    val description = a.score?.let { "Score $it, ${a.verdict.title}" } ?: a.verdict.title
    Box(
        modifier.clip(RoundedCornerShape(6.dp)).background(a.verdict.colour)
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun WarningLine(a: Assessment, modifier: Modifier = Modifier, maxLines: Int = 2) {
    val (text, colour) = when {
        a.highWarnings.isNotEmpty() -> a.highWarnings.joinToString(" · ") { highLabel(it) } to Verdict.AVOID.colour
        a.verdict == Verdict.UNKNOWN -> "Missing ${a.missing.joinToString(", ")}" to MaterialTheme.colorScheme.onSurfaceVariant
        a.verdict == Verdict.NOT_RATED -> "Not scored" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> "Nothing high" to if (a.verdict == Verdict.GOOD) Verdict.GOOD.colour else MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = colour, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

private fun highLabel(n: Nutrient): String = when (n) {
    Nutrient.SUGAR -> "High sugar"
    Nutrient.SAT_FAT -> "High sat fat"
    Nutrient.SODIUM -> "High salt"
}

@Composable
private fun SearchResults(query: String, items: List<ShopItem>, onOpen: (String) -> Unit, onScan: () -> Unit) {
    val results = remember(items, query) {
        items.asSequence().filter { Shop.matches(it.product, query) }
            .sortedWith(
                compareBy<ShopItem>(
                    { Shop.relevance(it.product, query) },
                    { Shop.shelfRank(it.assessment.verdict) },
                    { -(it.assessment.score ?: -1) },
                    { if (it.product.imageUrl == null) 1 else 0 },
                    { it.product.name.lowercase() },
                    { it.product.barcode },
                )
            ).toList()
    }
    if (results.isEmpty()) {
        EmptySearch(query, onScan)
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding().testTag("search-results"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "search-count") {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                Text(if (results.size == 1) "1 result" else "${results.size} results", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(6.dp))
                Text(
                    "for “$query”", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        items(count = results.size, key = { results[it].product.barcode }) { index ->
            val item = results[index]
            SearchRow(item, onClick = { onOpen(item.product.barcode) })
        }
    }
}

@Composable
private fun SearchRow(item: ShopItem, onClick: () -> Unit) {
    val p = item.product
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp)) {
            PackPhoto(p.imageUrl, p.name, Modifier.fillMaxSize(), padding = 4.dp, fallbackSize = 40.dp)
            if (item.alerts.isNotEmpty()) ForYouBadge(Modifier.align(Alignment.TopStart), compact = true)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = packMeta(p)
            if (meta.isNotEmpty()) {
                Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GradePill(item.assessment)
                Spacer(Modifier.width(8.dp))
                WarningLine(item.assessment, Modifier.weight(1f), maxLines = 1)
            }
            item.alerts.firstOrNull()?.let { alert ->
                Spacer(Modifier.height(5.dp))
                Text(
                    "For you: ${alert.message}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptySearch(query: String, onScan: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(32.dp))
        }
        Gap(18.dp)
        Text("No match for “$query”", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Gap(8.dp)
        Text(
            "We only search the packs saved on this phone. Scan the barcode to look it up, or read the label yourself.",
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Gap(20.dp)
        Button(onClick = onScan, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Scan a pack")
        }
    }
}
