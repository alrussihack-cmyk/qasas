package com.qasas

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.max
import kotlin.math.sin

// ---------- the animated ornament (shared by splash, preview, done) ----------
@Composable
fun OrnView(
    modifier: Modifier, title: String, sub: String, shape: Shape, pal: Palette,
    posMs: (() -> Long)?, audio: AudioData?
) {
    val r = remember { OrnamentRenderer(Fonts.title) }
    val start = remember { System.nanoTime() }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { androidx.compose.runtime.withFrameNanos { tick = it } } }
    Canvas(modifier) {
        val unused = tick
        drawIntoCanvas { cv ->
            var sec = (System.nanoTime() - start) / 1e9f
            var b = 0.12f + 0.08f * sin(sec * 4f)
            var m = 0.12f + 0.08f * sin(sec * 5f)
            var h = 0.08f
            var spec: FloatArray? = null
            var off = 0
            if (audio != null && posMs != null) {
                val p = posMs()
                sec = p / 1000f
                val idx = (p * audio.fps / 1000).toInt().coerceIn(0, audio.frameCount - 1)
                b = audio.bands[idx * 3]; m = audio.bands[idx * 3 + 1]; h = audio.bands[idx * 3 + 2]
                spec = audio.spec; off = idx * 48
            }
            r.draw(cv.nativeCanvas, size.width, size.height, sec, b, m, h, spec, off, title, sub, shape, pal)
        }
    }
}

// ---------- 4. record ----------
class VoiceRecorder(private val ctx: Context) {
    private var rec: MediaRecorder? = null
    private var file: File? = null

    fun start() {
        val f = File(ctx.cacheDir, "rec_${System.currentTimeMillis()}.m4a")
        file = f
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioSamplingRate(44100)
        r.setAudioEncodingBitRate(128000)
        r.setAudioChannels(1)
        r.setOutputFile(f.absolutePath)
        r.prepare()
        r.start()
        rec = r
    }

    fun amp(): Int = try { rec?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }
    fun pause() { try { rec?.pause() } catch (_: Exception) {} }
    fun resume() { try { rec?.resume() } catch (_: Exception) {} }

    fun stop(): File? {
        val r = rec ?: return null
        rec = null
        return try { r.stop(); r.release(); file } catch (_: Exception) { r.release(); file?.delete(); null }
    }

    fun cancel() {
        val r = rec ?: return
        rec = null
        try { r.stop() } catch (_: Exception) {}
        r.release()
        file?.delete()
    }
}

@Composable
fun RecordScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) vm.screen = Screen.New
    }
    val rec = remember { VoiceRecorder(ctx) }
    var paused by remember { mutableStateOf(false) }
    var ms by remember { mutableLongStateOf(0L) }
    val amps = remember { mutableStateListOf<Float>() }

    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(granted) {
        if (granted) {
            try { rec.start() } catch (_: Exception) { vm.screen = Screen.New; return@LaunchedEffect }
            while (true) {
                delay(80)
                if (!paused) {
                    ms += 80
                    amps.add((rec.amp() / 12000f).coerceIn(0f, 1f))
                    if (amps.size > 32) amps.removeAt(0)
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { rec.cancel() } }

    Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar("تسجيل الصوت", { rec.cancel(); vm.screen = Screen.New })
        Spacer(Modifier.weight(1f))
        Text(mmss((ms / 1000).toInt()), color = Gold, fontSize = 52.sp, fontFamily = TitleFont)
        Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 8.dp)) {
            val n = 32
            val gap = size.width / n
            amps.forEachIndexed { i, v ->
                val hh = (8f + v * size.height).coerceAtMost(size.height)
                drawLine(Gold, Offset(i * gap + gap / 2, (size.height - hh) / 2), Offset(i * gap + gap / 2, (size.height + hh) / 2), strokeWidth = gap * 0.5f, cap = StrokeCap.Round)
            }
        }
        Text(if (paused) "متوقف مؤقتًا" else "اتكلم بصوت واضح وقريب من الميكروفون", color = Cream.copy(alpha = 0.7f), fontSize = 13.sp)
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            QChip("⟲ إعادة", false) { rec.cancel(); amps.clear(); ms = 0; paused = false; try { rec.start() } catch (_: Exception) {} }
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(Gold).clickable {
                    val f = rec.stop()
                    if (f != null && ms > 500) { vm.loadAudio(Uri.fromFile(f)); vm.screen = Screen.New } else vm.screen = Screen.New
                },
                contentAlignment = Alignment.Center
            ) { Text("■", color = Night, fontSize = 26.sp) }
            QChip(if (paused) "▶ استكمال" else "⏸ إيقاف", paused) { if (paused) rec.resume() else rec.pause(); paused = !paused }
        }
    }
}

