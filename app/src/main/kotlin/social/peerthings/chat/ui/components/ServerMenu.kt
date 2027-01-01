package social.peerthings.chat.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One of the servers this phone has an account on. [unread] counts chats with something new. */
data class ServerChoice(val key: String, val server: String, val unread: Int, val open: Boolean)

/**
 * The server switcher at the top of the home screen: the open server's name, and a menu of the others plus
 * "Add a server". A dot shows when another server has something new. Shown only with more than one server.
 */
@Composable
fun ServerMenu(servers: List<ServerChoice>, onSwitch: (String) -> Unit, onAdd: () -> Unit, startOpen: Boolean = false) {
    var open by remember { mutableStateOf(startOpen) }
    val current = servers.firstOrNull { it.open } ?: return
    val elsewhere = servers.any { !it.open && it.unread > 0 }
    Box {
        TextButton({ open = true }, Modifier.widthIn(max = 200.dp)) {
            Text(current.server, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (elsewhere) BadgedBox(badge = { Badge() }) { Icon(Icons.Filled.ArrowDropDown, contentDescription = "Switch server (new messages on another server)") }
            else Icon(Icons.Filled.ArrowDropDown, contentDescription = "Switch server")
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            servers.forEach { s ->
                DropdownMenuItem(
                    text = { Text(s.server, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { if (s.open) Icon(Icons.Filled.Check, "Open now") else Spacer(Modifier.size(24.dp)) },
                    trailingIcon = { if (s.unread > 0) Badge { Text("${s.unread}") } },
                    onClick = { open = false; if (!s.open) onSwitch(s.key) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Add a server") },
                leadingIcon = { Icon(Icons.Filled.Add, null) },
                onClick = { open = false; onAdd() },
            )
        }
    }
}
