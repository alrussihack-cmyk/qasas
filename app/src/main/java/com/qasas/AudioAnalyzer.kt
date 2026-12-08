package com.qasas

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class PcmInfo(val sampleRate: Int, val channels: Int, val durationUs: Long)

object AudioAnalyzer {
    private const val N = 256   // same FFT size as the web prototype (128 bins)

    /** Decodes any audio file Android supports into raw 16-bit PCM in [out]. */
    fun decode(ctx: Context, uri: Uri, out: File): PcmInfo {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var track = -1
        for (i in 0 until ex.trackCount) {
            val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) { track = i; break }
        }
        require(track >= 0) { "no audio track" }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()
        var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false
        var bytes = 0L
        FileOutputStream(out).use { fos ->
            while (!outDone) {
                if (!inDone) {
                    val ii = codec.dequeueInputBuffer(10000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10000)
                if (oi >= 0) {
                    if (info.size > 0) {
                        val b = codec.getOutputBuffer(oi)!!
                        b.position(info.offset)
                        b.limit(info.offset + info.size)
                        val arr = ByteArray(info.size)
                        b.get(arr)
                        fos.write(arr)
                        bytes += info.size
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        }
        codec.stop(); codec.release(); ex.release()
        return PcmInfo(sr, ch, bytes / (2L * ch) * 1_000_000L / sr)
    }

    /** Returns (bands[3*frames], spec[48*frames]) — deterministic, so preview and export match. */
    fun analyze(pcm: File, ch: Int, sr: Int, fps: Int): Pair<FloatArray, FloatArray> {
        val raf = RandomAccessFile(pcm, "r")
        val len = raf.length()
        val mb = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, len).order(ByteOrder.LITTLE_ENDIAN)
        val total = len / (2L * ch)
        val frames = (total * fps / sr).toInt() + 1
        val bands = FloatArray(frames * 3)
        val spec = FloatArray(frames * 48)
        val re = FloatArray(N)
        val im = FloatArray(N)
        val win = FloatArray(N) { (0.5 - 0.5 * cos(2.0 * PI * it / (N - 1))).toFloat() }
        val sm = FloatArray(N / 2)
        var pb = 0f; var pm = 0f; var ph = 0f
        for (f in 0 until frames) {
            val start = f.toLong() * sr / fps
            for (i in 0 until N) {
                val s = start + i
                var v = 0f
                if (s < total) {
                    var acc = 0
                    for (c in 0 until ch) acc += mb.getShort(((s * ch + c) * 2).toInt()).toInt()
                    v = acc / (32768f * ch)
                }
                re[i] = v * win[i]
                im[i] = 0f
            }
            fft(re, im)
            for (k in 0 until N / 2) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k]) / N
                val db = 20f * log10(mag + 1e-9f)
                val byte = ((db + 100f) / 70f * 255f).coerceIn(0f, 255f)
                sm[k] = 0.7f * sm[k] + 0.3f * byte
            }
            var sb = 0f; for (k in 0..5) sb += sm[k]; sb /= 6 * 255f
            var sM = 0f; for (k in 6..39) sM += sm[k]; sM /= 34 * 255f
            var sh = 0f; for (k in 40..99) sh += sm[k]; sh /= 60 * 255f
            pb += (sb - pb) * 0.35f
            pm += (sM - pm) * 0.35f
            ph += (sh - ph) * 0.35f
            bands[f * 3] = pb; bands[f * 3 + 1] = pm; bands[f * 3 + 2] = ph
            for (i in 0 until 48) spec[f * 48 + i] = sm[i + 2] / 255f
        }
        raf.close()
        return Pair(bands, spec)
    }

    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = i + k + len / 2
                    val xr = (re[b] * cr - im[b] * ci).toFloat()
                    val xi = (re[b] * ci + im[b] * cr).toFloat()
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] = re[a] + xr; im[a] = im[a] + xi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
