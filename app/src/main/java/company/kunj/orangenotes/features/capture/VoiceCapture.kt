package company.kunj.orangenotes.features.capture

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.model.newId
import company.kunj.orangenotes.features.attachments.AttachmentExtra
import company.kunj.orangenotes.features.attachments.AttachmentFormat
import company.kunj.orangenotes.features.attachments.AttachmentImport
import company.kunj.orangenotes.features.attachments.Transcriber
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** Pure pieces of a voice note (unit-tested). */
object VoiceNoteFormat {
    /** Title from the first words of the transcript, or "Voice Note, 21 Dec 2026 at 9:41". */
    fun title(transcript: String, timeMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val words = transcript.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isNotEmpty()) {
            val sb = StringBuilder()
            for (w in words.take(8)) { if (sb.length + w.length + 1 > 48) break; if (sb.isNotEmpty()) sb.append(' '); sb.append(w) }
            if (sb.isEmpty()) sb.append(words[0].take(48))
            val t = sb.toString().trimEnd('.', ',', ';', ':')
            val more = sb.length < transcript.trim().length
            return t.replaceFirstChar { it.titlecase(locale) } + if (more) "…" else ""
        }
        val at = Instant.ofEpochMilli(timeMs).atZone(zone)
        return "Voice Note, " + DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(at) + " at " + DateTimeFormatter.ofPattern("H:mm", locale).format(at)
    }

    /** Groups recogniser segments into readable paragraphs (~[target] characters each). */
    fun paragraphs(segments: List<String>, target: Int = 280): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (s in segments.map { it.trim() }.filter { it.isNotEmpty() }) {
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s.replaceFirstChar { it.uppercaseChar() })
            if (cur.length >= target) { out += cur.toString(); cur.clear() }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /** Title, the recording, then the transcript as editable text (or an empty line to write on). */
    fun document(title: String, attachmentId: String, transcript: List<String>): NoteDocument {
        val blocks = ArrayList<Block>()
        blocks += TextBlock(text = title, style = ParagraphStyle.TITLE)
        blocks += AttachmentBlock(attachmentId = attachmentId)
        val paras = paragraphs(transcript)
        if (paras.isEmpty()) blocks += TextBlock() else paras.forEach { blocks += TextBlock(text = it) }
        return NoteDocument(blocks)
    }
}

/** Saves a finished recording as a NEW note: audio attachment, then the transcript below it. */
internal object VoiceNoteSaver {
    suspend fun save(audio: File, mime: String, durationMs: Long, waveform: List<Int>, transcript: List<String>, folderId: String = SystemFolders.NOTES): String {
        val repo = AppGraph.repo
        val now = System.currentTimeMillis()
        val note = repo.createNote(folderId, NoteDocument(emptyList()))
        val a = AttachmentEntity(
            newId(), note.id, AttachmentKind.AUDIO, audio.name, "Voice Note", mime, audio.length(), durationMs = durationMs,
            extraJson = AttachmentExtra(waveform = AttachmentFormat.waveform(waveform)).encode(), createdAt = now,
        )
        repo.saveAttachment(a)
        runCatching { AttachmentImport.fillMetadata(a) }
        val text = transcript.joinToString(" ")
        repo.saveDocument(note.id, VoiceNoteFormat.document(VoiceNoteFormat.title(text, now), a.id, transcript))
        return note.id
    }

    fun transcribeLater(appContext: Context, noteId: String, audio: File, durationMs: Long) {
        AppGraph.appScope.launch {
            val text = Transcriber.transcribe(appContext, audio, durationMs) ?: return@launch
            val repo = AppGraph.repo
            val note = repo.getNote(noteId) ?: return@launch
            if (note.locked) return@launch
            val doc = repo.getDocument(noteId)
            val at = doc.blocks.indexOfFirst { it is AttachmentBlock }
            if (at < 0) return@launch
            val rest = doc.blocks.drop(at + 1)
            if (!rest.all { it is TextBlock && it.text.isBlank() }) return@launch // the user already wrote something
            val paras = VoiceNoteFormat.paragraphs(listOf(text)).map { TextBlock(text = it) }
            repo.saveDocument(noteId, NoteDocument(doc.blocks.take(at + 1) + paras))
        }
    }
}

