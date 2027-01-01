package social.peerthings.chat.feature.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import social.peerthings.chat.ui.components.BigButton
import social.peerthings.chat.ui.components.ErrorText
import social.peerthings.chat.ui.components.QrScanner
import social.peerthings.chat.ui.components.QuietButton
import social.peerthings.chat.ui.components.SimpleScreen

@Composable
fun WelcomeScreen(onHaveInvite: () -> Unit, onHaveCard: () -> Unit, onBack: (() -> Unit)? = null) {
    val adding = onBack != null
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (onBack != null) IconButton(onBack, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Text("PC", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onPrimary) }
            Text(if (adding) "Add a server" else "Welcome to PeerChat", style = MaterialTheme.typography.headlineLarge)
            Text(
                if (adding) "Join another group's server with its invite, or sign in with your safety card from that server. You stay signed in to the servers you're on now."
                else "Private chat for your group. Messages are end-to-end encrypted, and nobody needs your phone number.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            BigButton("I have an invite", onHaveInvite, icon = Icons.Filled.QrCodeScanner)
            BigButton("I have my safety card", onHaveCard, outlined = true)
            Text(
                "PeerChat is invite only. Ask the person who runs your group for an invite.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * A QR scanner. With [pasteLabel], it also offers to paste the link as text instead (e.g. an invite link sent in a
 * message); pasted text goes to [onResult] just like a scanned code.
 */
@Composable
fun ScanScreen(
    title: String, hint: String, error: String?, onResult: (String) -> Unit, onBack: () -> Unit,
    pasteLabel: String? = null, pasteFieldLabel: String = "Link", startPasting: Boolean = false, pasteTitle: String = title,
) {
    var pasting by rememberSaveable { mutableStateOf(startPasting) }
    var link by rememberSaveable { mutableStateOf("") }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    SimpleScreen(if (pasting) pasteTitle else title, onBack) {
        if (!pasting) {
            Text(hint, style = MaterialTheme.typography.bodyLarge)
            QrScanner(onResult)
            ErrorText(error)
            if (pasteLabel != null) BigButton(pasteLabel, { pasting = true }, outlined = true)
        } else {
            Text("Paste the link you were sent. It starts with peerchat://", style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text(pasteFieldLabel) },
                textStyle = MaterialTheme.typography.bodyLarge,
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            BigButton("Paste from clipboard", { clipboard.getText()?.text?.trim()?.let { link = it } }, outlined = true)
            ErrorText(error)
            BigButton("Use this link", { onResult(link.trim()) }, enabled = link.isNotBlank())
            BigButton("Scan a code instead", { pasting = false }, outlined = true)
        }
    }
}

data class JoinState(
    val name: String = "",
    val photo: ImageBitmap? = null,
    val checking: Boolean = true,
    val inviteOk: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
)

@Composable
fun JoinScreen(state: JoinState, onName: (String) -> Unit, onPickPhoto: () -> Unit, onJoin: () -> Unit, onBack: () -> Unit) {
    SimpleScreen("Join PeerChat", onBack) {
        when {
            state.checking -> Text("Checking your invite…", style = MaterialTheme.typography.bodyLarge)
            !state.inviteOk -> {
                Text("This invite can't be used", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "It may have expired or already been used. Ask the person who invited you for a new one.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                ErrorText(state.error)
            }
            else -> {
                Text("Your invite is ready. What should people call you?", style = MaterialTheme.typography.bodyLarge)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(128.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onPickPhoto),
                        contentAlignment = Alignment.Center,
                    ) {
                        val p = state.photo
                        if (p != null) Image(p, contentDescription = "Your photo", contentScale = ContentScale.Crop, modifier = Modifier.size(128.dp))
                        else Icon(Icons.Filled.AddAPhoto, contentDescription = "Add a photo", modifier = Modifier.size(44.dp))
                    }
                }
                Text(
                    if (state.photo == null) "Add a photo (you can skip this)" else "Tap the photo to change it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onName,
                    label = { Text("Your name") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                ErrorText(state.error)
                BigButton("Join", onJoin, enabled = state.name.isNotBlank(), busy = state.busy)
            }
        }
    }
}

@Composable
fun NotificationsScreen(onAllow: () -> Unit, onSkip: () -> Unit) {
    SimpleScreen("Notifications", null) {
        Spacer(Modifier.height(24.dp))
        Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Know when someone writes to you", style = MaterialTheme.typography.headlineMedium)
        Text("PeerChat shows “New message from Mary”. The message itself stays private.", style = MaterialTheme.typography.bodyLarge)
        BigButton("Allow notifications", onAllow)
        QuietButton("Not now", onSkip)
    }
}

data class RestoreState(val phrase: String = "", val busy: Boolean = false, val error: String? = null)

@Composable
fun RestoreScreen(
    hasCard: Boolean, state: RestoreState, onScanCard: () -> Unit, onPhrase: (String) -> Unit, onSignIn: () -> Unit, onBack: () -> Unit,
    onCardText: (String) -> Unit = {},
) {
    var typing by rememberSaveable { mutableStateOf(false) }
    var cardText by rememberSaveable { mutableStateOf("") }
    SimpleScreen("Use my safety card", onBack) {
        Text("You need two things: the code on your safety card, and your six-word safety phrase.", style = MaterialTheme.typography.bodyLarge)
        if (!hasCard) {
            BigButton("Scan the code on my card", onScanCard, icon = Icons.Filled.QrCodeScanner)
            if (!typing) BigButton("Type the text from my card instead", { typing = true }, outlined = true)
            else {
                OutlinedTextField(
                    value = cardText,
                    onValueChange = { cardText = it },
                    label = { Text("Text under the code (starts with peerchat://card)") },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                ErrorText(state.error)
                BigButton("Use this text", { onCardText(cardText) }, enabled = cardText.isNotBlank())
            }
        } else {
            Text("Card scanned. Now type the six words.", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.phrase,
                onValueChange = onPhrase,
                label = { Text("Safety phrase") },
                textStyle = MaterialTheme.typography.bodyLarge,
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            ErrorText(state.error)
            BigButton("Sign in", onSignIn, enabled = state.phrase.trim().split(Regex("\\s+")).size >= 6, busy = state.busy)
        }
    }
}
