package company.kunj.orangenotes.features.capture

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.attachments.AttachmentFormat
import company.kunj.orangenotes.features.integration.NoteLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One-tap Voice Note: starts recording as soon as it opens, shows a live on-device transcript where the phone supports it,
 * and saves a NEW note with the recording and, below it, the transcript as editable text. Works over the lock screen
 * (it then only saves; nothing else is shown). Entry points: Capture widget, launcher shortcut, Quick Settings tile long-press.
 */
class VoiceNoteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode, settings.colorTheme) {
                VoiceNoteSheet(onClose = { finish() }, onSaved = ::onSaved)
            }
        }
    }

    private fun onSaved(noteId: String?) {
        val locked = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        when {
            noteId == null -> Toast.makeText(this, "Nothing was recorded", Toast.LENGTH_SHORT).show()
            locked -> Toast.makeText(this, "Voice note saved to Orange Notes", Toast.LENGTH_SHORT).show()
            else -> startActivity(NoteLauncher.openNoteIntent(this, noteId))
        }
        finish()
    }
}

private enum class Phase { WAITING, RECORDING, SAVING, DENIED, FAILED }

@Composable
private fun VoiceNoteSheet(onClose: () -> Unit, onSaved: (String?) -> Unit) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val live = remember { liveTranscriptionAvailable(context) }
    val pcm = remember { File(context.cacheDir, "voice-${System.nanoTime()}.pcm") }
    val recorder = remember { LiveVoiceRecorder(context.applicationContext, pcm) }
    var phase by remember { mutableStateOf(Phase.WAITING) }
    val amplitudes = remember { mutableStateListOf<Int>() }
    var elapsed by remember { mutableLongStateOf(0L) }
    var saved by remember { mutableStateOf(false) }

    fun begin() {
        phase = if (recorder.start(withTranscription = live)) Phase.RECORDING else Phase.FAILED
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) begin() else phase = Phase.DENIED }
    LaunchedEffect(Unit) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(phase) {
        while (phase == Phase.RECORDING) {
            amplitudes += recorder.peak
            elapsed = recorder.elapsedMs()
            delay(50)
        }
    }
    DisposableEffect(Unit) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before; if (!saved) recorder.cancel() }
    }

    fun finish() {
        if (phase != Phase.RECORDING) return
        phase = Phase.SAVING
        scope.launch {
            val length = recorder.stop()
            saved = true
            if (length < 500) { pcm.delete(); onSaved(null); return@launch }
            val segments = recorder.segments.toList()
            val id = withContext(Dispatchers.IO) {
                runCatching {
                    val (file, mime) = PcmAudio.finish(pcm, LiveVoiceRecorder.SAMPLE_RATE) ?: return@runCatching null
                    val noteId = VoiceNoteSaver.save(file, mime, length, amplitudes.toList(), segments)
                    // Live recognition failed: try once more on the finished file, in the background.
                    if (segments.isEmpty() && live && recorder.recognizerFailed) VoiceNoteSaver.transcribeLater(context.applicationContext, noteId, file, length)
                    noteId
                }.getOrNull().also { pcm.delete() }
            }
            onSaved(id)
        }
    }

    val slide = remember { Animatable(1f) }
    LaunchedEffect(Unit) { slide.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 380f)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (c.isDark) 0.5f else 0.28f))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.navigationBarsPadding().padding(8.dp).widthIn(max = 520.dp).fillMaxWidth()
                .graphicsLayer { translationY = slide.value * size.height }
                .clip(RoundedCornerShape(36.dp)).background(c.card),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.padding(top = 6.dp).size(36.dp, 5.dp).clip(CircleShape).background(c.gray3))
            Text("Voice Note", style = OrangeType.headline, color = c.label, modifier = Modifier.padding(top = 14.dp))
            Text(
                when (phase) {
                    Phase.WAITING -> "Getting ready…"
                    Phase.RECORDING -> if (live && !recorder.recognizerFailed) "Recording · Transcribing on this phone" else "Recording"
                    Phase.SAVING -> "Saving…"
                    Phase.DENIED -> "Microphone access is off"
                    Phase.FAILED -> "Couldn't start recording"
                },
                style = OrangeType.footnote, color = if (phase == Phase.RECORDING) c.red else c.secondaryLabel, modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                AttachmentFormat.timer(elapsed), color = c.label, fontSize = 40.sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 10.dp),
            )
            Waveform(amplitudes, active = phase == Phase.RECORDING, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().height(56.dp))
            TranscriptBox(phase, live, recorder)
            Row(
                Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, bottom = 22.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlassIconButton(Icons.Rounded.Close, "Cancel", onClick = { recorder.cancel(); saved = true; onClose() }, size = 48.dp, enabled = phase != Phase.SAVING)
                StopButton(enabled = phase == Phase.RECORDING) { finish() }
                GlassIconButton(Icons.Rounded.Check, "Save", onClick = { finish() }, filled = true, enabled = phase == Phase.RECORDING, size = 48.dp)
            }
        }
    }
}

