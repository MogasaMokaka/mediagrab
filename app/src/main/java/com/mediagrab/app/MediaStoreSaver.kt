package com.mediagrab.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Copies a finished download into the shared media collection, one album per platform.
 * Uses MediaStore with IS_PENDING, so no storage permission is needed on Android 10+ (minSdk 29).
 * Pictures/ accepts both photos and videos, so a mixed post stays together in one album. The album name starts with
 * "MediaGrab" because Samsung Gallery merges albums that share a name.
 */
object MediaStoreSaver {

    fun album(platform: String) = "${Environment.DIRECTORY_PICTURES}/MediaGrab $platform"

    fun save(context: Context, source: File, name: String, ext: String, platform: String): Uri {
        val mime = Formatters.mime(ext)
        val resolver = context.contentResolver
        val collection = if (mime.startsWith("video/")) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$ext")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, album(platform))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("MediaStore refused to create an entry")
        try {
            val out = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Could not open MediaStore output stream")
            out.use { o -> source.inputStream().use { it.copyTo(o, 256 * 1024) } }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }
}
