package com.qasas

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CancellationException

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("qasas", 0)
    private val fps = 30

    var screen by mutableStateOf(Screen.Splash)
    var title by mutableStateOf("نوح عليه السلام")
    var subtitle by mutableStateOf("قصة سيدنا")
    var audio by mutableStateOf<AudioData?>(null)
    var audioUri by mutableStateOf<Uri?>(null)
    var analyzing by mutableStateOf(false)
    var audioError by mutableStateOf<String?>(null)

    var shape by mutableStateOf(Shape.Star)
    var pal by mutableStateOf(Palette.Green)
    var fmt by mutableStateOf(Fmt.Shorts)
    var quality by mutableStateOf(1080)
    var intro by mutableStateOf(true)
    var subscribe by mutableStateOf(false)
    var channel by mutableStateOf("")

    var progress by mutableFloatStateOf(0f)
    var exportError by mutableStateOf<String?>(null)
    var result by mutableStateOf<Uri?>(null)
    val library = mutableStateListOf<LibItem>()
    private var job: Job? = null

    init {
        shape = Shape.values().getOrElse(prefs.getInt("shape", 0)) { Shape.Star }
        pal = Palette.values().getOrElse(prefs.getInt("pal", 0)) { Palette.Green }
        fmt = Fmt.values().getOrElse(prefs.getInt("fmt", 0)) { Fmt.Shorts }
        quality = prefs.getInt("quality", 1080)
        intro = prefs.getBoolean("intro", true)
        subscribe = prefs.getBoolean("subscribe", false)
        channel = prefs.getString("channel", "") ?: ""
        runCatching {
            val arr = JSONArray(prefs.getString("lib", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                library.add(LibItem(o.getString("t"), o.getString("u"), o.getInt("s"), o.getLong("d")))
            }
        }
    }

    fun persist() {
        prefs.edit()
            .putInt("shape", shape.ordinal).putInt("pal", pal.ordinal).putInt("fmt", fmt.ordinal)
            .putInt("quality", quality).putBoolean("intro", intro).putBoolean("subscribe", subscribe)
            .putString("channel", channel).apply()
    }

    private fun saveLibrary() {
        val arr = JSONArray()
        library.forEach {
            arr.put(JSONObject().put("t", it.title).put("u", it.uri).put("s", it.secs).put("d", it.ts))
        }
        prefs.edit().putString("lib", arr.toString()).apply()
    }

    fun removeFromLibrary(item: LibItem) {
        library.remove(item)
        saveLibrary()
    }

    fun newStory() {
        audio = null; audioUri = null; audioError = null
        screen = Screen.New
    }

    fun loadAudio(uri: Uri) {
        analyzing = true
        audioError = null
        audio = null
        audioUri = uri
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val pcm = File(app.cacheDir, "audio.pcm")
                val info = AudioAnalyzer.decode(app, uri, pcm)
                val (bands, spec) = AudioAnalyzer.analyze(pcm, info.channels, info.sampleRate, fps)
                audio = AudioData(pcm, info.sampleRate, info.channels, info.durationUs, fps, bands, spec)
            } catch (e: Throwable) {
                audioError = "مقدرتش أقرا الملف الصوتي، جرّب ملف تاني"
                audioUri = null
            } finally {
                analyzing = false
            }
        }
    }

    fun startExport() {
        val a = audio ?: return
        persist()
        val q = quality
        val (w, h) = when (fmt) {
            Fmt.Shorts -> q to q * 16 / 9
            Fmt.Wide -> q * 16 / 9 to q
            Fmt.Square -> q to q
        }
        val sub = if (subscribe) (if (channel.isBlank()) "اشترك في القناة" else "اشترك في $channel") else null
        val cfg = ExportConfig(
            w, h, if (q >= 1080) 8_000_000 else 4_000_000,
            if (intro) 2f else 0f, if (subscribe) 3f else 1f, sub,
            title, subtitle, shape, pal
        )
        progress = 0f
        exportError = null
        screen = Screen.Exporting
        job = viewModelScope.launch(Dispatchers.Default) {
            try {
                val uri = VideoExporter(app).export(a, cfg, { progress = it }, { !isActive })
                result = uri
                library.add(0, LibItem(title, uri.toString(), (a.durationUs / 1_000_000L).toInt(), System.currentTimeMillis()))
                saveLibrary()
                screen = Screen.Done
            } catch (e: CancellationException) {
                screen = Screen.Export
            } catch (e: Throwable) {
                exportError = "حصلت مشكلة في التصدير: ${e.message}"
                screen = Screen.Export
            }
        }
    }

    fun cancelExport() {
        job?.cancel()
    }
}
