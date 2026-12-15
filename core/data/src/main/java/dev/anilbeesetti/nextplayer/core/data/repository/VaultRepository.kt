package dev.anilbeesetti.nextplayer.core.data.repository

import dev.anilbeesetti.nextplayer.core.model.MediaInfo
import dev.anilbeesetti.nextplayer.core.model.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface VaultRepository {

    fun observeHiddenVideos(): Flow<List<Video>>

    /** Progress of the running hide/unhide operation, or `null` when idle. */
    val progress: StateFlow<VaultProgress?>

    /** Cancels the running hide/unhide operation (files already moved stay moved). */
    fun cancelOperation()

    /** Moves [videos] into the vault and records them as hidden. */
    suspend fun hideVideos(videos: List<Video>)

    /** Moves the given vault [videos] back to their original locations. */
    suspend fun unhideVideos(videos: List<Video>): UnhideResult

    /** Permanently deletes the given vault [videos] (both the file and the record). */
    suspend fun deleteHiddenVideos(videos: List<Video>)

    suspend fun getHiddenVideoInfo(id: Long): MediaInfo?
}

/**
 * Outcome of an unhide operation.
 *
 * @param relocatedCount number of videos that couldn't be restored to their original folder
 *   (e.g. a custom folder or storage root, which scoped storage disallows) and were instead
 *   placed in the fallback directory.
 */
data class UnhideResult(val relocatedCount: Int = 0)

enum class VaultOperation { HIDE, UNHIDE }

data class VaultProgress(
    val operation: VaultOperation,
    val done: Int,
    val total: Int,
    val currentName: String? = null,
)