// ---------- 5. preview ----------
@Composable
fun PreviewScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val a = vm.audio
    val u = vm.audioUri
    if (a == null || u == null) { vm.screen = Screen.New; return }
    val mp = remember { MediaPlayer().apply { setDataSource(ctx, u); prepare() } }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    val durMs = max(1L, a.durationUs / 1000)
    DisposableEffect(Unit) { onDispose { try { mp.release() } catch (_: Exception) {} } }
    LaunchedEffect(Unit) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            try {
                pos = mp.currentPosition.toLong()
                if (playing && !mp.isPlaying) playing = false
            } catch (_: Exception) {}
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TopBar("معاينة", { vm.screen = Screen.New }, "٣ من ٣")
        OrnView(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)), vm.title, vm.subtitle, vm.shape, vm.pal, { pos }, a)
        Slider(
            value = pos.toFloat().coerceIn(0f, durMs.toFloat()), valueRange = 0f..durMs.toFloat(),
            onValueChange = { mp.seekTo(it.toInt()); pos = it.toLong() },
            colors = SliderDefaults.colors(thumbColor = Gold, activeTrackColor = Gold, inactiveTrackColor = Color.White.copy(alpha = 0.2f))
        )
        Row(Modifier.fillMaxWidth()) {
            Text(mmss((pos / 1000).toInt()), color = Sand, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(mmss((durMs / 1000).toInt()), color = Sand, fontSize = 12.sp)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(Gold).clickable {
                    if (playing) { mp.pause(); playing = false } else {
                        if (mp.currentPosition >= mp.duration - 100) mp.seekTo(0)
                        mp.start(); playing = true
                    }
                },
                contentAlignment = Alignment.Center
            ) { Text(if (playing) "⏸" else "▶", color = Night, fontSize = 22.sp) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Palette.values().forEach { p -> QChip(p.label, vm.pal == p) { vm.pal = p } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Shape.values().forEach { s -> QChip(s.label, vm.shape == s) { vm.shape = s } }
        }
        GoldBtn("تصدير الفيديو") { try { mp.pause() } catch (_: Exception) {}; vm.persist(); vm.screen = Screen.Export }
    }
}

// ---------- 6. export settings ----------
@Composable
fun ExportScreen(vm: MainViewModel) {
    val a = vm.audio
    val secs = (a?.durationUs ?: 0L) / 1e6f + (if (vm.intro) 2f else 0f) + (if (vm.subscribe) 3f else 1f)
    val mbps = if (vm.quality >= 1080) 8.0 else 4.0
    val mb = ((mbps + 0.128) * secs / 8).toInt()
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TopBar("التصدير", { vm.screen = Screen.Preview })
        Text("المقاس", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Fmt.values().forEach { f ->
                val s = RoundedCornerShape(12.dp)
                val on = vm.fmt == f
                Box(
                    Modifier.weight(1f).clip(s).border(1.dp, if (on) Gold else Color.White.copy(alpha = 0.2f), s)
                        .background(if (on) Gold.copy(alpha = 0.15f) else Color.Transparent)
                        .clickable { vm.fmt = f }.padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) { Text(f.label, color = Cream, fontSize = 12.sp, textAlign = TextAlign.Center) }
            }
        }
        Text("الجودة", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(720, 1080).forEach { q -> QChip("${q}p", vm.quality == q) { vm.quality = q } } }
        ToggleRow("مقدمة ٢ ثانية بالنجمة", vm.intro) { vm.intro = it }
        ToggleRow("بطاقة «اشترك» في الآخر", vm.subscribe) { vm.subscribe = it }
        if (vm.subscribe) Field("اسم القناة", vm.channel) { vm.channel = it }
        Text("المدة ${mmss(secs.toInt())} · الحجم المتوقع ≈ $mb ميجا", color = Cream.copy(alpha = 0.7f), fontSize = 13.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        vm.exportError?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp) }
        GoldBtn("ابدأ التصدير MP4") { vm.startExport() }
    }
}

@Composable
fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Cream, modifier = Modifier.weight(1f))
            Switch(
                checked = on, onCheckedChange = onChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Night, checkedTrackColor = Gold, uncheckedTrackColor = Color.White.copy(alpha = 0.2f))
            )
        }
    }
}

// ---------- 7. exporting ----------
@Composable
fun ExportingScreen(vm: MainViewModel) {
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    val p = vm.progress
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 12.dp.toPx()
                val sz = Size(size.width - sw, size.height - sw)
                drawArc(Color.White.copy(alpha = 0.15f), 0f, 360f, false, Offset(sw / 2, sw / 2), sz, style = Stroke(sw))
                drawArc(Gold, -90f, 360f * p, false, Offset(sw / 2, sw / 2), sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Text("${(p * 100).toInt()}٪", color = Cream, fontSize = 34.sp, fontFamily = TitleFont)
        }
        Spacer(Modifier.height(18.dp))
        Text("بنرسم فيديو القصة…", color = Gold, fontSize = 22.sp, fontFamily = TitleFont)
        Text("سيب الشاشة شغالة لحد ما يخلص", color = Cream.copy(alpha = 0.7f), fontSize = 13.sp)
        Spacer(Modifier.height(24.dp))
        GoldBtn("إلغاء", outline = true, modifier = Modifier.width(200.dp)) { vm.cancelExport() }
    }
}

// ---------- 8. done ----------
@Composable
fun DoneScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val u = vm.result
    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("تمّ بحمد الله ✓", color = Gold, fontSize = 28.sp, fontFamily = TitleFont)
        val s = RoundedCornerShape(16.dp)
        OrnView(Modifier.weight(1f).aspectRatio(9f / 16f).clip(s).border(2.dp, Gold, s), vm.title, vm.subtitle, vm.shape, vm.pal, null, null)
        Text("اتحفظ في Movies/Qasas", color = Cream.copy(alpha = 0.7f), fontSize = 13.sp)
        if (u != null) {
            GoldBtn("مشاركة") { shareVideo(ctx, u) }
            GoldBtn("فتح في المعرض", outline = true) { openVideo(ctx, u) }
        }
        Text("قصة جديدة ←", color = Gold, modifier = Modifier.clickable { vm.newStory() }.padding(8.dp))
    }
}
