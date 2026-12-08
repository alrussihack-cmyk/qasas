package com.qasas

import android.content.Context
import android.graphics.Typeface
import java.io.File

enum class Screen { Splash, Home, New, Record, Preview, Export, Exporting, Done, Settings }

enum class Shape(val label: String, val n: Int) {
    Star("نجمة", 8), Rose("وردة", 12), Sun("شمس", 16)
}

enum class Palette(val label: String, val center: Int, val edge: Int) {
    Green("أخضر", 0xFF14504A.toInt(), 0xFF0A2626.toInt()),
    Night("أزرق ليلي", 0xFF1B3A6B.toInt(), 0xFF0A1428.toInt()),
    Sand("رملي", 0xFF6B5530.toInt(), 0xFF2A2113.toInt())
}

enum class Fmt(val label: String) {
    Shorts("شورتس ٩:١٦"), Wide("عادي ١٦:٩"), Square("مربع ١:١")
}

class AudioData(
    val pcm: File,
    val sampleRate: Int,
    val channels: Int,
    val durationUs: Long,
    val fps: Int,
    val bands: FloatArray,   // 3 values per frame: bass, mid, high (0..1)
    val spec: FloatArray     // 48 values per frame (0..1)
) {
    val frameCount: Int get() = bands.size / 3
}

class LibItem(val title: String, val uri: String, val secs: Int, val ts: Long)

class ExportConfig(
    val w: Int, val h: Int, val bitrate: Int,
    val intro: Float, val outro: Float, val subscribe: String?,
    val title: String, val subtitle: String, val shape: Shape, val pal: Palette
)

object Brand {
    val GOLD = 0xFFE8C26A.toInt()
    val CREAM = 0xFFF6ECD0.toInt()
}

object Fonts {
    var title: Typeface = Typeface.DEFAULT_BOLD
    var body: Typeface = Typeface.DEFAULT

    /** Optional: drop reem_kufi.ttf / amiri.ttf into res/font and they are picked up automatically. */
    fun load(ctx: Context) {
        fun find(name: String): Typeface? {
            val id = ctx.resources.getIdentifier(name, "font", ctx.packageName)
            return if (id != 0) ctx.resources.getFont(id) else null
        }
        find("reem_kufi")?.let { title = it }
        find("amiri")?.let { body = it }
    }
}
