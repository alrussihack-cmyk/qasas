package com.qasas

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

val Night = Color(0xFF0A2626)
val Emerald = Color(0xFF14504A)
val Gold = Color(0xFFE8C26A)
val Cream = Color(0xFFF6ECD0)
val Sand = Color(0xFFC9B27C)
val TitleFont: FontFamily get() = FontFamily(Fonts.title)
val BodyFont: FontFamily get() = FontFamily(Fonts.body)

@Composable
fun QasasTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Gold, onPrimary = Night, background = Night, surface = Emerald,
            onBackground = Cream, onSurface = Cream
        )
    ) { content() }
}

fun mmss(s: Int) = "%02d:%02d".format(s / 60, s % 60)

fun openVideo(ctx: Context, u: Uri) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(u, "video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {}
}

fun shareVideo(ctx: Context, u: Uri) {
    try {
        val i = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

// ---------- shared components ----------
@Composable
fun GoldBtn(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, outline: Boolean = false, onClick: () -> Unit) {
    val s = RoundedCornerShape(14.dp)
    Box(
        modifier.fillMaxWidth().clip(s)
            .then(if (outline) Modifier.border(1.dp, Gold, s) else Modifier.background(if (enabled) Gold else Gold.copy(alpha = 0.3f)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (outline) Gold else Night, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
fun QChip(text: String, on: Boolean, onClick: () -> Unit) {
    val s = RoundedCornerShape(20.dp)
    Text(
        text, color = if (on) Night else Gold, fontSize = 13.sp,
        modifier = Modifier.clip(s).border(1.dp, Gold, s)
            .background(if (on) Gold else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Gold, unfocusedBorderColor = Gold.copy(alpha = 0.5f),
            focusedLabelColor = Gold, unfocusedLabelColor = Sand, cursorColor = Gold,
            focusedTextColor = Cream, unfocusedTextColor = Cream
        )
    )
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Text("→", color = Gold, fontSize = 26.sp, modifier = Modifier.clickable(onClick = onBack).padding(end = 14.dp))
        }
        Text(title, color = Gold, fontSize = 24.sp, fontFamily = TitleFont, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, color = Sand, fontSize = 13.sp)
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Emerald).padding(12.dp)) { content() }
}

// ---------- 1. splash ----------
@Composable
fun SplashScreen(vm: MainViewModel) {
    LaunchedEffect(Unit) { delay(2400); vm.screen = Screen.Home }
    OrnView(Modifier.fillMaxSize(), "قصص الأنبياء", "حوّل صوتك لفيديو نوراني", Shape.Star, Palette.Green, null, null)
}

// ---------- 2. home ----------
@Composable
fun HomeScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("مكتبتي", color = Gold, fontSize = 28.sp, fontFamily = TitleFont, modifier = Modifier.weight(1f))
            Text("⚙", color = Gold, fontSize = 26.sp, modifier = Modifier.clickable { vm.screen = Screen.Settings }.padding(8.dp))
        }
        Card {
            Column {
                Text("ابدأ قصة جديدة", color = Gold, fontSize = 18.sp, fontFamily = TitleFont)
                Text("ارفع صوت الراوي أو سجّله وخلّي الزخرفة تتحرك", color = Cream.copy(alpha = 0.7f), fontSize = 13.sp)
            }
        }
        if (vm.library.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("لسه معندكش فيديوهات", color = Sand)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(vm.library.toList()) { item ->
                    Card(Modifier.clickable { openVideo(ctx, Uri.parse(item.uri)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Night)
                                    .border(1.dp, Gold.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) { Text("✦", color = Gold, fontSize = 22.sp) }
                            Column(Modifier.weight(1f)) {
                                Text(item.title, color = Cream, fontWeight = FontWeight.Bold)
                                Text(mmss(item.secs), color = Cream.copy(alpha = 0.6f), fontSize = 12.sp)
                            }
                            Text("✕", color = Sand, modifier = Modifier.clickable { vm.removeFromLibrary(item) }.padding(8.dp))
                        }
                    }
                }
            }
        }
        GoldBtn("＋ قصة جديدة") { vm.newStory() }
    }
}

// ---------- 3. new story ----------
@Composable
fun NewScreen(vm: MainViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.loadAudio(u) }
    val a = vm.audio
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TopBar("قصة جديدة", { vm.screen = Screen.Home }, "١ من ٣")
        Field("اسم القصة", vm.title) { vm.title = it }
        Field("العنوان الفرعي", vm.subtitle) { vm.subtitle = it }
        Text("صوت الراوي", color = Sand, fontSize = 13.sp)
        when {
            vm.analyzing -> Card { Text("بنحلّل الصوت… ثواني", color = Gold) }
            a != null -> Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("تم تحميل الصوت ✓  ${mmss((a.durationUs / 1_000_000L).toInt())}", color = Gold, modifier = Modifier.weight(1f))
                    QChip("غيّر الصوت", false) { vm.audio = null; vm.audioUri = null }
                }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val s = RoundedCornerShape(16.dp)
                Column(
                    Modifier.weight(1f).clip(s).border(1.dp, Gold, s).clickable { picker.launch(arrayOf("audio/*")) }.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("⇪", color = Gold, fontSize = 26.sp)
                    Text("ارفع ملف صوت", color = Cream, textAlign = TextAlign.Center)
                    Text("mp3 · m4a · wav", color = Sand, fontSize = 11.sp)
                }
                Column(
                    Modifier.weight(1f).clip(s).border(1.dp, Gold, s).clickable { vm.screen = Screen.Record }.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("●", color = Gold, fontSize = 26.sp)
                    Text("سجّل صوتك", color = Cream, textAlign = TextAlign.Center)
                    Text("بالميكروفون", color = Sand, fontSize = 11.sp)
                }
            }
        }
        vm.audioError?.let { Text(it, color = Color(0xFFFF8A80)) }
        Text("شكل الزخرفة", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Shape.values().forEach { s -> QChip(s.label, vm.shape == s) { vm.shape = s } }
        }
        Spacer(Modifier.height(8.dp))
        GoldBtn("التالي: المعاينة", enabled = a != null && vm.title.isNotBlank()) { vm.persist(); vm.screen = Screen.Preview }
    }
}

// ---------- 9. settings ----------
@Composable
fun SettingsScreen(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TopBar("الإعدادات", { vm.persist(); vm.screen = Screen.Home })
        Text("المقاس الافتراضي", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Fmt.values().forEach { f -> QChip(f.label, vm.fmt == f) { vm.fmt = f; vm.persist() } } }
        Text("الجودة الافتراضية", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(720, 1080).forEach { q -> QChip("${q}p", vm.quality == q) { vm.quality = q; vm.persist() } } }
        Text("لون الزخرفة", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Palette.values().forEach { p -> QChip(p.label, vm.pal == p) { vm.pal = p; vm.persist() } } }
        Text("شكل الزخرفة", color = Sand, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Shape.values().forEach { s -> QChip(s.label, vm.shape == s) { vm.shape = s; vm.persist() } } }
        Field("اسم القناة (لبطاقة الاشتراك)", vm.channel) { vm.channel = it; vm.persist() }
        Text("الفيديوهات بتتحفظ في Movies/Qasas · التطبيق شغال بدون إنترنت", color = Cream.copy(alpha = 0.6f), fontSize = 13.sp)
        Text("لا يوجد تصوير للأنبياء في أي فيديو: زخرفة وخط ونور فقط. الإصدار ١٫٠", color = Cream.copy(alpha = 0.6f), fontSize = 13.sp)
    }
}
