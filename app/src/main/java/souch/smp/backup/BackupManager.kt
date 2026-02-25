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
    fun saveData(uri: Uri, songsToBackup: List<RowSong>) {
        val songEntries = songsToBackup
            .distinctBy { it.getBackupId() }
            .map { song ->
                RowSongEntry(
                    id = song.getBackupId(),
                    rating = song.getRating()
                )
            }

        try {
            // Encode the data class to a JSON string using the explicit serializer
            val backupData = BackupData(rowSongs = songEntries)
            val json = Json {
                prettyPrint = true
                encodeDefaults = true
            }
            val jsonString = json.encodeToString(BackupData.serializer(), backupData)

            // Use the activity's ContentResolver to open an OutputStream and write the data
            activity.contentResolver.openOutputStream(uri)?.use { outputStream ->
                ZipOutputStream(outputStream).use { zipOut ->
                    val zipEntry = ZipEntry("smp_backup.json")
                    zipOut.putNextEntry(zipEntry)
                    zipOut.write(jsonString.toByteArray())
                    zipOut.closeEntry()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @OptIn(InternalSerializationApi::class)
    fun loadData(uri: Uri): BackupData? {
        return try {
            // 1. Open the URI provided by the file picker
            activity.contentResolver.openInputStream(uri)?.use { inputStream ->
                // 2. Wrap the stream to handle the ZIP format
                ZipInputStream(inputStream).use { zipIn ->
                    var entry = zipIn.nextEntry
                    // 3. Loop through entries until we find "backup.json"
                    while (entry != null) {
                        if (entry.name == "smp_backup.json") {
                            // 4. Read the JSON content from the entry
                            val jsonString = BufferedReader(InputStreamReader(zipIn)).readText()

                            // 5. Decode the JSON string back into our data class
                            return Json.decodeFromString(BackupData.serializer(), jsonString)
                        }
                        entry = zipIn.nextEntry
                    }
                }
            }
            // Return null if "backup.json" was not found in the zip
            null
        } catch (e: Exception) {
            e.printStackTrace()
            // Return null if any error occurs (file not found, parsing error, etc.)
            null
        }
    }
}