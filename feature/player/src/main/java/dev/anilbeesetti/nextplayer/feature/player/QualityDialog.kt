package dev.anilbeesetti.nextplayer.feature.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride

internal data class Quality(val group: TrackGroup, val index: Int, val label: String, val height: Int, val selected: Boolean)

/** Video variants of the current media: HLS/DASH renditions or multiple video tracks. */
internal fun Player.videoQualities(): List<Quality> = currentTracks.groups
    .filter { it.type == C.TRACK_TYPE_VIDEO }
    .flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
            val format = group.getTrackFormat(index)
            val size = if (format.height > 0) "${minOf(format.width, format.height)}p" else "Track ${index + 1}"
            val rate = if (format.bitrate > 0) " · ${format.bitrate / 1000} kbps" else ""
            Quality(group.mediaTrackGroup, index, size + rate, format.height, group.isTrackSelected(index))
        }
    }
    .sortedByDescending { it.height }

@Composable
internal fun QualityDialog(player: Player, onDismiss: () -> Unit) {
    val qualities = remember(player) { player.videoQualities() }
    val overrides = player.trackSelectionParameters.overrides
    val isAuto = qualities.none { it.group in overrides }

    fun select(quality: Quality?) {
        val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (quality != null) builder.setOverrideForType(TrackSelectionOverride(quality.group, quality.index))
        player.trackSelectionParameters = builder.build()
        onDismiss()
    }

    @Composable
    fun Option(label: String, checked: Boolean, onClick: () -> Unit) {
        Text(
            text = if (checked) "$label  ✓" else label,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(12.dp),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quality") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Option("Auto", isAuto) { select(null) }
                qualities.forEach { quality ->
                    Option(quality.label, !isAuto && quality.selected) { select(quality) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
