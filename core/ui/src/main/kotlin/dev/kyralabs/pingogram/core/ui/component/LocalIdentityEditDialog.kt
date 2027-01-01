package dev.kyralabs.pingogram.core.ui.component

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityOverride
import dev.kyralabs.pingogram.core.domain.repository.LocalIdentityState
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextField as TextField

/**
 * Stage 9.6: edit how another user looks on this device only — display name, avatar from the album,
 * bio. A glass dialog (canonical glass through [AlertDialog], thin tint, true refraction, no added
 * stroke); blank fields keep the real value, "恢复原样" clears the whole override. Nothing is sent
 * to the server and the other person never sees it.
 */
@Composable
fun LocalIdentityEditDialog(
    initial: LocalIdentityOverride,
    onSave: (LocalIdentityOverride) -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var name by remember(initial) { mutableStateOf(initial.name) }
    var bio by remember(initial) { mutableStateOf(initial.bio) }
    var avatarUri by remember(initial) { mutableStateOf(initial.avatarUri) }
    // A picture picked but never saved still took a persistable grant;
    // releasing it on the way out stops grants leaking one per cancelled
    // pick (the saved picture's grant is the repository's to release
    // when the override goes away). A URI another override or a
    // wallpaper already uses keeps its grant.
    fun releaseUnsavedPick(uri: String) {
        if (uri.isBlank() || uri == initial.avatarUri) return
        val inUse =
            LocalIdentityState.overrides.value.values.any { it.avatarUri == uri } ||
                GlassSettings.backgroundUri?.toString() == uri ||
                GlassSettings.chatWallpaperUris.values.any { it == uri }
        if (inUse) return
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
    val pickAvatar =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                releaseUnsavedPick(avatarUri)
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                avatarUri = uri.toString()
            }
        }
    val dismiss = {
        releaseUnsavedPick(avatarUri)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.padding(horizontal = windowMargin()),
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        LocalIdentityOverride(
                            name = name.trim(),
                            bio = bio.trim(),
                            avatarUri = avatarUri.trim(),
                        ),
                    )
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.local_identity_save))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.local_identity_cancel))
            }
        },
        title = { Text(stringResource(R.string.local_identity_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.local_identity_note),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (avatarUri.isNotBlank()) {
                        AsyncImage(
                            model = avatarUri,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    TextButton(
                        onClick = { pickAvatar.launch(arrayOf("image/*")) },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(
                            stringResource(
                                if (avatarUri.isBlank()) {
                                    R.string.local_identity_pick_avatar
                                } else {
                                    R.string.local_identity_change_avatar
                                },
                            ),
                        )
                    }
                    if (avatarUri.isNotBlank()) {
                        TextButton(onClick = { avatarUri = "" }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.local_identity_remove_avatar))
                        }
                    }
                }
                TextField(
                    value = name,
                    onValueChange = { name = it.take(64) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.local_identity_name)) },
                    singleLine = true,
                )
                TextField(
                    value = bio,
                    onValueChange = { bio = it.take(512) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.local_identity_bio)) },
                    maxLines = 3,
                )
                if (!initial.isEmpty) {
                    TextButton(onClick = onRestore, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.local_identity_restore), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
    )
}
