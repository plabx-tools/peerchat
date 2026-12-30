package social.peerthings.chat.feature.verify

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import social.peerthings.chat.core.model.VerifyStep
import social.peerthings.chat.ui.components.BigButton
import social.peerthings.chat.ui.components.SimpleScreen

/**
 * Emoji verification with one person. Both phones show the same seven emoji only if each sees the other's real
 * security key, so comparing them on a call or face to face proves nobody is in the middle.
 */
@Composable
fun VerifyScreen(
    name: String, step: VerifyStep,
    onStart: () -> Unit, onAccept: () -> Unit, onMatch: (Boolean) -> Unit, onCancel: () -> Unit, onDone: () -> Unit,
) {
    SimpleScreen("Verify $name", onBack = onCancel) {
        when (step) {
            VerifyStep.Idle -> {
                Text("Make sure it's really $name", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Your phones will each show seven emoji. If they're the same on both phones, nobody can be listening in between you, not even someone with access to the server.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text("Before you start", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Call $name (a PeerChat video call works well) or be together, so you can compare the emoji out loud. Don't compare them by text message.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                BigButton("Start", onStart, icon = Icons.Filled.VerifiedUser)
            }
            is VerifyStep.Incoming -> {
                Text("${step.name} wants to verify with you", style = MaterialTheme.typography.titleLarge)
                Text("Only accept if you're on a call with ${step.name} or together right now.", style = MaterialTheme.typography.bodyLarge)
                BigButton("Accept", onAccept, icon = Icons.Filled.VerifiedUser)
                BigButton("Not now", onCancel, outlined = true)
            }
            is VerifyStep.Waiting -> Waiting("Waiting for ${step.name}…", "Ask ${step.name} to open PeerChat and accept.") { onCancel() }
            is VerifyStep.Emojis -> {
                Text("Compare with ${step.name}", style = MaterialTheme.typography.titleLarge)
                Text("Read them out loud. Are they the same, in the same order, on both phones?", style = MaterialTheme.typography.bodyLarge)
                EmojiGrid(step.emojis)
                BigButton("They match", { onMatch(true) }, icon = Icons.Filled.CheckCircle)
                BigButton("They don't match", { onMatch(false) }, outlined = true)
            }
            is VerifyStep.Confirmed -> Waiting("Waiting for ${step.name} to confirm…", "Almost done.") { onCancel() }
            is VerifyStep.Done -> Result(Icons.Filled.VerifiedUser, "${step.name} is verified", "You'll see a verified badge on ${step.name}'s profile. If their security key ever changes, PeerChat will warn you.", onDone)
            is VerifyStep.Stopped -> Result(Icons.Filled.ErrorOutline, "Not verified", step.message, onDone)
        }
    }
}

@Composable
private fun Waiting(title: String, text: String, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CircularProgressIndicator()
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
    BigButton("Cancel", onCancel, outlined = true)
}

@Composable
private fun Result(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
    BigButton("Done", onDone)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmojiGrid(emojis: List<Pair<String, String>>) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        emojis.forEach { (symbol, word) ->
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.width(84.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(symbol, style = MaterialTheme.typography.displaySmall)
                    Text(word, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** "Mary wants to verify with you", shown over any screen. */
@Composable
fun IncomingVerifyDialog(name: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.VerifiedUser, contentDescription = null) },
        title = { Text("$name wants to verify with you") },
        text = { Text("You'll compare seven emoji to make sure nobody is listening in. Only do this while you're on a call with $name or together.") },
        confirmButton = { Button(onOpen) { Text("Continue") } },
        dismissButton = { TextButton(onDismiss) { Text("Not now") } },
    )
}

/** On a person's profile: verified or not. */
@Composable
fun TrustBadge(verified: Boolean?) {
    if (verified == null) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (verified) Icons.Filled.VerifiedUser else Icons.Filled.ErrorOutline, contentDescription = null,
            tint = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(if (verified) "Verified" else "Not verified yet", style = MaterialTheme.typography.titleMedium,
            color = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
