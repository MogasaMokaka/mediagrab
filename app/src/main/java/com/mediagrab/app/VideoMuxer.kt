package com.mediagrab.app

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Joins separately downloaded video and audio without re-encoding, using Android's own muxer. */
object VideoMuxer {

    private class Track(val extractor: MediaExtractor, val format: MediaFormat) {
        var out = -1
        var samples = 0
    }

    /** Returns the new file: .webm for VP8/VP9, otherwise .mp4. */
    fun mux(video: File, audio: File?, outBase: File): File {
        val tracks = mutableListOf<Track>()
        var muxer: MediaMuxer? = null
        var out: File? = null
        try {
            tracks += open(video, "video/") ?: error("No video track in the download")
            if (audio != null) {
                tracks += open(audio, "audio/") ?: error("No audio track in the download")
            } else {
                open(video, "audio/")?.let { tracks += it }
            }
            val webm = tracks[0].format.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/x-vnd.on2.vp")
            out = File(outBase.path + if (webm) ".webm" else ".mp4")
            val container =
                if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            muxer = MediaMuxer(out.path, container)
            tracks[0].format.let {
                if (it.containsKey(MediaFormat.KEY_ROTATION)) muxer.setOrientationHint(it.getInteger(MediaFormat.KEY_ROTATION))
            }
            tracks.forEach { it.out = muxer.addTrack(it.format) }
            muxer.start()
            copy(tracks, muxer)
            if (audio != null && tracks[1].samples == 0) error("The sound could not be joined to the video")
            muxer.stop()
            return out
        } catch (e: Exception) {
            out?.delete()
            throw e
        } finally {
            muxer?.release()
            tracks.forEach { it.extractor.release() }
        }
    }

    private fun open(file: File, mimePrefix: String): Track? {
        val ex = MediaExtractor()
        ex.setDataSource(file.path)
        for (i in 0 until ex.trackCount) {
            val format = ex.getTrackFormat(i)
            if (format.getString(MediaFormat.KEY_MIME).orEmpty().startsWith(mimePrefix)) {
                ex.selectTrack(i)
                return Track(ex, format)
            }
        }
        ex.release()
        return null
    }

    private fun copy(tracks: List<Track>, muxer: MediaMuxer) {
        val size = tracks.maxOf {
            if (it.format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) it.format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0
        }
        val buffer = ByteBuffer.allocateDirect(maxOf(size, 4 * 1024 * 1024))
        val info = MediaCodec.BufferInfo()
        // AAC sound often starts slightly before zero, which the muxer refuses. Everything moves by the same amount.
        val shift = maxOf(0L, -tracks.filter { it.extractor.sampleTrackIndex >= 0 }.minOf { it.extractor.sampleTime })
        while (true) {
            // Always write the earliest sample next, so sound and picture stay interleaved.
            val track = tracks.filter { it.extractor.sampleTrackIndex >= 0 }.minByOrNull { it.extractor.sampleTime } ?: break
            val ex = track.extractor
            val read = ex.readSampleData(buffer, 0)
            if (read < 0) break
            val key = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
            info.set(0, read, maxOf(0L, ex.sampleTime + shift), if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            muxer.writeSampleData(track.out, buffer, info)
            track.samples++
            ex.advance()
        }
    }
}
