package com.mediagrab.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Copies a finished download from the app cache into the shared Movies/MediaGrab collection.
 * Uses MediaStore with IS_PENDING, so no storage permission is needed on Android 10+ (minSdk 29)
 * and the video shows up in the gallery as soon as IS_PENDING is cleared.
 */
object MediaStoreSaver {

    const val RELATIVE_DIR = "MediaGrab"

    fun saveVideo(context: Context, source: File, displayName: String, mime: String): Uri {
        val resolver = context.contentResolver
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$RELATIVE_DIR")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("MediaStore refused to create an entry")
        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Could not open MediaStore output stream")
            out.use { o -> source.inputStream().use { it.copyTo(o, 256 * 1024) } }
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        // Remove the cache copy only after the gallery copy is complete.
        source.delete()
        return uri
    }
}
