package social.peerthings.chat.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeerTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1) },
        navigationIcon = {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        },
        actions = { actions() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/** A plain screen with a title, a back arrow and scrolling content. */
@Composable
fun SimpleScreen(title: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(topBar = { PeerTopBar(title, onBack) }) { pad: PaddingValues ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
fun ErrorText(text: String?) {
    if (text != null) Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
}

/** "14:05" today, "Yesterday", or a short date. */
fun shortTime(ts: Long?, now: Long = System.currentTimeMillis()): String {
    if (ts == null) return ""
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    val n = Calendar.getInstance().apply { timeInMillis = now }
    return when {
        sameDay(c, n) -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
        sameDay(c, n.apply { add(Calendar.DAY_OF_YEAR, -1) }) -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(ts))
    }
}

fun dayLabel(ts: Long, now: Long = System.currentTimeMillis()): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    val n = Calendar.getInstance().apply { timeInMillis = now }
    return when {
        sameDay(c, n) -> "Today"
        sameDay(c, n.apply { add(Calendar.DAY_OF_YEAR, -1) }) -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.LONG).format(Date(ts))
    }
}

fun clockTime(ts: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))

private fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
