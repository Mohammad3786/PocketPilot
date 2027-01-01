package com.pocketpilot.app.ui.components

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R

private val IMAGE_MIME_TYPES = arrayOf("image/*")
private val VIDEO_MIME_TYPES = arrayOf("video/*")
private val AUDIO_MIME_TYPES = arrayOf("audio/*")

@Composable
fun CastMediaPickerCard(
    onMediaSelected: (uriString: String) -> Unit,
    modifier: Modifier = Modifier,
    onPickerUnavailable: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onMediaSelected(uri.toString())
        }
    }

    val launchPicker: (Array<String>) -> Unit = { mimeTypes ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        try {
            documentLauncher.launch(mimeTypes)
        } catch (_: ActivityNotFoundException) {
            onPickerUnavailable()
        } catch (_: Exception) {
            onPickerUnavailable()
        }
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.cast_picker_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.cast_picker_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MediaKindPickerButton(
                    icon = Icons.Outlined.Image,
                    label = stringResource(R.string.cast_picker_photo),
                    contentDesc = stringResource(R.string.cast_picker_photo_cd),
                    onClick = { launchPicker(IMAGE_MIME_TYPES) },
                    modifier = Modifier.weight(1f),
                )
                MediaKindPickerButton(
                    icon = Icons.Outlined.Movie,
                    label = stringResource(R.string.cast_picker_video),
                    contentDesc = stringResource(R.string.cast_picker_video_cd),
                    onClick = { launchPicker(VIDEO_MIME_TYPES) },
                    modifier = Modifier.weight(1f),
                )
                MediaKindPickerButton(
                    icon = Icons.Outlined.MusicNote,
                    label = stringResource(R.string.cast_picker_music),
                    contentDesc = stringResource(R.string.cast_picker_music_cd),
                    onClick = { launchPicker(AUDIO_MIME_TYPES) },
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = stringResource(R.string.cast_picker_formats_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MediaKindPickerButton(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 64.dp)
            .semantics { contentDescription = contentDesc },
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
