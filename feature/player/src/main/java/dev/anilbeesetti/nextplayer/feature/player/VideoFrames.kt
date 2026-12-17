package dev.anilbeesetti.nextplayer.feature.player

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.media3.common.Player
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MediaMetadataRetriever.openLocal(context: Context, uri: String): Boolean {
    val parsed = uri.toUri()
    if (parsed.scheme != "content" && parsed.scheme != "file") return false
    return runCatching { setDataSource(context, parsed) }.isSuccess
}

internal fun MediaMetadataRetriever.smallFrame(positionMs: Long): Bitmap? = runCatching {
    val timeUs = positionMs * 1000
    val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        getScaledFrameAtTime(timeUs, option, 320, 320)
    } else {
        getFrameAtTime(timeUs, option)?.let {
            Bitmap.createScaledBitmap(it, 320, (320 * it.height / it.width).coerceAtLeast(1), true)
        }
    }
}.getOrNull()

@Composable
internal fun SeekPreview(player: Player, positionMs: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uri = player.currentMediaItem?.mediaId ?: return
    val latest by rememberUpdatedState(positionMs)
    val frame by produceState<Bitmap?>(null, uri) {
        val retriever = MediaMetadataRetriever()
        try {
            if (withContext(Dispatchers.IO) { retriever.openLocal(context, uri) }) {
                snapshotFlow { latest }.conflate().collect { position ->
                    value = withContext(Dispatchers.IO) { retriever.smallFrame(position) }
                }
            }
        } finally {
            retriever.release()
        }
    }
    frame?.let {
        Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = modifier.size(160.dp, 90.dp))
    }
}

private fun View.findVideoView(): View? = when (this) {
    is SurfaceView, is TextureView -> this
    is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findVideoView() }
    else -> null
}

internal fun takeScreenshot(activity: Activity, player: Player, mirrored: Boolean) {
    fun fail() = Toast.makeText(activity, "Screenshot failed", Toast.LENGTH_SHORT).show()
    val view = activity.window.decorView.findVideoView() ?: return run { fail() }
    val size = player.videoSize
    val width = (size.width * size.pixelWidthHeightRatio).toInt().takeIf { it > 0 } ?: view.width
    val height = size.height.takeIf { it > 0 } ?: view.height
    if (width <= 0 || height <= 0) return run { fail() }
    when (view) {
        is TextureView -> {
            val bitmap = view.getBitmap(width, height) ?: return run { fail() }
            val flip = Matrix().apply { if (mirrored) preScale(-1f, 1f) }
            saveScreenshot(activity, Bitmap.createBitmap(bitmap, 0, 0, width, height, flip, true))
        }
        is SurfaceView -> {
            if (!view.holder.surface.isValid) return run { fail() }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(
                view,
                bitmap,
                { result -> if (result == PixelCopy.SUCCESS) saveScreenshot(activity, bitmap) else fail() },
                Handler(Looper.getMainLooper()),
            )
        }
    }
}

private fun saveScreenshot(context: Context, bitmap: Bitmap) {
    val appContext = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
        val name = "PerfectPlayer_${System.currentTimeMillis()}.png"
        fun OutputStream.writePng() = use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val message = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PerfectPlayer")
                }
                val resolver = appContext.contentResolver
                val target = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
                checkNotNull(resolver.openOutputStream(target)).writePng()
                "Saved to Pictures/PerfectPlayer"
            } else {
                // Old Android: public folder if permitted, otherwise the app's own folder.
                val public = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "PerfectPlayer")
                val folder = if ((public.isDirectory || public.mkdirs()) && public.canWrite()) {
                    public
                } else {
                    checkNotNull(appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES))
                }
                val file = File(folder, name)
                file.outputStream().writePng()
                android.media.MediaScannerConnection.scanFile(appContext, arrayOf(file.path), null, null)
                "Saved: ${file.path}"
            }
        }.getOrDefault("Screenshot failed")
        withContext(Dispatchers.Main) { Toast.makeText(appContext, message, Toast.LENGTH_LONG).show() }
    }
}
