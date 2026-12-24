package `in`.asli.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import `in`.asli.app.R
import `in`.asli.app.ui.theme.Display
import `in`.asli.app.ui.theme.colour
import `in`.asli.core.Assessment
import `in`.asli.core.Product
import `in`.asli.core.Verdict

fun number(v: Double): String = when {
    v % 1.0 == 0.0 -> v.toInt().toString()
    // A trace amount shown as "0.0" reads like a claim that there is none.
    v > 0.0 && v < 0.1 -> "<0.1"
    else -> "%.1f".format(java.util.Locale.US, v)
}

@Composable
fun IconAction(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.size(48.dp)) {
        Icon(painterResource(icon), contentDescription = label, tint = tint)
    }
}

/** A text action that sits flush with the body margin, with a full 48dp touch target. */
@Composable
fun TextLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun ClearHistoryDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear your scans?") },
        text = { Text("Removes every scan from this list on this phone. Labels you've saved stay saved.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Clear list") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep") } },
    )
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_back, "Back", onClick = onBack)
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
        actions()
    }
}

/** A heavy rule and a title, like the sections of a printed nutrition label. */
@Composable
fun SectionTitle(title: String, aside: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp)) {
        HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).semantics { heading() })
            if (aside != null) Text(aside, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Hairline() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

/** The red hexagon the Supreme Court has asked FSSAI to require, previewed for this product. */
@Composable
fun WarningHexagon(nutrient: String, modifier: Modifier = Modifier, size: Dp = 92.dp) {
    Box(
        modifier.size(size).clearAndSetSemantics { contentDescription = "Warning: high $nutrient" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w / 2, 0f); lineTo(w * 0.933f, h * 0.25f); lineTo(w * 0.933f, h * 0.75f)
                lineTo(w / 2, h); lineTo(w * 0.067f, h * 0.75f); lineTo(w * 0.067f, h * 0.25f); close()
            }
            drawPath(path, Verdict.AVOID.colour)
        }
        Text("HIGH\n${nutrient.uppercase()}", color = Color.White, fontFamily = Display, fontSize = 14.sp, lineHeight = 16.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, textAlign = TextAlign.Center)
    }
}

/** Small square score used in lists. */
@Composable
fun ScoreChip(a: Assessment, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(a.verdict.colour)
            .clearAndSetSemantics { contentDescription = a.score?.let { "Score $it, ${a.verdict.title}" } ?: a.verdict.title },
        contentAlignment = Alignment.Center,
    ) {
        Text(a.score?.toString() ?: "–", color = Color.White, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun Dot(colour: Color) = Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(colour))

@Composable
fun Gap(h: Dp = 8.dp) = Spacer(Modifier.height(h).width(h))

private val oddBrand = Regex("""(?i)\b(sold by|distributed by|manufactured by)\b""")

/** A brand fit to show on a card: scraped sentences and numbers are hidden, all-lowercase names are tidied. */
fun displayBrand(brand: String): String {
    val b = brand.trim()
    if (b.isEmpty() || b.length > 32 || b.none { it.isLetter() } || oddBrand.containsMatchIn(b)) return ""
    return if (b == b.lowercase()) b.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.titlecase() } } else b
}

/** A pack size fit to show: date codes and scraped junk in the quantity field are hidden. */
fun displayQuantity(quantity: String): String {
    val q = quantity.trim()
    if (q.isEmpty() || q.length > 20 || q.contains('/') || q.contains(',') || q.none { it.isDigit() }) return ""
    return q
}

/** Brand and pack size joined for a card's one-line metadata. */
fun packMeta(p: Product): String =
    listOf(displayBrand(p.brand), displayQuantity(p.quantity)).filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * A product pack on a white tile, the way shop apps show them. While the photo loads, or when the
 * catalogue has none, a lettered paper tile stands in so the layout never jumps.
 */
@Composable
fun PackPhoto(imageUrl: String?, name: String, modifier: Modifier = Modifier, padding: Dp = 6.dp, fallbackSize: Dp = 54.dp) {
    var failed by remember(imageUrl) { mutableStateOf(false) }
    val initial = remember(name) { name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "?" }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(fallbackSize).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF0EDE3))
                .border(1.dp, Color(0xFFD8D2C2), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(initial, fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = (fallbackSize.value * 0.45f).sp, color = Color(0xFF575247))
        }
        if (!imageUrl.isNullOrBlank() && !failed) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}