@Composable
private fun TranscriptBox(phase: Phase, live: Boolean, recorder: LiveVoiceRecorder) {
    val c = OrangeTheme.colors
    val scroll = rememberScrollState()
    val finalText = recorder.segments.joinToString(" ")
    LaunchedEffect(finalText, recorder.partial) { scroll.animateScrollTo(scroll.maxValue) }
    Box(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 72.dp, max = 168.dp)
            .clip(RoundedCornerShape(18.dp)).background(c.fill).verticalScroll(scroll).padding(14.dp),
    ) {
        val message = when {
            phase == Phase.DENIED -> "Allow microphone access for Orange Notes in Settings to record voice notes."
            phase == Phase.FAILED -> "The microphone may be in use by another app."
            !live -> "Live transcripts need Android 13 or later with on-device speech recognition. The recording is still saved."
            recorder.recognizerFailed && finalText.isEmpty() -> "On-device transcription isn't available right now (an offline speech language may need downloading). The recording is still saved."
            finalText.isEmpty() && recorder.partial.isEmpty() -> "Start talking — your words appear here as you speak. Nothing leaves your phone."
            else -> null
        }
        if (message != null) Text(message, style = OrangeType.subheadline, color = c.secondaryLabel)
        else Text(
            buildAnnotatedString {
                append(finalText)
                if (recorder.partial.isNotEmpty()) {
                    if (finalText.isNotEmpty()) append(' ')
                    withStyle(SpanStyle(color = c.secondaryLabel)) { append(recorder.partial) }
                }
            },
            style = OrangeType.body, color = c.label,
        )
    }
}

@Composable
private fun StopButton(enabled: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(
        Modifier.size(74.dp).border(3.5.dp, c.gray3, CircleShape).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)).background(if (enabled) c.red else c.gray3))
    }
}

@Composable
private fun Waveform(amplitudes: List<Int>, active: Boolean, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val bar = if (active) c.red else c.gray
    val idle = c.gray3
    Canvas(modifier) {
        val step = 4.dp.toPx(); val w = 2.5.dp.toPx()
        val count = (size.width / step).toInt()
        val mid = size.height / 2
        val shown = amplitudes.takeLast(count)
        for (i in 0 until count) {
            val idx = i - (count - shown.size)
            val amp = if (idx >= 0) shown[idx] else -1
            val frac = if (amp < 0) 0f else kotlin.math.sqrt(amp / 32767f).coerceIn(0.04f, 1f)
            val h = if (amp < 0) 2.dp.toPx() else size.height * frac
            drawRoundRect(if (amp < 0) idle else bar, Offset(i * step, mid - h / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Opens the Voice Note recorder (for widgets, shortcuts, the tile). */
fun voiceNoteIntent(context: Context): android.content.Intent =
    android.content.Intent(context, VoiceNoteActivity::class.java)
        .setAction(VOICE_NOTE_ACTION)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)

const val VOICE_NOTE_ACTION = "company.kunj.orangenotes.action.VOICE_NOTE"

