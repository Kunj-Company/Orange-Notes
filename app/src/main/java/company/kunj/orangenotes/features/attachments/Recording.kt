package company.kunj.orangenotes.features.attachments

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.newId
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

internal enum class RecState { IDLE, RECORDING, PAUSED }

/** MediaRecorder wrapper: AAC in an .m4a container, pause / resume, amplitude polling for the waveform. */
internal class AudioRecorder(private val context: Context, val file: File) {
    private var recorder: MediaRecorder? = null
    var state by mutableStateOf(RecState.IDLE)
        private set
    private var accumulated = 0L
    private var startedAt = 0L

    fun elapsed(): Long = accumulated + if (state == RecState.RECORDING) SystemClock.elapsedRealtime() - startedAt else 0L

    @Suppress("DEPRECATION")
    fun start(): Boolean = runCatching {
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder = r
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioSamplingRate(44100)
        r.setAudioEncodingBitRate(96000)
        r.setAudioChannels(1)
        r.setOutputFile(file.path)
        r.prepare()
        r.start()
        startedAt = SystemClock.elapsedRealtime(); state = RecState.RECORDING
        true
    }.getOrElse { release(); false }

    fun pause() {
        if (state != RecState.RECORDING) return
        runCatching { recorder?.pause() }.onSuccess { accumulated += SystemClock.elapsedRealtime() - startedAt; state = RecState.PAUSED }
    }

    fun resume() {
        if (state != RecState.PAUSED) return
        runCatching { recorder?.resume() }.onSuccess { startedAt = SystemClock.elapsedRealtime(); state = RecState.RECORDING }
    }

    fun amplitude(): Int = if (state == RecState.RECORDING) runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0) else 0

    /** Finalises the file. Returns the recorded length in ms, or 0 when nothing usable was captured. */
    fun stop(): Long {
        if (state == RecState.IDLE) return 0
        val length = elapsed()
        val ok = runCatching { recorder?.stop() }.isSuccess
        state = RecState.IDLE
        release()
        return if (ok && file.exists() && file.length() > 0) length else { file.delete(); 0 }
    }

    fun cancel() {
        if (state != RecState.IDLE) runCatching { recorder?.stop() }
        state = RecState.IDLE
        release()
        file.delete()
    }

    private fun release() { runCatching { recorder?.release() }; recorder = null }
}

/** iOS-style recording sheet: title, running timer, live waveform, big red record / pause button, Done. */
@Composable
internal fun RecordingSheet(noteId: String, onDone: (AttachmentEntity?) -> Unit) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val recorder = remember { AudioRecorder(context.applicationContext, AppGraph.repo.newAttachmentFile("m4a")) }
    val amplitudes = remember { mutableStateListOf<Int>() }
    var elapsed by remember { mutableLongStateOf(0L) }
    var finished by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(recorder.state) {
        while (recorder.state == RecState.RECORDING) {
            amplitudes += recorder.amplitude()
            elapsed = recorder.elapsed()
            delay(50)
        }
        elapsed = recorder.elapsed()
    }
    DisposableEffect(Unit) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before; if (!finished) recorder.cancel() }
    }

    fun finish() {
        if (saving) return
        saving = true
        scope.launch {
            val length = withContext(Dispatchers.IO) { recorder.stop() }
            finished = true
            if (length < 300) { recorder.file.delete(); onDone(null); return@launch }
            val a = AttachmentEntity(
                newId(), noteId, AttachmentKind.AUDIO, recorder.file.name, "New Recording", "audio/mp4", recorder.file.length(),
                durationMs = length, extraJson = AttachmentExtra(waveform = AttachmentFormat.waveform(amplitudes.toList())).encode(), createdAt = System.currentTimeMillis(),
            )
            AppGraph.repo.saveAttachment(a)
            val saved = AttachmentImport.fillMetadata(a).let { if (it.durationMs <= 0) it.copy(durationMs = length) else it }
            onDone(saved)
            Transcriber.transcribeInBackground(context.applicationContext, saved.id)
        }
    }

    IosSheet(onDismiss = { if (recorder.state == RecState.IDLE && elapsed == 0L) { finished = true; recorder.cancel(); onDone(null) } }, dismissOnOutsideTap = false) {
        Text("New Recording", style = OrangeType.headline, color = c.label, modifier = Modifier.padding(top = 14.dp))
        Text(
            when (recorder.state) { RecState.RECORDING -> "Recording"; RecState.PAUSED -> "Paused"; RecState.IDLE -> if (elapsed == 0L) "Tap to Record" else "Saving…" },
            style = OrangeType.footnote, color = if (recorder.state == RecState.RECORDING) c.red else c.secondaryLabel, modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            AttachmentFormat.timer(elapsed), color = c.label, fontSize = 44.sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 14.dp),
        )
        LiveWaveform(amplitudes, active = recorder.state == RecState.RECORDING, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth().height(72.dp))
        Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, bottom = 22.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            GlassIconButton(Icons.Rounded.Close, "Cancel", onClick = { finished = true; recorder.cancel(); onDone(null) }, size = 48.dp)
            RecordButton(recorder.state) {
                when (recorder.state) {
                    RecState.IDLE -> if (!saving && !recorder.start()) AttachmentFiles.toast(context, "Couldn't start recording")
                    RecState.RECORDING -> recorder.pause()
                    RecState.PAUSED -> recorder.resume()
                }
            }
            GlassIconButton(Icons.Rounded.Check, "Done", onClick = { if (elapsed > 0) finish() }, filled = true, enabled = elapsed > 0 && !saving, size = 48.dp)
        }
    }
}

