package souch.smp.backup

import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.Serializable

@InternalSerializationApi @Serializable
data class RowSongEntry(
    val id: String,
    val rating: Int
)

@InternalSerializationApi @Serializable
data class BackupData(
    val backupVersion: Int = 1,
    val rowSongs: List<RowSongEntry> = emptyList()
)
