package souch.smp.backup

import android.app.Activity
import android.net.Uri
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.json.Json
import souch.smp.RowSong
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Manages saving and loading of BackupData using the Storage Access Framework.
 */
class BackupManager(private val activity: Activity) {
    @OptIn(InternalSerializationApi::class)
    fun saveData(uri: Uri, songsToBackup: List<RowSong>): Boolean {
        val songEntries = songsToBackup
            .distinctBy { it.getBackupId() }
            .map { song ->
                RowSongEntry(
                    id = song.getBackupId(),
                    rating = song.getRating()
                )
            }

        return try {
            val backupData = BackupData(rowSongs = songEntries)
            val json = Json {
                prettyPrint = true
                encodeDefaults = true
            }
            val jsonString = json.encodeToString(BackupData.serializer(), backupData)

            val outputStream = activity.contentResolver.openOutputStream(uri) ?: return false
            outputStream.use { out ->
                ZipOutputStream(out).use { zipOut ->
                    val zipEntry = ZipEntry("smp_backup.json")
                    zipOut.putNextEntry(zipEntry)
                    zipOut.write(jsonString.toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    @OptIn(InternalSerializationApi::class)
    fun loadData(uri: Uri): BackupData? {
        return try {
            val json = Json { ignoreUnknownKeys = true }
            activity.contentResolver.openInputStream(uri)?.use { inputStream ->
                ZipInputStream(inputStream).use { zipIn ->
                    var entry = zipIn.nextEntry
                    while (entry != null) {
                        if (entry.name == "smp_backup.json") {
                            val jsonString = BufferedReader(InputStreamReader(zipIn, Charsets.UTF_8)).readText()
                            return json.decodeFromString(BackupData.serializer(), jsonString)
                        }
                        entry = zipIn.nextEntry
                    }
                }
            }
            null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
