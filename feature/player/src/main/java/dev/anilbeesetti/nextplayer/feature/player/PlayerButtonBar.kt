package dev.anilbeesetti.nextplayer.feature.player

import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import dev.anilbeesetti.nextplayer.feature.player.service.FrameControl
import androidx.activity.compose.LocalActivity
import androidx.compose.material.icons.rounded.PhotoCamera
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.anilbeesetti.nextplayer.core.common.extensions.isTelevision
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.feature.player.buttons.LoopButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlaybackSpeedButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.RotateButton
import dev.anilbeesetti.nextplayer.feature.player.buttons.ShuffleButton
import dev.anilbeesetti.nextplayer.core.model.VideoContentScale
import dev.anilbeesetti.nextplayer.feature.player.extensions.drawableRes
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The last two visible entries stay pinned to the right of the bar. */
internal enum class BarButtonId(val label: String) {
    LOCK("Lock"),
    SCALE("Zoom"),
    PIP("Pop-up"),
    BACKGROUND("Background"),
    FAVOURITE("Favourite"),
    BOOKMARK("Bookmarks"),
    PLAYLIST("Add to playlist"),
    LOOP("Loop"),
    SHUFFLE("Shuffle"),
    SCREENSHOT("Screenshot"),
    QUALITY("Quality"),
    AB_REPEAT("A-B repeat"),
    FRAME_BACK("Previous frame"),
    FRAME_FORWARD("Next frame"),
    SPEED("Speed"),
    ROTATE("Rotate"),
}

/** New buttons that start in the More tab so the bar stays uncluttered. */
internal val defaultInMore = setOf(BarButtonId.AB_REPEAT, BarButtonId.FRAME_BACK, BarButtonId.FRAME_FORWARD)

internal class BarActions(
    val videoContentScale: VideoContentScale,
    val isPipSupported: Boolean,
    val onLock: () -> Unit,
    val onScale: () -> Unit,
    val onScaleLong: () -> Unit,
    val onPip: () -> Unit,
    val onBackground: () -> Unit,
    val onSpeed: () -> Unit,
)

private fun PlayerExtras.load(context: Context) {
    val store = context.getSharedPreferences("player_buttons", Context.MODE_PRIVATE)
    val saved = store.getString("order", "").orEmpty().split(",")
        .mapNotNull { name -> BarButtonId.entries.find { it.name == name } }
    // New buttons go before Speed, so the right-hand pair stays where it was.
    val missing = BarButtonId.entries - saved.toSet()
    val at = saved.indexOf(BarButtonId.SPEED).takeIf { it >= 0 } ?: saved.size
    order = saved.take(at) + missing + saved.drop(at)
    val hidden = store.getStringSet("more", emptySet()).orEmpty()
    inMore = BarButtonId.entries.filter { it.name in hidden }.toSet() + missing.filter { it in defaultInMore }
}

private fun PlayerExtras.save(context: Context) {
    context.getSharedPreferences("player_buttons", Context.MODE_PRIVATE).edit()
        .putString("order", order.joinToString(",") { it.name })
        .putStringSet("more", inMore.map { it.name }.toSet())
        .apply()
}

@Composable
internal fun BottomButtonBar(player: Player?, alignment: Alignment.Horizontal, actions: BarActions) {
    val extras = LocalPlayerExtras.current
    val context = LocalContext.current
    remember(extras) { extras.load(context) }
    extras.actions = actions
    val isTv = remember { context.isTelevision }
    val visible = extras.order.filter { it !in extras.inMore && !(isTv && it == BarButtonId.ROTATE) }

    @Composable
    fun Skips() {
        PlayerButton(onClick = { player?.seekToPrevious() }) {
            Icon(Icons.Rounded.SkipPrevious, "Previous")
        }
        PlayerButton(onClick = { player?.seekToNext() }) {
            Icon(Icons.Rounded.SkipNext, "Next")
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (extras.skipOnRight) {
            PlayerButton(onClick = { extras.skipOnRight = false }) {
                Icon(Icons.Rounded.ChevronLeft, "Move left")
            }
        } else {
            Skips()
        }
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, alignment),
        ) {
            visible.dropLast(2).forEach { BarButton(it, player) }
        }
        visible.takeLast(2).forEach { BarButton(it, player) }
        if (extras.skipOnRight) {
            Skips()
        } else {
            PlayerButton(onClick = { extras.skipOnRight = true }) {
                Icon(Icons.Rounded.ChevronRight, "Move right")
            }
        }
    }
}