/** Whether live, on-device transcription can run here (Android 13+: the on-device recogniser accepts our own audio stream). */
internal fun liveTranscriptionAvailable(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 33 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)

/**
 * Records 16 kHz mono PCM with AudioRecord and, at the same time, streams it to the platform ON-DEVICE SpeechRecognizer
 * (segmented session) for a live transcript. Audio never leaves the device. Afterwards [PcmAudio.toM4a] makes the attachment.
 */
internal class LiveVoiceRecorder(private val context: Context, val pcmFile: File) {
    companion object { const val SAMPLE_RATE = 16_000 }

    var partial by mutableStateOf("")
        private set
    val segments = mutableStateListOf<String>()
    /** True once the recogniser reported an error (no language pack, busy ...). */
    var recognizerFailed by mutableStateOf(false)
        private set

    @Volatile var peak = 0; private set
    @Volatile private var bytes = 0L
    @Volatile private var running = false
    private var record: AudioRecord? = null
    private var reader: Thread? = null
    private var writer: Thread? = null
    private val queue = ArrayBlockingQueue<ByteArray>(256)
    private var recognizer: SpeechRecognizer? = null
    private var readSide: ParcelFileDescriptor? = null
    private var writeSide: ParcelFileDescriptor? = null
    private val finished = CompletableDeferred<Unit>()

    fun elapsedMs(): Long = bytes * 1000 / (SAMPLE_RATE * 2)

    /** Call on the main thread after RECORD_AUDIO was granted. */
    @SuppressLint("MissingPermission")
    fun start(withTranscription: Boolean): Boolean {
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val ar = runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, SAMPLE_RATE)) }.getOrNull()
        if (ar == null || ar.state != AudioRecord.STATE_INITIALIZED) { ar?.release(); return false }
        record = ar
        if (withTranscription && Build.VERSION.SDK_INT >= 33) startRecognizer() else finished.complete(Unit)
        runCatching { ar.startRecording() }.onFailure { release(); return false }
        running = true
        reader = Thread({ readLoop(ar) }, "voice-note-capture").apply { start() }
        return true
    }

    private fun readLoop(ar: AudioRecord) {
        val buf = ByteArray(3200) // 100 ms
        BufferedOutputStream(FileOutputStream(pcmFile)).use { out ->
            while (running) {
                val n = ar.read(buf, 0, buf.size)
                if (n <= 0) { if (n < 0) break else continue }
                out.write(buf, 0, n)
                bytes += n
                var p = 0
                var i = 0
                while (i + 1 < n) { val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt(); val a = if (s < 0) -s else s; if (a > p) p = a; i += 2 }
                peak = p
                if (writeSide != null) queue.offer(buf.copyOf(n)) // never block capture on the recogniser
            }
        }
        runCatching { ar.stop() }
    }

    private fun startRecognizer() {
        if (Build.VERSION.SDK_INT < 33) return
        val r = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() ?: run { recognizerFailed = true; finished.complete(Unit); return }
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: run { r.destroy(); recognizerFailed = true; finished.complete(Unit); return }
        recognizer = r; readSide = pipe[0]; writeSide = pipe[1]
        writer = Thread({
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                    while (true) {
                        val chunk = queue.poll(200, TimeUnit.MILLISECONDS)
                        if (chunk == null) { if (!running && queue.isEmpty()) break else continue }
                        if (chunk.isEmpty()) break
                        out.write(chunk)
                    }
                }
            }
        }, "voice-note-pipe").apply { start() }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(b: Bundle?) { partial = first(b) ?: partial }
            override fun onSegmentResults(b: Bundle) { first(b)?.let { segments += it }; partial = "" }
            override fun onEndOfSegmentedSession() { finished.complete(Unit) }
            override fun onResults(b: Bundle?) { first(b)?.let { segments += it }; partial = ""; finished.complete(Unit) }
            override fun onError(error: Int) {
                // ERROR_NO_MATCH / SPEECH_TIMEOUT just mean silence; anything else = transcription unavailable.
                if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) recognizerFailed = true
                finished.complete(Unit)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        runCatching { r.startListening(intent) }.onFailure { recognizerFailed = true; finished.complete(Unit) }
    }

    private fun first(b: Bundle?): String? = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    /** Stops capture, lets the recogniser finish (a few seconds at most) and returns the recorded length in ms. */
    suspend fun stop(): Long {
        running = false
        withContext(Dispatchers.IO) { reader?.join(2000) }
        queue.offer(ByteArray(0))
        withTimeoutOrNull(6000) { finished.await() }
        partial.takeIf { it.isNotBlank() }?.let { segments += it; partial = "" }
        release()
        return elapsedMs()
    }

    fun cancel() {
        running = false
        queue.offer(ByteArray(0))
        release()
        pcmFile.delete()
    }

    private fun release() {
        runCatching { recognizer?.cancel() }; runCatching { recognizer?.destroy() }; recognizer = null
        runCatching { readSide?.close() }; readSide = null
        runCatching { record?.release() }; record = null
    }
}

