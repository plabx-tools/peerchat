package social.peerthings.chat.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private val palette = listOf(
    Color(0xFF1F7A6D), Color(0xFF3B6EA5), Color(0xFF8E5BA8), Color(0xFFB5624A),
    Color(0xFF5E7D2F), Color(0xFFA34D6D), Color(0xFF2F7F95), Color(0xFF8A6D1E),
)

/** A round face: the person's photo, or their initials on a colour picked from their name. */
@Composable
fun Avatar(name: String, avatarUrl: String?, size: Dp = 52.dp, modifier: Modifier = Modifier) {
    val images = LocalImages.current
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtMost(512)
    var bitmap by remember(avatarUrl) { mutableStateOf(avatarUrl?.let { images.cached(it, px) }) }
    LaunchedEffect(avatarUrl) {
        if (bitmap == null && avatarUrl != null) bitmap = images.avatar(avatarUrl, px)
    }
    Box(
        modifier.size(size).clip(CircleShape).background(palette[abs(name.hashCode()) % palette.size]),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            Text(initials(name), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.38f).sp)
        }
    }
}

fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
