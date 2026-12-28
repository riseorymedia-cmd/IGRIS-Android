package com.igris.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Basic MP4 cutter. It copies the selected video/audio streams without re-encoding.
 * Start time snaps back to the previous video sync frame, so trim precision is keyframe-based.
 */
class VideoTrimActivity : Activity() {
    private var sourceUri: Uri? = null
    private var durationUs: Long = 0L
    private var startUs: Long = 0L
    private var endUs: Long = 0L
    private lateinit var startLabel: TextView
    private lateinit var endLabel: TextView
    private lateinit var info: TextView
    private lateinit var startSeek: SeekBar
    private lateinit var endSeek: SeekBar
    private lateinit var trimButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sourceUri = intent?.data
        buildUi()
        sourceUri?.let { loadVideo(it) } ?: run {
            info.text = "No video selected. Return to IGRIS and choose a clip."
            trimButton.isEnabled = false
        }
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(0xFF0B0D14.toInt())
        }
        page.addView(TextView(this).apply {
            text = "IGRIS VIDEO CUTTER"
            textSize = 25f
            setTextColor(0xFFFFFFFF.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        page.addView(TextView(this).apply {
            text = "Select a start and end point, then save a trimmed MP4."
            textSize = 14f
            setTextColor(0xFFADB4C7.toInt())
            setPadding(0, dp(8), 0, dp(18))
        })
        info = label("Choose a video from your gallery to begin.")
        page.addView(info)
        page.addView(space(16))

        startLabel = label("Start: 00:00")
        page.addView(startLabel)
        startSeek = SeekBar(this).apply { max = 1000; progress = 0 }
        page.addView(startSeek)
        endLabel = label("End: --:--")
        page.addView(endLabel)
        endSeek = SeekBar(this).apply { max = 1000; progress = 1000 }
        page.addView(endSeek)
        page.addView(space(12))
        page.addView(label("Note: the start may move slightly earlier to the previous keyframe. The original video is not modified."))
        page.addView(space(18))
        trimButton = Button(this).apply {
            text = "Trim and save MP4"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { trimAndSave() }
        }
        page.addView(trimButton, LinearLayout.LayoutParams(-1, -2))
        page.addView(space(10))
        val cancel = Button(this).apply {
            text = "Back to IGRIS"
            isAllCaps = false
            setOnClickListener { finish() }
        }
        page.addView(cancel, LinearLayout.LayoutParams(-1, -2))
        setContentView(page)

        startSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || durationUs <= 0) return
                if (progress >= endSeek.progress) startSeek.progress = (endSeek.progress - 1).coerceAtLeast(0)
                startUs = durationUs * startSeek.progress / 1000L
                updateLabels()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        endSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || durationUs <= 0) return
                if (progress <= startSeek.progress) endSeek.progress = (startSeek.progress + 1).coerceAtMost(1000)
                endUs = durationUs * endSeek.progress / 1000L
                updateLabels()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    private fun loadVideo(uri: Uri) {
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: throw IllegalArgumentException("Could not read video duration.")
            retriever.release()
            if (durationMs < 1000) throw IllegalArgumentException("Video is too short to trim.")
            durationUs = durationMs * 1000L
            startUs = 0L
            endUs = durationUs
            info.text = "Video loaded • ${formatTime(durationUs)}"
            trimButton.isEnabled = true
            updateLabels()
        } catch (error: Exception) {
            info.text = "Could not read this video: ${error.message ?: "unsupported format"}"
            trimButton.isEnabled = false
        }
    }

    private fun trimAndSave() {
        val uri = sourceUri ?: return
        if (endUs <= startUs || endUs - startUs < 500_000L) {
            Toast.makeText(this, "Choose a range of at least 0.5 seconds.", Toast.LENGTH_LONG).show()
            return
        }
        trimButton.isEnabled = false
        trimButton.text = "Trimming…"
        info.text = "Processing video. Keep IGRIS open…"
        Thread {
            val result = try {
                trimMp4(uri, startUs, endUs)
            } catch (error: Exception) {
                runOnUiThread {
                    info.text = "Trim failed: ${error.message ?: error.javaClass.simpleName}"
                    trimButton.isEnabled = true
                    trimButton.text = "Trim and save MP4"
                }
                return@Thread
            }
            runOnUiThread {
                info.text = "Trim saved successfully in Movies/IGRIS."
                trimButton.text = "Trim and save MP4"
                trimButton.isEnabled = true
                AlertDialog.Builder(this)
                    .setTitle("Video saved")
                    .setMessage("Your trimmed MP4 is saved in Movies/IGRIS. Share it to CapCut or another app?")
                    .setNegativeButton("Done", null)
                    .setPositiveButton("Share video") { _, _ -> shareVideo(result) }
                    .show()
            }
        }.start()
    }

    private fun trimMp4(input: Uri, requestedStartUs: Long, requestedEndUs: Long): Uri {
        val extractor = MediaExtractor()
        var outputUri: Uri? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var sampleCount = 0
        try {
            extractor.setDataSource(this, input, null)
            val sourceTracks = mutableListOf<Pair<Int, MediaFormat>>()
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    sourceTracks.add(index to format)
                }
            }
            if (sourceTracks.none { it.second.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }) {
                throw IllegalArgumentException("No supported video track found.")
            }
            sourceTracks.forEach { extractor.selectTrack(it.first) }
            extractor.seekTo(requestedStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val actualStartUs = extractor.sampleTime
            if (actualStartUs < 0) throw IllegalArgumentException("Could not seek to the requested start.")

            val name = "IGRIS_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/IGRIS")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create output video file.")

            val maxBuffer = sourceTracks.maxOfOrNull { pair ->
                if (pair.second.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    pair.second.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(1)
                } else 2 * 1024 * 1024
            }?.coerceIn(2 * 1024 * 1024, 16 * 1024 * 1024) ?: (4 * 1024 * 1024)

            contentResolver.openFileDescriptor(outputUri, "w")?.use { descriptor ->
                muxer = MediaMuxer(descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val trackMap = mutableMapOf<Int, Int>()
                val ordered = sourceTracks.sortedBy { if (it.second.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) 0 else 1 }
                ordered.forEach { (sourceIndex, format) ->
                    if (format.containsKey(MediaFormat.KEY_ROTATION) && format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                        runCatching { muxer?.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION)) }
                    }
                    trackMap[sourceIndex] = muxer!!.addTrack(format)
                }
                muxer!!.start()
                muxerStarted = true
                val buffer = ByteBuffer.allocateDirect(maxBuffer)
                val bufferInfo = MediaCodec.BufferInfo()

                while (true) {
                    val sourceTrack = extractor.sampleTrackIndex
                    val sampleTime = extractor.sampleTime
                    if (sourceTrack < 0 || sampleTime < 0 || sampleTime > requestedEndUs) break
                    val destinationTrack = trackMap[sourceTrack]
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    if (destinationTrack != null && sampleTime >= actualStartUs) {
                        bufferInfo.set(0, size, sampleTime - actualStartUs, extractor.sampleFlags)
                        muxer!!.writeSampleData(destinationTrack, buffer, bufferInfo)
                        sampleCount++
                    }
                    if (!extractor.advance()) break
                }
                muxer!!.stop()
                muxerStarted = false
                muxer!!.release()
                muxer = null
            } ?: throw IllegalStateException("Could not open output file.")
            if (sampleCount == 0) throw IllegalStateException("No video samples were written.")
            val savedUri = outputUri ?: throw IllegalStateException("Output video URI is missing.")
            val completed = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            contentResolver.update(savedUri, completed, null, null)
            return savedUri
        } catch (error: Exception) {
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            outputUri?.let { runCatching { contentResolver.delete(it, null, null) } }
            throw error
        } finally {
            extractor.release()
        }
    }

    private fun shareVideo(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newUri(contentResolver, "IGRIS trimmed video", uri)
        }
        try {
            val capcut = Intent(send).setPackage("com.lemon.lvoverseas")
            if (capcut.resolveActivity(packageManager) != null) startActivity(capcut)
            else startActivity(Intent.createChooser(send, "Share trimmed video"))
        } catch (_: Exception) {
            Toast.makeText(this, "Could not open video editor.", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateLabels() {
        startLabel.text = "Start: ${formatTime(startUs)}"
        endLabel.text = "End: ${formatTime(endUs)}"
    }

    private fun formatTime(us: Long): String {
        val totalSeconds = (us / 1_000_000L).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d:%02d", totalSeconds / 3600, (totalSeconds / 60) % 60, totalSeconds % 60)
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTextColor(0xFFE4E7F0.toInt())
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