/** PCM -> playable attachment files. */
internal object PcmAudio {
    /** AAC-LC in an .m4a container. False when the device has no usable encoder (use [toWav] then). */
    fun toM4a(pcm: File, out: File, sampleRate: Int): Boolean {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        try {
            val mime = MediaFormat.MIMETYPE_AUDIO_AAC
            val format = MediaFormat.createAudioFormat(mime, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            codec = MediaCodec.createEncoderByType(mime)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            var muxing = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var samples = 0L
            var stalled = 0
            FileInputStream(pcm).use { input ->
                val chunk = ByteArray(4096)
                while (true) {
                    if (++stalled > 5000) return false
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val buf = codec.getInputBuffer(i)!!
                            buf.clear()
                            val n = input.read(chunk, 0, minOf(chunk.size, buf.remaining()))
                            val pts = samples * 1_000_000L / sampleRate
                            if (n <= 0) { codec.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                            else { buf.put(chunk, 0, n); codec.queueInputBuffer(i, 0, n, pts, 0); samples += n / 2 }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start(); muxing = true }
                        o >= 0 -> {
                            val data = codec.getOutputBuffer(o)
                            val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                            if (data != null && info.size > 0 && muxing && !config) {
                                data.position(info.offset); data.limit(info.offset + info.size)
                                muxer.writeSampleData(track, data, info)
                                stalled = 0
                            }
                            codec.releaseOutputBuffer(o, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        }
                    }
                }
            }
            runCatching { muxer.stop() }
            return out.exists() && out.length() > 0
        } catch (t: Throwable) {
            return false
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { muxer?.release() }
        }
    }

    /** 16-bit mono WAV: a 44-byte header in front of the PCM. */
    fun toWav(pcm: File, out: File, sampleRate: Int) {
        val dataLen = pcm.length()
        RandomAccessFile(out, "rw").use { f ->
            f.setLength(0)
            fun le32(v: Long) { f.write((v and 0xFF).toInt()); f.write(((v shr 8) and 0xFF).toInt()); f.write(((v shr 16) and 0xFF).toInt()); f.write(((v shr 24) and 0xFF).toInt()) }
            fun le16(v: Int) { f.write(v and 0xFF); f.write((v shr 8) and 0xFF) }
            f.writeBytes("RIFF"); le32(36 + dataLen); f.writeBytes("WAVE")
            f.writeBytes("fmt "); le32(16); le16(1); le16(1); le32(sampleRate.toLong()); le32(sampleRate * 2L); le16(2); le16(16)
            f.writeBytes("data"); le32(dataLen)
            FileInputStream(pcm).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n < 0) break; f.write(buf, 0, n) }
            }
        }
    }

    /** Writes the best playable file next to [pcm]'s destination; returns (file, mime) or null. */
    fun finish(pcm: File, sampleRate: Int): Pair<File, String>? {
        val m4a = AppGraph.repo.newAttachmentFile("m4a")
        if (toM4a(pcm, m4a, sampleRate)) return m4a to "audio/mp4"
        m4a.delete()
        return try {
            val wav = AppGraph.repo.newAttachmentFile("wav")
            toWav(pcm, wav, sampleRate)
            wav to "audio/wav"
        } catch (e: IOException) { null }
    }
}
