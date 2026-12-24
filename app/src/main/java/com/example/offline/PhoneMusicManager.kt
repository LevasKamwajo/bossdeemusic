package com.example.offline

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.model.LocalFolder
import com.example.model.LocalPlaylist
import com.example.model.LocalSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class PhoneMusicManager(private val appContext: Context) {

    private val dbFile = File(appContext.filesDir, "offline_player_db.json")
    private val tempDbFile = File(appContext.filesDir, "offline_player_db.json.tmp")
    private val coversDir = File(appContext.filesDir, "phone_covers").apply { mkdirs() }

    private val _songs = MutableStateFlow<List<LocalSong>>(emptyList())
    val songs: StateFlow<List<LocalSong>> = _songs.asStateFlow()

    private val _folders = MutableStateFlow<List<LocalFolder>>(emptyList())
    val folders: StateFlow<List<LocalFolder>> = _folders.asStateFlow()

    private val _playlists = MutableStateFlow<List<LocalPlaylist>>(emptyList())
    val playlists: StateFlow<List<LocalPlaylist>> = _playlists.asStateFlow()

    private val _favouriteIds = MutableStateFlow<Set<String>>(emptySet())
    val favouriteIds: StateFlow<Set<String>> = _favouriteIds.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val supportedExtensions = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "m4b")

    init {
        loadFromDisk()
    }

    suspend fun importAudioUris(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        _isScanning.value = true
        try {
            val currentByUri = _songs.value.associateBy { it.uriString }.toMutableMap()
            var addedCount = 0
            for (uri in uris) {
                takePersistableReadPermission(uri)
                val uriStr = uri.toString()
                if (currentByUri.containsKey(uriStr)) continue
                val extracted = extractSongMetadata(uri, folderUri = "")
                if (extracted != null) {
                    currentByUri[uriStr] = extracted
                    addedCount++
                }
            }
            if (addedCount > 0) {
                _songs.value = currentByUri.values.sortedByDescending { it.addedAtMs }
                saveToDisk()
            }
            addedCount
        } finally {
            _isScanning.value = false
        }
    }

    suspend fun importOrBuildSingleUri(uri: Uri): LocalSong? = withContext(Dispatchers.IO) {
        takePersistableReadPermission(uri)
        val existing = _songs.value.firstOrNull { it.uriString == uri.toString() }
        if (existing != null) return@withContext existing
        val extracted = extractSongMetadata(uri, folderUri = "") ?: return@withContext null
        _songs.value = listOf(extracted) + _songs.value
        saveToDisk()
        extracted
    }

    suspend fun addAndScanFolder(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        _isScanning.value = true
        try {
            takePersistableReadPermission(treeUri)
            val treeStr = treeUri.toString()
            val folderName = resolveTreeDisplayName(treeUri)
            val updatedFolders = _folders.value.toMutableList()
            if (updatedFolders.none { it.uriString == treeStr }) {
                updatedFolders.add(
                    LocalFolder(
                        uriString = treeStr,
                        displayName = folderName,
                        addedAtMs = System.currentTimeMillis()
                    )
                )
                _folders.value = updatedFolders.sortedBy { it.displayName.lowercase() }
            }
            val added = scanFolderTree(treeUri, treeStr)
            saveToDisk()
            added
        } finally {
            _isScanning.value = false
        }
    }

    suspend fun rescanAllFolders(): Int = withContext(Dispatchers.IO) {
        val currentFolders = _folders.value
        if (currentFolders.isEmpty()) return@withContext 0
        _isScanning.value = true
        try {
            var totalAdded = 0
            for (folder in currentFolders) {
                totalAdded += runCatching {
                    scanFolderTree(Uri.parse(folder.uriString), folder.uriString)
                }.getOrDefault(0)
            }
            saveToDisk()
            totalAdded
        } finally {
            _isScanning.value = false
        }
    }

    private fun scanFolderTree(treeUri: Uri, folderUriStr: String): Int {
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return 0
        }
        val audioUris = mutableListOf<Uri>()
        collectAudioUrisRecursive(treeUri, rootDocId, audioUris, depth = 0)

        val currentByUri = _songs.value.associateBy { it.uriString }.toMutableMap()
        var addedCount = 0
        for (docUri in audioUris) {
            val uriStr = docUri.toString()
            if (currentByUri.containsKey(uriStr)) continue
            val song = extractSongMetadata(docUri, folderUri = folderUriStr)
            if (song != null) {
                currentByUri[uriStr] = song
                addedCount++
            }
        }
        if (addedCount > 0) {
            _songs.value = currentByUri.values.sortedByDescending { it.addedAtMs }
        }
        return addedCount
    }

    private fun collectAudioUrisRecursive(
        treeUri: Uri,
        parentDocId: String,
        out: MutableList<Uri>,
        depth: Int
    ) {
        if (depth > 4 || out.size >= 1500) return
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        } catch (_: Exception) {
            return
        }
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext() && out.size < 1500) {
                    val docId = if (idCol >= 0) cursor.getString(idCol).orEmpty() else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        collectAudioUrisRecursive(treeUri, docId, out, depth + 1)
                    } else if (isSupportedAudio(name, mime)) {
                        out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))
                    }
                }
            }
        }
    }

    suspend fun removeSong(songId: String) = withContext(Dispatchers.IO) {
        val removed = _songs.value.firstOrNull { it.id == songId } ?: return@withContext
        _songs.value = _songs.value.filterNot { it.id == songId }
        _favouriteIds.value = _favouriteIds.value - songId
        _playlists.value = _playlists.value.map { playlist ->
            playlist.copy(songIds = playlist.songIds.filterNot { it == songId })
        }
        if (removed.localCoverPath.isNotBlank()) {
            runCatching { File(removed.localCoverPath).delete() }
        }
        saveToDisk()
    }

    suspend fun removeFolder(folderUri: String) = withContext(Dispatchers.IO) {
        _folders.value = _folders.value.filterNot { it.uriString == folderUri }
        val removedIds = _songs.value.filter { it.folderUri == folderUri }.map { it.id }.toSet()
        if (removedIds.isNotEmpty()) {
            _songs.value.filter { it.id in removedIds && it.localCoverPath.isNotBlank() }
                .forEach { runCatching { File(it.localCoverPath).delete() } }
            _songs.value = _songs.value.filterNot { it.id in removedIds }
            _favouriteIds.value = _favouriteIds.value - removedIds
            _playlists.value = _playlists.value.map { playlist ->
                playlist.copy(songIds = playlist.songIds.filterNot { it in removedIds })
            }
        }
        saveToDisk()
    }

    suspend fun toggleFavourite(songId: String): Boolean = withContext(Dispatchers.IO) {
        val next = _favouriteIds.value.toMutableSet()
        val nowFav = if (next.contains(songId)) {
            next.remove(songId)
            false
        } else {
            next.add(songId)
            true
        }
        _favouriteIds.value = next
        saveToDisk()
        nowFav
    }

    suspend fun recordPlay(songId: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var changed = false
        _songs.value = _songs.value.map { song ->
            if (song.id == songId) {
                changed = true
                song.copy(lastPlayedMs = now, playCount = song.playCount + 1)
            } else song
        }
        if (changed) saveToDisk()
    }

    suspend fun createPlaylist(name: String): LocalPlaylist? = withContext(Dispatchers.IO) {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return@withContext null
        val playlist = LocalPlaylist(
            id = "pl_" + UUID.randomUUID().toString().take(8),
            name = cleaned,
            songIds = emptyList(),
            createdAtMs = System.currentTimeMillis()
        )
        _playlists.value = _playlists.value + playlist
        saveToDisk()
        playlist
    }

    suspend fun renamePlaylist(playlistId: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return@withContext false
        _playlists.value = _playlists.value.map {
            if (it.id == playlistId) it.copy(name = cleaned) else it
        }
        saveToDisk()
        true
    }

    suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        _playlists.value = _playlists.value.filterNot { it.id == playlistId }
        saveToDisk()
    }

    suspend fun addSongToPlaylist(playlistId: String, songId: String): Boolean = withContext(Dispatchers.IO) {
        var added = false
        _playlists.value = _playlists.value.map { playlist ->
            if (playlist.id == playlistId && !playlist.songIds.contains(songId)) {
                added = true
                playlist.copy(songIds = playlist.songIds + songId)
            } else playlist
        }
        if (added) saveToDisk()
        added
    }

    suspend fun removeSongFromPlaylist(playlistId: String, songId: String) = withContext(Dispatchers.IO) {
        _playlists.value = _playlists.value.map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(songIds = playlist.songIds.filterNot { it == songId })
            } else playlist
        }
        saveToDisk()
    }

    suspend fun clearLibrary() = withContext(Dispatchers.IO) {
        _songs.value.forEach { song ->
            if (song.localCoverPath.isNotBlank()) {
                runCatching { File(song.localCoverPath).delete() }
            }
        }
        _songs.value = emptyList()
        _folders.value = emptyList()
        _playlists.value = emptyList()
        _favouriteIds.value = emptySet()
        saveToDisk()
    }

    private fun extractSongMetadata(uri: Uri, folderUri: String): LocalSong? {
        val uriStr = uri.toString()
        val id = "loc_" + sha1Short(uriStr)
        val (displayName, sizeBytes) = queryDisplayNameAndSize(uri)
        val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Audio Track" }

        var title = fallbackTitle
        var artist = "Unknown Artist"
        var album = "Phone Storage"
        var durationMs = 0L
        var coverPath = ""

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
            val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
            val metaAlbumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()
            val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()
            val metaDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

            if (!metaTitle.isNullOrBlank()) title = metaTitle
            artist = when {
                !metaArtist.isNullOrBlank() -> metaArtist
                !metaAlbumArtist.isNullOrBlank() -> metaAlbumArtist
                else -> "Unknown Artist"
            }
            if (!metaAlbum.isNullOrBlank()) album = metaAlbum
            durationMs = metaDur.coerceAtLeast(0L)

            val artBytes = retriever.embeddedPicture
            if (artBytes != null && artBytes.isNotEmpty()) {
                val artFile = File(coversDir, "$id.jpg")
                runCatching {
                    artFile.writeBytes(artBytes)
                    coverPath = artFile.absolutePath
                }
            }
        } catch (_: Exception) {
            // Fall back cleanly to filename metadata
        } finally {
            runCatching { retriever.release() }
        }

        return LocalSong(
            id = id,
            title = title,
            artist = artist,
            albumName = album,
            uriString = uriStr,
            localCoverPath = coverPath,
            durationMs = durationMs,
            fileSizeBytes = sizeBytes,
            folderUri = folderUri,
            addedAtMs = System.currentTimeMillis()
        )
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        var size = 0L
        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { if (it.isNotBlank()) name = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                }
            }
        }
        return name to size
    }

    private fun resolveTreeDisplayName(treeUri: Uri): String {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.substringAfter(':').substringAfterLast('/').ifBlank { docId }
        }.getOrElse {
            treeUri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Music Folder" } ?: "Music Folder"
        }
    }

    private fun isSupportedAudio(fileName: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/")) return true
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in supportedExtensions
    }

    private fun takePersistableReadPermission(uri: Uri) {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun sha1Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun loadFromDisk() {
        if (!dbFile.exists()) return
        runCatching {
            val root = JSONObject(dbFile.readText())
            val songsArr = root.optJSONArray("songs") ?: JSONArray()
            val loadedSongs = mutableListOf<LocalSong>()
            for (i in 0 until songsArr.length()) {
                val obj = songsArr.optJSONObject(i) ?: continue
                val uriStr = obj.optString("uriString")
                if (uriStr.isBlank()) continue
                val cover = obj.optString("localCoverPath")
                val validCover = if (cover.isNotBlank() && File(cover).exists()) cover else ""
                loadedSongs.add(
                    LocalSong(
                        id = obj.optString("id"),
                        title = obj.optString("title", "Audio Track"),
                        artist = obj.optString("artist", "Unknown Artist"),
                        albumName = obj.optString("albumName", "Phone Storage"),
                        uriString = uriStr,
                        localCoverPath = validCover,
                        durationMs = obj.optLong("durationMs", 0L),
                        fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                        folderUri = obj.optString("folderUri", ""),
                        addedAtMs = obj.optLong("addedAtMs", 0L),
                        lastPlayedMs = obj.optLong("lastPlayedMs", 0L),
                        playCount = obj.optInt("playCount", 0)
                    )
                )
            }
            _songs.value = loadedSongs

            val foldersArr = root.optJSONArray("folders") ?: JSONArray()
            val loadedFolders = mutableListOf<LocalFolder>()
            for (i in 0 until foldersArr.length()) {
                val obj = foldersArr.optJSONObject(i) ?: continue
                val uriStr = obj.optString("uriString")
                if (uriStr.isBlank()) continue
                loadedFolders.add(
                    LocalFolder(
                        uriString = uriStr,
                        displayName = obj.optString("displayName", "Music Folder"),
                        addedAtMs = obj.optLong("addedAtMs", 0L)
                    )
                )
            }
            _folders.value = loadedFolders

            val playlistsArr = root.optJSONArray("playlists") ?: JSONArray()
            val loadedPlaylists = mutableListOf<LocalPlaylist>()
            for (i in 0 until playlistsArr.length()) {
                val obj = playlistsArr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val name = obj.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                val songIdsArr = obj.optJSONArray("songIds") ?: JSONArray()
                val songIds = mutableListOf<String>()
                for (j in 0 until songIdsArr.length()) {
                    val sid = songIdsArr.optString(j)
                    if (sid.isNotBlank()) songIds.add(sid)
                }
                loadedPlaylists.add(
                    LocalPlaylist(
                        id = id,
                        name = name,
                        songIds = songIds,
                        createdAtMs = obj.optLong("createdAtMs", 0L)
                    )
                )
            }
            _playlists.value = loadedPlaylists

            val favsArr = root.optJSONArray("favouriteIds") ?: JSONArray()
            val favs = mutableSetOf<String>()
            for (i in 0 until favsArr.length()) {
                val fid = favsArr.optString(i)
                if (fid.isNotBlank()) favs.add(fid)
            }
            _favouriteIds.value = favs
        }
    }

    private fun saveToDisk() {
        runCatching {
            val root = JSONObject()
            val songsArr = JSONArray()
            _songs.value.forEach { s ->
                songsArr.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("title", s.title)
                        put("artist", s.artist)
                        put("albumName", s.albumName)
                        put("uriString", s.uriString)
                        put("localCoverPath", s.localCoverPath)
                        put("durationMs", s.durationMs)
                        put("fileSizeBytes", s.fileSizeBytes)
                        put("folderUri", s.folderUri)
                        put("addedAtMs", s.addedAtMs)
                        put("lastPlayedMs", s.lastPlayedMs)
                        put("playCount", s.playCount)
                    }
                )
            }
            root.put("songs", songsArr)

            val foldersArr = JSONArray()
            _folders.value.forEach { f ->
                foldersArr.put(
                    JSONObject().apply {
                        put("uriString", f.uriString)
                        put("displayName", f.displayName)
                        put("addedAtMs", f.addedAtMs)
                    }
                )
            }
            root.put("folders", foldersArr)

            val playlistsArr = JSONArray()
            _playlists.value.forEach { p ->
                val idsArr = JSONArray()
                p.songIds.forEach { idsArr.put(it) }
                playlistsArr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("songIds", idsArr)
                        put("createdAtMs", p.createdAtMs)
                    }
                )
            }
            root.put("playlists", playlistsArr)

            val favsArr = JSONArray()
            _favouriteIds.value.forEach { favsArr.put(it) }
            root.put("favouriteIds", favsArr)

            tempDbFile.writeText(root.toString())
            if (!tempDbFile.renameTo(dbFile)) {
                dbFile.writeText(root.toString())
                tempDbFile.delete()
            }
        }
    }
}
