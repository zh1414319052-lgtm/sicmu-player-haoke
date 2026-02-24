package souch.smp.backup

import android.app.Activity
import android.net.Uri
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.json.Json
import souch.smp.RowSong
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Manages saving and loading of BackupData using the Storage Access Framework.
 */
class BackupManager(private val activity: Activity) {
    @OptIn(InternalSerializationApi::class)
    fun saveData(uri: Uri, songsToBackup: List<RowSong>) {
        val songEntries = songsToBackup.map { song ->
            RowSongEntry(
                id = song.getBackupId(),
                rating = song.getRating()
            )
        }

        try {
            // Encode the data class to a JSON string using the explicit serializer
            val backupData = BackupData(rowSongs = songEntries)
            val jsonString =
                Json { prettyPrint = true }.encodeToString(BackupData.serializer(), backupData)

            // Use the activity's ContentResolver to open an OutputStream and write the data
            activity.contentResolver.openOutputStream(uri)?.use { outputStream ->
                ZipOutputStream(outputStream).use { zipOut ->
                    val zipEntry = ZipEntry("backup.json")
                    zipOut.putNextEntry(zipEntry)
                    zipOut.write(jsonString.toByteArray())
                    zipOut.closeEntry()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