/** White ring with a red centre: a disc when idle / paused (record, resume), a rounded square while recording (pause). */
@Composable
private fun RecordButton(state: RecState, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val inner by animateDpAsState(if (state == RecState.RECORDING) 30.dp else 62.dp, label = "rec-size")
    val corner by animateFloatAsState(if (state == RecState.RECORDING) 0.22f else 0.5f, label = "rec-corner")
    Box(Modifier.size(78.dp).border(3.5.dp, c.gray3, CircleShape).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(inner).clip(RoundedCornerShape((corner * 100).toInt())).background(c.red))
    }
}

@Composable
private fun LiveWaveform(amplitudes: List<Int>, active: Boolean, modifier: Modifier = Modifier) {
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
            // maxAmplitude is 0..32767; a square-root curve keeps quiet speech visible
            val frac = if (amp < 0) 0f else kotlin.math.sqrt(amp / 32767f).coerceIn(0.04f, 1f)
            val h = if (amp < 0) 2.dp.toPx() else size.height * frac
            drawRoundRect(if (amp < 0) idle else bar, Offset(i * step, mid - h / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/**
 * Best-effort, fully on-device transcription of a finished recording: decodes the m4a to PCM and feeds it to the platform
 * on-device SpeechRecognizer (Android 13+, when a recogniser and language pack are installed). Never throws.
 */
internal object Transcriber {
    fun transcribeInBackground(appContext: Context, attachmentId: String) {
        AppGraph.appScope.launch {
            val a = AppGraph.repo.getAttachment(attachmentId) ?: return@launch
            val text = transcribe(appContext, AppGraph.repo.attachmentFile(a), a.durationMs) ?: return@launch
            val current = AppGraph.repo.getAttachment(attachmentId) ?: return@launch
            AppGraph.repo.saveAttachment(current.copy(extraJson = current.extra.copy(transcript = text).encode()))
        }
    }

    fun isAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)

    /** Null = transcription unavailable or failed; "" is never returned. */
    suspend fun transcribe(context: Context, audio: File, durationMs: Long): String? {
        if (!isAvailable(context) || durationMs > 15 * 60_000L) return null
        val pcm = File(context.cacheDir, "transcribe-${System.nanoTime()}.pcm")
        return try {
            val format = withContext(Dispatchers.IO) { decodeToPcm(audio, pcm) } ?: return null
            withTimeoutOrNull(durationMs * 2 + 45_000L) { recognise(context, pcm, format.first, format.second) }?.trim()?.takeIf { it.isNotEmpty() }
        } catch (t: Throwable) { null } finally { pcm.delete() }
    }

    /** Returns (sampleRate, channelCount) of the 16-bit PCM written to [dst]. */
    private fun decodeToPcm(src: File, dst: File): Pair<Int, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(src.path)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            extractor.selectTrack(track)
            val inFormat = extractor.getTrackFormat(track)
            var rate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            codec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(inFormat, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var stalled = 0
            FileOutputStream(dst).channel.use { out ->
                while (!outputDone) {
                    if (++stalled > 3000) return null          // decoder stopped producing output: give up
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                            else { codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else if (o >= 0) {
                        val buf = codec.getOutputBuffer(o)
                        if (buf != null && info.size > 0) { buf.position(info.offset); buf.limit(info.offset + info.size); out.write(buf); stalled = 0 }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            return rate to channels
        } catch (t: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { extractor.release() }
        }
    }

    private suspend fun recognise(context: Context, pcm: File, sampleRate: Int, channels: Int): String? = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT < 33) return@withContext null
        val recognizer = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() ?: return@withContext null
        val pfd = ParcelFileDescriptor.open(pcm, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            suspendCancellableCoroutine<String?> { cont ->
                val parts = ArrayList<String>()
                fun take(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { parts += it.trim() } }
                fun done() { if (cont.isActive) cont.resume(parts.joinToString(" ").ifBlank { null }) }
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                    override fun onSegmentResults(segmentResults: Bundle) { take(segmentResults) }
                    override fun onEndOfSegmentedSession() { done() }
                    override fun onResults(results: Bundle?) { take(results); done() }
                    override fun onError(error: Int) { done() }
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pfd)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, sampleRate)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, channels)
                    .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                runCatching { recognizer.startListening(intent) }.onFailure { done() }
                cont.invokeOnCancellation { runCatching { recognizer.cancel() } }
            }
        } finally {
            runCatching { recognizer.destroy() }
            runCatching { pfd.close() }
        }
    }
}
