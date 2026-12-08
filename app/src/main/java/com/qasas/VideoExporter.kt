package com.qasas

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CancellationException
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

/**
 * Three simple passes (no FFmpeg):
 *  1) draw every frame on a MediaCodec surface -> video-only MP4
 *  2) PCM (+ silence for intro/outro) -> AAC in an m4a
 *  3) mux both into Movies/Qasas through MediaStore
 */
class VideoExporter(private val ctx: Context) {
    private val fps = 30

    fun export(a: AudioData, cfg: ExportConfig, progress: (Float) -> Unit, cancelled: () -> Boolean): Uri {
        val vFile = File(ctx.cacheDir, "v.mp4")
        val aFile = File(ctx.cacheDir, "a.m4a")
        try {
            val total = cfg.intro + a.durationUs / 1e6f + cfg.outro
            encodeVideo(a, cfg, total, vFile, { progress(it * 0.7f) }, cancelled)
            encodeAudio(a, cfg, aFile, { progress(0.7f + it * 0.2f) }, cancelled)
            val uri = mux(vFile, aFile, cfg.title)
            progress(1f)
            return uri
        } finally {
            vFile.delete(); aFile.delete()
        }
    }

    // ---------- pass 1: video ----------
    private fun encodeVideo(
        a: AudioData, cfg: ExportConfig, total: Float, out: File,
        progress: (Float) -> Unit, cancelled: () -> Boolean
    ) {
        val frames = ceil(total * fps).toInt()
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, cfg.w, cfg.h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, cfg.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = codec.createInputSurface()
        codec.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val renderer = OrnamentRenderer(Fonts.title)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var started = false
        var written = 0

        fun drain(end: Boolean) {
            while (true) {
                val oi = codec.dequeueOutputBuffer(info, if (end) 10000L else 0L)
                if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!end) return
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                } else if (oi >= 0) {
                    val buf = codec.getOutputBuffer(oi)!!
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                    if (info.size > 0 && started) {
                        // Surface input stamps frames with wall-clock time, so we restamp with the real timeline.
                        info.presentationTimeUs = written * 1_000_000L / fps
                        written++
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }

        try {
            for (i in 0 until frames) {
                if (cancelled()) throw CancellationException("cancelled")
                val canvas = try { surface.lockHardwareCanvas() } catch (e: Exception) { surface.lockCanvas(null) }
                renderFrame(renderer, canvas, a, cfg, i / fps.toFloat())
                surface.unlockCanvasAndPost(canvas)
                drain(false)
                if (i % 10 == 0) progress(i / frames.toFloat())
            }
            codec.signalEndOfInputStream()
            drain(true)
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            surface.release()
            if (started) try { muxer.stop() } catch (_: Exception) {}
            muxer.release()
        }
    }

    private fun renderFrame(r: OrnamentRenderer, c: Canvas, a: AudioData, cfg: ExportConfig, tv: Float) {
        val audioSec = a.durationUs / 1e6f
        val tA = tv - cfg.intro
        var b = 0.12f + 0.08f * sin(4f * tv)
        var m = 0.12f + 0.08f * sin(5f * tv)
        var h = 0.08f
        var spec: FloatArray? = null
        var off = 0
        if (tA >= 0f && tA < audioSec) {
            val idx = min(a.frameCount - 1, (tA * fps).toInt())
            b = a.bands[idx * 3]; m = a.bands[idx * 3 + 1]; h = a.bands[idx * 3 + 2]
            spec = a.spec; off = idx * 48
        }
        val alpha = if (cfg.intro > 0f) min(1f, tv / (cfg.intro * 0.6f)) else 1f
        val outroStart = cfg.intro + audioSec
        val oa = if (cfg.subscribe != null && tv > outroStart + 0.3f) min(1f, (tv - outroStart - 0.3f) / 0.6f) else 0f
        r.draw(c, cfg.w.toFloat(), cfg.h.toFloat(), tv, b, m, h, spec, off, cfg.title, cfg.subtitle, cfg.shape, cfg.pal, alpha, cfg.subscribe, oa)
    }

    // ---------- pass 2: audio ----------
    private fun encodeAudio(
        a: AudioData, cfg: ExportConfig, out: File,
        progress: (Float) -> Unit, cancelled: () -> Boolean
    ) {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, a.sampleRate, a.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val bpf = 2 * a.channels
        var head = (cfg.intro * a.sampleRate).toLong() * bpf
        var tail = (cfg.outro * a.sampleRate).toLong() * bpf
        var fileLeft = a.pcm.length() / bpf * bpf
        val totalFrames = ((head + tail + fileLeft) / bpf).coerceAtLeast(1L)
        var fed = 0L
        val tmp = ByteArray(16384 / bpf * bpf)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var started = false
        var inDone = false
        var outDone = false
        try {
            a.pcm.inputStream().buffered().use { input ->
                while (!outDone) {
                    if (cancelled()) throw CancellationException("cancelled")
                    if (!inDone) {
                        val ii = codec.dequeueInputBuffer(5000)
                        if (ii >= 0) {
                            val buf = codec.getInputBuffer(ii)!!
                            buf.clear()
                            val cap = min(buf.capacity() / bpf * bpf, tmp.size)
                            var n = 0
                            if (head > 0) {
                                n = min(cap.toLong(), head).toInt(); head -= n
                                java.util.Arrays.fill(tmp, 0, n, 0)
                            } else if (fileLeft > 0) {
                                val want = min(cap.toLong(), fileLeft).toInt()
                                var got = 0
                                while (got < want) {
                                    val rd = input.read(tmp, got, want - got)
                                    if (rd < 0) break
                                    got += rd
                                }
                                n = got; fileLeft -= n
                                if (n == 0) fileLeft = 0
                            } else if (tail > 0) {
                                n = min(cap.toLong(), tail).toInt(); tail -= n
                                java.util.Arrays.fill(tmp, 0, n, 0)
                            }
                            val pts = fed * 1_000_000L / a.sampleRate
                            if (n == 0) {
                                codec.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                buf.put(tmp, 0, n)
                                codec.queueInputBuffer(ii, 0, n, pts, 0)
                                fed += n / bpf
                                progress(min(1f, fed / totalFrames.toFloat()))
                            }
                        }
                    }
                    val oi = codec.dequeueOutputBuffer(info, 5000)
                    if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        started = true
                    } else if (oi >= 0) {
                        val ob = codec.getOutputBuffer(oi)!!
                        if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                        if (info.size > 0 && started) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            muxer.writeSampleData(track, ob, info)
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            if (started) try { muxer.stop() } catch (_: Exception) {}
            muxer.release()
        }
    }

    // ---------- pass 3: mux into Movies/Qasas ----------
    private fun firstTrack(ex: MediaExtractor, prefix: String): Int {
        for (i in 0 until ex.trackCount) {
            if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true) return i
        }
        error("track $prefix not found")
    }

    private fun mux(v: File, au: File, title: String): Uri {
        val safe = title.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifEmpty { "qasas" }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$safe-${System.currentTimeMillis() / 1000}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Qasas")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)!!
        val vEx = MediaExtractor()
        val aEx = MediaExtractor()
        try {
            vEx.setDataSource(v.absolutePath)
            aEx.setDataSource(au.absolutePath)
            val vi = firstTrack(vEx, "video/")
            val ai = firstTrack(aEx, "audio/")
            vEx.selectTrack(vi)
            aEx.selectTrack(ai)
            resolver.openFileDescriptor(uri, "rw")!!.use { pfd ->
                val muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val vt = muxer.addTrack(vEx.getTrackFormat(vi))
                val at = muxer.addTrack(aEx.getTrackFormat(ai))
                muxer.start()
                val buf = ByteBuffer.allocate(4 * 1024 * 1024)
                val bi = MediaCodec.BufferInfo()
                while (true) {
                    val vTime = vEx.sampleTime
                    val aTime = aEx.sampleTime
                    if (vTime < 0 && aTime < 0) break
                    val useV = vTime >= 0 && (aTime < 0 || vTime <= aTime)
                    val ex = if (useV) vEx else aEx
                    buf.clear()
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) break
                    val flags = if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    bi.set(0, size, ex.sampleTime, flags)
                    muxer.writeSampleData(if (useV) vt else at, buf, bi)
                    ex.advance()
                }
                muxer.stop()
                muxer.release()
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        } finally {
            vEx.release(); aEx.release()
        }
    }
}
