package social.peerthings.chat.feature.call

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import social.peerthings.chat.ui.components.Avatar

/** Full-screen "Mary is calling" while PeerChat is open. */
@Composable
fun IncomingCallScreen(caller: String, avatarUrl: String?, onAnswer: (video: Boolean) -> Unit, onDecline: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Avatar(caller, avatarUrl, size = 140.dp)
            Spacer(Modifier.height(24.dp))
            Text(caller, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("is calling you", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("End-to-end encrypted", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.weight(1.4f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                RoundAction("Decline", Icons.Filled.CallEnd, Color(0xFFC5221F), onDecline)
                RoundAction("Voice", Icons.Filled.Call, Color(0xFF1E8E3E)) { onAnswer(false) }
                RoundAction("Video", Icons.Filled.Videocam, Color(0xFF1E8E3E)) { onAnswer(true) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun RoundAction(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledIconButton(onClick, Modifier.size(76.dp), shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = Color.White)) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

/** The slim bar above the call: chat name, speaker or earpiece, and leave. */
@Composable
fun CallBar(name: String, speaker: Boolean, onSpeaker: () -> Unit, onLeave: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("End-to-end encrypted call", style = MaterialTheme.typography.bodySmall)
                }
            }
            TextButton(onSpeaker) {
                Icon(if (speaker) Icons.AutoMirrored.Filled.VolumeUp else Icons.Filled.Hearing, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text(if (speaker) "Speaker" else "Earpiece")
            }
            FilledIconButton(onLeave, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFC5221F), contentColor = Color.White)) {
                Icon(Icons.Filled.CallEnd, contentDescription = "Leave call")
            }
        }
    }
}

@Composable
fun LeaveCallDialog(onLeave: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("Leave the call?") },
        confirmButton = { Button(onLeave) { Text("Leave") } },
        dismissButton = { TextButton(onStay) { Text("Stay") } },
    )
}