/** One button of the bar, also used in the More tab. */
@Composable
internal fun BarButton(id: BarButtonId, player: Player?, inMore: Boolean = false) {
    val extras = LocalPlayerExtras.current
    val actions = extras.actions ?: return
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun close() {
        if (inMore) extras.dismissOverlay()
    }
    when (id) {
        BarButtonId.LOCK -> PlayerButton(
            onClick = {
                close()
                actions.onLock()
            },
        ) { Icon(painterResource(R.drawable.ic_lock_open), id.label) }

        BarButtonId.SCALE -> PlayerButton(
            onClick = {
                close()
                actions.onScale()
            },
            onLongClick = actions.onScaleLong,
        ) { Icon(painterResource(actions.videoContentScale.drawableRes()), id.label) }

        BarButtonId.PIP -> PlayerButton(
            onClick = {
                close()
                if (actions.isPipSupported) {
                    actions.onPip()
                } else {
                    (activity as? PlayerActivity)?.minimizeToMiniPlayer()
                }
            },
        ) { Icon(painterResource(R.drawable.ic_pip), id.label) }

        BarButtonId.BACKGROUND -> PlayerButton(
            onClick = {
                close()
                actions.onBackground()
            },
        ) { Icon(painterResource(R.drawable.ic_headset), id.label) }

        BarButtonId.FAVOURITE -> FavouriteButton(player)

        BarButtonId.BOOKMARK -> PlayerButton(onClick = { extras.dialog = LibraryDialog.BOOKMARKS }) {
            Icon(Icons.Rounded.Bookmark, id.label)
        }

        BarButtonId.PLAYLIST -> PlayerButton(onClick = { extras.dialog = LibraryDialog.PLAYLIST }) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, id.label)
        }

        BarButtonId.LOOP -> LoopButton(player = player)
        BarButtonId.SHUFFLE -> ShuffleButton(player = player)
        BarButtonId.SCREENSHOT -> PlayerButton(
            onClick = {
                close()
                if (activity != null && player != null) takeScreenshot(activity, player, extras.mirror)
            },
        ) { Icon(Icons.Rounded.PhotoCamera, id.label) }

        BarButtonId.AB_REPEAT -> PlayerButton(
            onClick = {
                close()
                extras.cycleRepeat(player)
            },
        ) {
            Text(
                when {
                    extras.repeatA == null -> "A-B"
                    extras.repeatB == null -> "A…"
                    else -> "A-B✓"
                },
            )
        }

        BarButtonId.FRAME_BACK -> PlayerButton(onClick = { FrameControl.step(forward = false) }) {
            Icon(Icons.Rounded.KeyboardArrowLeft, id.label)
        }

        BarButtonId.FRAME_FORWARD -> PlayerButton(onClick = { FrameControl.step(forward = true) }) {
            Icon(Icons.Rounded.KeyboardArrowRight, id.label)
        }

        BarButtonId.QUALITY -> PlayerButton(
            onClick = {
                close()
                if ((player?.videoQualities()?.size ?: 0) > 1) {
                    extras.dialog = LibraryDialog.QUALITY
                } else {
                    Toast.makeText(context, "This video has only one quality", Toast.LENGTH_SHORT).show()
                }
            },
        ) { Icon(Icons.Rounded.Hd, id.label) }

        BarButtonId.SPEED -> PlaybackSpeedButton(
            player = player,
            onClick = actions.onSpeed,
            useBottomRowStyle = true,
        )
        BarButtonId.ROTATE -> RotateButton(useBottomRowStyle = true)
    }
}

@kotlin.OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
private fun FavouriteButton(player: Player?) {
    val repository = rememberPlaylists()
    val scope = rememberCoroutineScope()
    val uri = player?.currentMediaItem?.mediaId
    val favourites by remember(repository) {
        repository?.observePlaylists()
            ?.map { all -> all.firstOrNull { it.name == FAVOURITES && it.type == PlaylistType.LOCAL }?.id }
            ?.flatMapLatest { id -> if (id == null) flowOf(null) else repository.observePlaylist(id) }
            ?: emptyFlow()
    }.collectAsState(initial = null)
    val isFavourite = favourites?.items?.any { it.uri == uri } == true

    PlayerButton(
        onClick = {
            if (repository != null && uri != null) {
                scope.launch {
                    val record = favourites
                    when {
                        record == null -> repository.create(FAVOURITES, listOf(uri))
                        isFavourite -> repository.removeVideo(record.id, uri)
                        else -> repository.addVideos(record.id, listOf(uri))
                    }
                }
            }
        },
    ) {
        Icon(if (isFavourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite")
    }
}

@Composable
internal fun CustomizeDialog(extras: PlayerExtras, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        extras.order = extras.order.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize buttons") },
        text = {
            LazyColumn(state = listState, modifier = Modifier.heightIn(max = 360.dp)) {
                items(extras.order, key = { it.name }) { id ->
                    ReorderableItem(reorderState, key = id.name) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .longPressDraggableHandle(onDragStopped = { extras.save(context) })
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.DragHandle, null)
                            Text(id.label, Modifier.weight(1f).padding(horizontal = 12.dp))
                            Switch(
                                checked = id !in extras.inMore,
                                onCheckedChange = { onBar ->
                                    extras.inMore = if (onBar) extras.inMore - id else extras.inMore + id
                                    extras.save(context)
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            TextButton(
                onClick = {
                    extras.order = BarButtonId.entries.toList()
                    extras.inMore = defaultInMore
                    extras.save(context)
                },
            ) { Text("Reset") }
        },
    )
}
