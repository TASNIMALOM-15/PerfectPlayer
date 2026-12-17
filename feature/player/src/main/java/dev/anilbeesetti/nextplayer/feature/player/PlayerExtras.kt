package dev.anilbeesetti.nextplayer.feature.player

import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import dev.anilbeesetti.nextplayer.feature.player.service.SleepTimer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import android.content.Context
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import dev.anilbeesetti.nextplayer.core.data.repository.PlaylistRepository
import dev.anilbeesetti.nextplayer.core.model.PlaylistType
import dev.anilbeesetti.nextplayer.feature.player.buttons.PlayerButton
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

internal const val FAVOURITES = "Favourites"

internal enum class LibraryDialog { BOOKMARKS, PLAYLIST, CUSTOMIZE, SLEEP, QUALITY }

internal class PlayerExtras {
    var mirror by mutableStateOf(false)
    var night by mutableStateOf(false)
    var nightLevel by mutableStateOf(0.4f)
    var vivid by mutableStateOf(false)
    var vividLevel by mutableStateOf(0.5f)
    var skipOnRight by mutableStateOf(false)
    var order by mutableStateOf(BarButtonId.entries.toList())
    var inMore by mutableStateOf(emptySet<BarButtonId>())
    var actions: BarActions? = null
    var repeatA by mutableStateOf<Long?>(null)
    var repeatB by mutableStateOf<Long?>(null)
    var repeatUri: String? = null

    /** Tap once for A, again for B, a third time to clear. */
    fun cycleRepeat(player: Player?) {
        val position = player?.currentPosition ?: return
        val uri = player.currentMediaItem?.mediaId
        val start = repeatA
        when {
            start == null || repeatUri != uri -> {
                repeatA = position
                repeatB = null
                repeatUri = uri
            }

            repeatB == null && position > start + 500 -> repeatB = position
            else -> {
                repeatA = null
                repeatB = null
            }
        }
    }
    var dismissOverlay: () -> Unit = {}
    var dialog by mutableStateOf<LibraryDialog?>(null)
}

internal val LocalPlayerExtras = compositionLocalOf { PlayerExtras() }

@Composable
internal fun rememberPlaylists(): PlaylistRepository? =
    remember { GlobalContext.getOrNull()?.get<PlaylistRepository>() }

@Composable
internal fun AbRepeatEffect(player: Player) {
    val extras = LocalPlayerExtras.current
    val start = extras.repeatA ?: return
    val end = extras.repeatB ?: return
    LaunchedEffect(player, start, end) {
        while (true) {
            if (player.currentMediaItem?.mediaId != extras.repeatUri) {
                extras.repeatA = null
                extras.repeatB = null
            } else if (player.currentPosition >= end || player.currentPosition < start - 1000) {
                player.seekTo(start)
            }
            delay(100)
        }
    }
}

@Composable
internal fun LibraryDialogs(player: Player) {
    val extras = LocalPlayerExtras.current
    val dialog = extras.dialog ?: return
    val dismiss = { extras.dialog = null }
    if (dialog == LibraryDialog.CUSTOMIZE) {
        CustomizeDialog(extras, dismiss)
        return
    }
    if (dialog == LibraryDialog.SLEEP) {
        SleepDialog(dismiss)
        return
    }
    val uri = player.currentMediaItem?.mediaId ?: return
    when (dialog) {
        LibraryDialog.BOOKMARKS -> BookmarksDialog(player, uri, dismiss)
        LibraryDialog.PLAYLIST -> PlaylistDialog(uri, dismiss)
        LibraryDialog.CUSTOMIZE, LibraryDialog.SLEEP -> Unit
        LibraryDialog.QUALITY -> QualityDialog(player, dismiss)
    }
}

private data class VideoBookmark(val position: Long, val name: String)

@OptIn(UnstableApi::class)
@Composable
private fun BookmarksDialog(player: Player, uri: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { context.getSharedPreferences("player_bookmarks", Context.MODE_PRIVATE) }
    // Stored as "position<TAB>name"; older entries are just the position.
    var bookmarks by remember(uri) {
        mutableStateOf(
            store.getStringSet(uri, emptySet()).orEmpty()
                .map { VideoBookmark(it.substringBefore('\t').toLong(), it.substringAfter('\t', "")) }
                .sortedBy { it.position },
        )
    }
    var name by remember { mutableStateOf("") }
    fun save(updated: List<VideoBookmark>) {
        bookmarks = updated.distinctBy { it.position }.sortedBy { it.position }
        store.edit().putStringSet(uri, bookmarks.map { "${it.position}\t${it.name}" }.toSet()).apply()
    }
    val thumbnails by produceState(emptyMap<Long, Bitmap>(), uri, bookmarks) {
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                if (retriever.openLocal(context, uri)) {
                    for (bookmark in bookmarks) {
                        ensureActive()
                        val frame = retriever.smallFrame(bookmark.position) ?: continue
                        value = value + (bookmark.position to frame)
                    }
                }
            } finally {
                retriever.release()
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bookmarks") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                )
                bookmarks.forEach { bookmark ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                player.seekTo(bookmark.position)
                                onDismiss()
                            }
                            .padding(vertical = 6.dp),
                    ) {
                        thumbnails[bookmark.position]?.let {
                            Image(it.asImageBitmap(), null, Modifier.size(72.dp, 44.dp))
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                            if (bookmark.name.isNotEmpty()) Text(bookmark.name)
                            Text(Util.getStringForTime(StringBuilder(), java.util.Formatter(), bookmark.position))
                        }
                        TextButton(onClick = { save(bookmarks - bookmark) }) { Text("✕") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val position = player.currentPosition
                    val added = VideoBookmark(position, name.replace('\t', ' ').trim())
                    save(listOf(added) + bookmarks)
                    name = ""
                },
            ) { Text("Add current") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SleepDialog(onDismiss: () -> Unit) {
    @Composable
    fun Option(label: String, onClick: () -> Unit) {
        Text(
            text = label,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    onClick()
                    onDismiss()
                }
                .padding(12.dp),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                listOf(15, 30, 45, 60).forEach { minutes ->
                    val mark = if (SleepTimer.minutes == minutes) " ✓" else ""
                    Option("$minutes minutes$mark") { SleepTimer.start(minutes) }
                }
                Option("End of video" + if (SleepTimer.endOfVideo) " ✓" else "") { SleepTimer.stopAtEndOfVideo() }
                Option("Off") { SleepTimer.cancel() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun PlaylistDialog(uri: String, onDismiss: () -> Unit) {
    val repository = rememberPlaylists() ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playlists by remember(repository) { repository.observePlaylists() }.collectAsState(initial = emptyList())
    var name by remember { mutableStateOf("") }
    fun finish(action: suspend () -> Unit) {
        scope.launch {
            action()
            Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to playlist") },
        text = {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                playlists.filter { it.type == PlaylistType.LOCAL }.forEach { playlist ->
                    Text(
                        text = playlist.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { finish { repository.addVideos(playlist.id, listOf(uri)) } }
                            .padding(12.dp),
                    )
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("New playlist") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { finish { repository.create(name.trim(), listOf(uri)) } },
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
