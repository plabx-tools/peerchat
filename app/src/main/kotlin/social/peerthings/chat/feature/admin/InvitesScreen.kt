package social.peerthings.chat.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import social.peerthings.chat.core.model.Invite
import social.peerthings.chat.ui.components.BigButton
import social.peerthings.chat.ui.components.ErrorText
import social.peerthings.chat.ui.components.QrCode
import social.peerthings.chat.ui.components.SimpleScreen

data class InvitesState(
    val days: Int = 3,
    val open: List<Invite> = emptyList(),
    val loading: Boolean = true,
    /** The invite just made, shown as a QR code until the admin taps Done. */
    val made: Invite? = null,
    val busy: Boolean = false,
    val error: String? = null,
    /** An invite made here vanished from the server: matrix-panel removes invites while sign-up is locked. */
    val lockedOut: Boolean = false,
)

interface InvitesActions {
    fun days(days: Int)
    fun make()
    fun share(invite: Invite)
    fun done()
    fun cancel(invite: Invite)
    fun back()
}

val INVITE_DAYS = listOf(1, 3, 7)

/** Admins only: make one-person invites and cancel ones that haven't been used. */
@Composable
fun InvitesScreen(state: InvitesState, actions: InvitesActions, now: Long = System.currentTimeMillis()) {
    var cancelling by remember { mutableStateOf<Invite?>(null) }
    SimpleScreen("Invites", actions::back) {
        if (state.lockedOut) LockedNotice()
        val made = state.made
        if (made != null && !state.lockedOut) {
            Text("Ask them to install PeerChat, tap “I have an invite”, and scan this code.", style = MaterialTheme.typography.bodyLarge)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { QrCode(made.link) }
            Text("It works once and ${expiry(made, now)}.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BigButton("Send the invite as a link", { actions.share(made) }, icon = Icons.Filled.Share, outlined = true)
            BigButton("Done", actions::done)
        } else {
            Text(
                "An invite lets one new person join. It works once. Sign-up must be open on the server for invites to work.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text("It stops working after", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                INVITE_DAYS.forEach { d ->
                    FilterChip(
                        selected = state.days == d, onClick = { actions.days(d) },
                        label = { Text(if (d == 1) "1 day" else "$d days", style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            ErrorText(state.error)
            BigButton("Make an invite", actions::make, icon = Icons.Filled.PersonAdd, busy = state.busy)
        }

        Text(
            if (state.loading) "Waiting to be used" else "Waiting to be used (${state.open.size})",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        )
        if (!state.loading && state.open.isEmpty()) {
            Text("No invites are waiting.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.open.isNotEmpty()) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                state.open.forEachIndexed { i, inv ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Invite ${inv.code.take(4)}…", style = MaterialTheme.typography.bodyLarge)
                            Text(expiry(inv, now).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton({ actions.share(inv) }) { Text("Send") }
                        TextButton({ cancelling = inv }) { Text("Cancel", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    cancelling?.let { inv ->
        AlertDialog(
            onDismissRequest = { cancelling = null },
            title = { Text("Cancel this invite?") },
            text = { Text("Nobody will be able to join with it. Anyone who already joined with it stays.", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton({ cancelling = null; actions.cancel(inv) }) { Text("Cancel invite", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ cancelling = null }) { Text("Keep it") } },
        )
    }
}

@Composable
private fun LockedNotice() {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                "Sign-up is closed on the server, so your invite was cancelled. Ask whoever runs the server to open " +
                    "sign-up in the server panel, then make a new invite.",
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

/** "expires in 3 days", "expires in 5 hours", "expires soon", "never expires". */
fun expiry(invite: Invite, now: Long = System.currentTimeMillis()): String {
    val at = invite.expiresAt ?: return "never expires"
    val hours = (at - now) / 3_600_000
    return when {
        hours >= 48 -> "expires in ${(hours + 12) / 24} days"
        hours >= 2 -> "expires in $hours hours"
        else -> "expires soon"
    }
}
