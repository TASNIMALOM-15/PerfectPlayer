package dev.anilbeesetti.nextplayer.core.data.repository

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.anilbeesetti.nextplayer.core.common.Logger
import dev.anilbeesetti.nextplayer.core.common.Utils
import dev.anilbeesetti.nextplayer.core.data.mappers.toAudioStreamInfo
import dev.anilbeesetti.nextplayer.core.data.mappers.toSubtitleStreamInfo
import dev.anilbeesetti.nextplayer.core.data.mappers.toVideoStreamInfo
import dev.anilbeesetti.nextplayer.core.database.dao.HiddenVideoDao
import dev.anilbeesetti.nextplayer.core.database.dao.MediumStateDao
import dev.anilbeesetti.nextplayer.core.database.entities.HiddenVideoEntity
import dev.anilbeesetti.nextplayer.core.media.services.MediaOperationsService
import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.model.Video
import io.github.anilbeesetti.nextlib.mediainfo.MediaInfoBuilder
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

@Single
class LocalVaultRepository(
    private val hiddenVideoDao: HiddenVideoDao,
    private val mediumStateDao: MediumStateDao,
    private val mediaOperationsService: MediaOperationsService,
    private val context: Context,
) : VaultRepository {

    private val vaultMutationMutex = Mutex()

    // Vault operations outlive the screen that started them, so they run in an app-level scope
    // and are kept alive by VaultOperationService.
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val progressState = MutableStateFlow<VaultProgress?>(value = null)
    private var activeJob: Job? = null

    override val progress: StateFlow<VaultProgress?> = progressState.asStateFlow()

    override fun cancelOperation() {
        activeJob?.cancel()
    }

    private fun bump(operation: VaultOperation, total: Int, name: String?) {
        progressState.update {
            VaultProgress(
                operation = operation,
                done = (it?.done ?: 0) + 1,
                total = total,
                currentName = name,
            )
        }
    }

    private suspend fun <T> runInBackground(
        operation: VaultOperation,
        total: Int,
        onCancelled: () -> T,
        block: suspend () -> T,
    ): T {
        val job = appScope.async {
            vaultMutationMutex.withLock {
                progressState.value = VaultProgress(operation = operation, done = 0, total = total)
                VaultOperationService.start(context)
                try {
                    block()
                } finally {
                    progressState.value = null
                }
            }
        }
        activeJob = job
        return try {
            job.await()
        } catch (e: CancellationException) {
            // Cancelled via cancelOperation(): the caller itself is still active.
            currentCoroutineContext().ensureActive()
            onCancelled()
        }
    }
    private val pendingVaultPaths = MutableStateFlow<Set<String>>(value = emptySet())

    private val vaultDir: File by lazy {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        File(
            base,
            VAULT_DIR_NAME,
        ).apply { if (!exists()) mkdirs() }
    }

    override fun observeHiddenVideos(): Flow<List<Video>> = combine(
        hiddenVideoDao.getAll(),
        flow2 = pendingVaultPaths,
    ) {
            entities,
            pendingPaths,
        ->
        entities
            .filter { it.vaultPath !in pendingPaths && File(it.vaultPath).exists() }
            .map { it.toVideo() }
    }

    override suspend fun hideVideos(videos: List<Video>): Unit = runInBackground(
        operation = VaultOperation.HIDE,
        total = videos.size,
        onCancelled = { },
    ) {
        val reservations = reserveVideos(videos = videos)
        if (reservations.isEmpty()) return@runInBackground

        try {
            val moveResult = try {
                val names = videos.associate { it.uriString.toUri() to it.nameWithExtension }
                Result.success(
                    mediaOperationsService.moveMediaWithProgress(
                        targets = reservations.associate { it.sourceUri to it.destination },
                        onFileMoved = { uri ->
                            bump(VaultOperation.HIDE, videos.size, names[uri])
                        },
                    ),
                )
            } catch (e: Exception) {
                Result.failure(exception = e)
            }
            reconcileReservations(
                reservations = reservations,
                moveResult = moveResult,
            )
            moveResult.exceptionOrNull()?.let { if (it is CancellationException) throw it }
        } finally {
            revealReservations(reservations.map { it.destination.absolutePath })
        }
    }

    private suspend fun reserveVideos(videos: List<Video>): List<HideReservation> {
        if (videos.isEmpty()) return emptyList()
        val destinations = videos.map { createVaultDestination(it.nameWithExtension) }
        val paths = destinations.map { it.absolutePath }
        pendingVaultPaths.update { it + paths }
        val rowIds = try {
            hiddenVideoDao.insertAll(
                videos.mapIndexed { i, video -> video.toHiddenVideoEntity(destinations[i]) },
            )
        } catch (e: CancellationException) {
            cleanUpReservations(vaultPaths = paths)
            throw e
        } catch (e: Exception) {
            // Batch insert failed as a whole: fall back to per-video reservations.
            cleanUpReservations(vaultPaths = paths)
            return reserveVideosOneByOne(videos = videos)
        }
        return videos.mapIndexed { i, video ->
            HideReservation(
                rowId = rowIds[i],
                sourceUri = video.uriString.toUri(),
                destination = destinations[i],
            )
        }
    }

    private suspend fun reserveVideosOneByOne(videos: List<Video>): List<HideReservation> {
        val attemptedVaultPaths = mutableListOf<String>()
        return try {
            videos.mapNotNull { video ->
                val destination = createVaultDestination(video.nameWithExtension)
                attemptedVaultPaths += destination.absolutePath
                pendingVaultPaths.update { it + destination.absolutePath }
                val rowId = try {
                    hiddenVideoDao.insert(video.toHiddenVideoEntity(destination = destination))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    cleanUpReservations(vaultPaths = listOf(destination.absolutePath))
                    return@mapNotNull null
                }
                HideReservation(
                    rowId = rowId,
                    video.uriString.toUri(),
                    destination = destination,
                )
            }
        } catch (e: Exception) {
            cleanUpReservations(vaultPaths = attemptedVaultPaths)
            throw e
        }
    }

    private fun Video.toHiddenVideoEntity(destination: File): HiddenVideoEntity = HiddenVideoEntity(
        vaultPath = destination.absolutePath,
        originalPath = path,
        displayName = nameWithExtension,
        duration = duration,
        size = size,
        width = width,
        height = height,
        hiddenAt = System.currentTimeMillis(),
    )

    private data class HideReservation(val rowId: Long, val sourceUri: Uri, val destination: File)

    private fun createVaultDestination(displayName: String): File {
        val extension = File(displayName).extension.takeIf { it.isNotBlank() }
        val suffix = extension?.let { ".$it" }.orEmpty()
        return generateSequence {
            File(
                vaultDir,
                "${UUID.randomUUID()}$suffix",
            )
        }
            .first { !it.exists() }
    }

    private suspend fun reconcileReservations(
        reservations: List<HideReservation>,
        moveResult: Result<Map<Uri, File?>>,
    ) {
        val movedFiles = moveResult.getOrNull()
        val (committed, failed) = reservations.partition { reservation ->
            // If moving threw, the destination is the only evidence that a move committed.
            reservation.destination.exists() &&
                (movedFiles == null || movedFiles[reservation.sourceUri] == reservation.destination)
        }
        withContext(context = NonCancellable) {
            if (failed.isNotEmpty()) {
                runCatching { hiddenVideoDao.deleteByIds(failed.map { it.rowId }) }
                    .onFailure {
                        logCleanupFailure(
                            operation = "delete failed hide reservations",
                            throwable = it,
                        )
                    }
            }
            if (committed.isNotEmpty()) {
                mediumStateDao.clearLastPlayedTimes(committed.map { it.sourceUri.toString() })
            }
        }
    }

    private suspend fun cleanUpReservations(vaultPaths: List<String>) {
        if (vaultPaths.isEmpty()) return
        withContext(context = NonCancellable) {
            runCatching { hiddenVideoDao.deleteByVaultPaths(vaultPaths = vaultPaths) }
                .onFailure {
                    logCleanupFailure(
                        operation = "delete reservations by vault path",
                        throwable = it,
                    )
                }
        }
        revealReservations(vaultPaths = vaultPaths)
    }

    private fun revealReservations(vaultPaths: List<String>) {
        pendingVaultPaths.update { it - vaultPaths.toSet() }
    }

    private fun logCleanupFailure(operation: String, throwable: Throwable) {
        Logger.logError(
            tag = TAG,
            message = "Failed to $operation: ${throwable.stackTraceToString()}",
        )
    }

    override suspend fun unhideVideos(videos: List<Video>): UnhideResult = runInBackground(
        operation = VaultOperation.UNHIDE,
        total = videos.size,
        onCancelled = { UnhideResult() },
    ) {
        val restoredIds = mutableListOf<Long>()
        var relocatedCount = 0
        try {
            withContext(Dispatchers.IO) {
                for (entity in entitiesFor(videos = videos)) {
                    val relocated = restoreToMediaStore(entity = entity)
                    if (relocated != null) {
                        // Record each restored file right away so a cancel can't orphan rows.
                        withContext(NonCancellable) {
                            hiddenVideoDao.deleteByIds(listOf(entity.id))
                        }
                        restoredIds += entity.id
                        if (relocated) relocatedCount++
                    }
                    bump(VaultOperation.UNHIDE, videos.size, entity.displayName)
                }
            }
        } catch (e: CancellationException) {
            // Partial results are already committed above.
        }
        UnhideResult(relocatedCount = relocatedCount)
    }

    /**
     * Instant restore: renames the vault file straight back to its original path. Fails (returns
     * `false`) when the destination exists or scoped storage refuses, and the caller falls back
     * to the MediaStore copy.
     */
    private fun tryRestoreByRename(entity: HiddenVideoEntity): Boolean {
        val source = File(entity.vaultPath)
        val destination = File(entity.originalPath)
        if (!source.exists() || destination.exists()) return false
        return try {
            destination.parentFile?.mkdirs()
            val moved = source.renameTo(destination)
            if (moved) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destination.absolutePath),
                    null,
                    null,
                )
            }
            moved
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Recreates the video in shared storage via a MediaStore insert, streams the vault file
     * into it, then deletes the vault copy. Returns `null` on failure, or whether the file had to
     * be relocated to the fallback directory (`true`) rather than its original folder (`false`).
     *
     * MediaStore is used for every API level because scoped storage (API 29+) forbids writing
     * directly into shared storage. On older versions the exact original path is restored via the
     * `DATA` column; on newer ones the folder is expressed as a `RELATIVE_PATH`.
     */
    private fun restoreToMediaStore(entity: HiddenVideoEntity): Boolean? {
        val vaultFile = File(entity.vaultPath)
        if (!vaultFile.exists()) return null
        if (tryRestoreByRename(entity = entity)) return false

        val resolver = context.contentResolver
        val inserted = insertPendingItem(entity = entity) ?: return null

        return try {
            resolver.openOutputStream(inserted.uri)?.use { output ->
                vaultFile.inputStream().use { it.copyTo(out = output, bufferSize = RESTORE_BUFFER_BYTES) }
            } ?: error(message = "Unable to open output stream for ${inserted.uri}")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    inserted.uri,
                    ContentValues().apply {
                        put(
                            MediaStore.MediaColumns.IS_PENDING,
                            0,
                        )
                    },
                    null,
                    null,
                )
            }
            vaultFile.delete()
            inserted.relocated
        } catch (e: Exception) {
            resolver.delete(
                inserted.uri,
                null,
                null,
            ) // roll back the partially-written entry
            null
        }
    }

    /**
     * Inserts an empty (pending) MediaStore row to receive the restored file.
     *
     * On API 29+ it tries the original folder first, then falls back to [DEFAULT_RESTORE_DIR] when
     * MediaStore rejects it — which happens for custom top-level folders (e.g. `ls/`) or files that
     * were at storage root, since scoped storage only permits the standard media directories.
     * Pre-scoped-storage, the exact original path is restored via the `DATA` column.
     */
    private fun insertPendingItem(entity: HiddenVideoEntity): InsertedItem? {
        val resolver = context.contentResolver
        val mimeType = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(File(entity.vaultPath).extension.lowercase()) ?: "video/*"

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    entity.displayName,
                )
                put(
                    MediaStore.MediaColumns.MIME_TYPE,
                    mimeType,
                )
                put(
                    MediaStore.MediaColumns.DATA,
                    entity.originalPath,
                )
            }
            val uri = runCatching {
                resolver.insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    values,
                )
            }.getOrNull()
            return uri?.let {
                InsertedItem(
                    uri = it,
                    relocated = false,
                )
            }
        }

        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val originalDir = relativePathFor(entity.originalPath)
        val candidateDirs = listOfNotNull(
            originalDir,
            DEFAULT_RESTORE_DIR,
        ).distinct()

        return candidateDirs.firstNotNullOfOrNull { relativePath ->
            val values = ContentValues().apply {
                put(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    entity.displayName,
                )
                put(
                    MediaStore.MediaColumns.MIME_TYPE,
                    mimeType,
                )
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    relativePath,
                )
                put(
                    MediaStore.MediaColumns.IS_PENDING,
                    1,
                )
            }
            runCatching {
                resolver.insert(
                    collection,
                    values,
                )
            }.getOrNull()
                ?.let {
                    InsertedItem(
                        uri = it,
                        relocated = relativePath != originalDir,
                    )
                }
        }
    }

    private data class InsertedItem(val uri: Uri, val relocated: Boolean)

    /**
     * The MediaStore `RELATIVE_PATH` (e.g. `DCIM/Camera/`) for [originalPath], or `null` when it
     * isn't under primary shared storage (root-level files, or a secondary volume).
     */
    private fun relativePathFor(originalPath: String): String? {
        val root = Environment.getExternalStorageDirectory().path
        val parent = File(originalPath).parent ?: return null
        if (!parent.startsWith(prefix = root)) return null
        return parent.removePrefix(prefix = root).trim('/').takeIf {
            it.isNotEmpty()
        }?.let { "$it/" }
    }

    override suspend fun deleteHiddenVideos(videos: List<Video>): Unit =
        vaultMutationMutex.withLock {
            val entities = entitiesFor(videos = videos)
            if (entities.isEmpty()) return@withLock
            entities.forEach { File(it.vaultPath).delete() }
            hiddenVideoDao.deleteByIds(entities.map { it.id })
        }

    override suspend fun getHiddenVideoInfo(id: Long): MediaInfo? {
        val entity = hiddenVideoDao.getById(id = id) ?: return null
        val video = entity.toVideo()
        val mediaInfo = runCatching {
            MediaInfoBuilder().from(
                context = context,
                uri = Uri.fromFile(File(entity.vaultPath)),
            ).build()
        }.getOrNull()

        return MediaInfo(
            video = video.copy(format = mediaInfo?.format),
            videoStream = mediaInfo?.videoStream?.toVideoStreamInfo(),
            audioStreams = mediaInfo?.audioStreams?.map { it.toAudioStreamInfo() } ?: emptyList(),
            subtitleStreams =
                mediaInfo?.subtitleStreams?.map { it.toSubtitleStreamInfo() } ?: emptyList(),
        ).also { mediaInfo?.release() }
    }

    /** Looks up the vault entities backing the given [videos] by their row id. */
    private suspend fun entitiesFor(videos: List<Video>): List<HiddenVideoEntity> {
        if (videos.isEmpty()) return emptyList()
        // Chunked to stay under SQLite's bound-parameter limit.
        return videos.map { it.id }.distinct().chunked(500).flatMap { hiddenVideoDao.getByIds(it) }
    }

    private fun fileProviderUri(file: File): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
    )

    private fun HiddenVideoEntity.toVideo(): Video {
        val uriString = fileProviderUri(file = File(vaultPath)).toString()
        return Video(
            id = id,
            path = vaultPath,
            parentPath = File(vaultPath).parent ?: "",
            duration = duration,
            uriString = uriString,
            nameWithExtension = displayName,
            width = width,
            height = height,
            size = size,
            dateModified = hiddenAt,
            dateAdded = hiddenAt / 1000L,
            formattedDuration = Utils.formatDurationMillis(millis = duration),
            formattedFileSize = Utils.formatFileSize(size = size),
        )
    }

    companion object {
        private const val TAG = "LocalVaultRepository"
        private const val VAULT_DIR_NAME = "vault"
        private const val RESTORE_BUFFER_BYTES = 1024 * 1024

        /** Fallback folder for videos whose original location MediaStore won't accept. */
        private val DEFAULT_RESTORE_DIR = Environment.DIRECTORY_MOVIES + "/"
    }
}
