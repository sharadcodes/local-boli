package `in`.sharadraj.localboli.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import `in`.sharadraj.localboli.Problem
import `in`.sharadraj.localboli.R
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** Records the microphone into memory as 16 kHz mono floats. Nothing is written to storage. */
class Recorder(private val onLevel: (Float) -> Unit, private val onFull: () -> Unit) {
    private val lock = Any()
    private var samples = FloatArray(RATE * 30)
    private var count = 0
    private var loudest = 0f

    @Volatile private var stop = false

    /** True once the last sample has arrived. */
    @Volatile var stopped = false
        private set

    val size: Int get() = synchronized(lock) { count }

    /** Android hands out pure silence instead of an error when it does not let the app listen. */
    val wasMuted: Boolean get() = synchronized(lock) { count > RATE / 2 && loudest == 0f }

    fun copy(from: Int, to: Int): FloatArray = synchronized(lock) { samples.copyOfRange(from, to) }

    /** Plays a clip (raw 16 kHz mono 32-bit floats) at normal speed as if it came from the microphone. For testing. */
    fun play(clip: File) {
        val bytes = ByteBuffer.wrap(clip.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val pcm = FloatArray(bytes.remaining()).also(bytes::get)
        thread(name = "clip") {
            var at = 0
            while (!stop) {
                val part = if (at < pcm.size) pcm.copyOfRange(at, minOf(at + RATE / 20, pcm.size)) else FloatArray(RATE / 20)
                at += part.size
                append(part, part.size)
                onLevel(loudness(part, part.size))
                Thread.sleep(50)
            }
            stopped = true
        }
    }

    @SuppressLint("MissingPermission") // checked by the caller, and a refusal is handled as an error
    fun start() {
        val buffer = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE)
        val record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buffer)
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw Problem(R.string.error_mic)
        }
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            record.release()
            throw Problem(R.string.error_mic_busy)
        }
        thread(name = "microphone", priority = Thread.MAX_PRIORITY) {
            val shorts = ShortArray(RATE / 20)
            val floats = FloatArray(shorts.size)
            try {
                while (!stop) {
                    val n = record.read(shorts, 0, shorts.size)
                    if (n <= 0) break
                    for (i in 0 until n) floats[i] = shorts[i] / 32768f
                    val full = append(floats, n)
                    onLevel(loudness(floats, n))
                    if (full) {
                        onFull()
                        break
                    }
                }
            } finally {
                runCatching { record.stop() }
                record.release()
                stopped = true
            }
        }
    }

    fun stop() {
        stop = true
    }

    private fun loudness(pcm: FloatArray, n: Int): Float {
        var sum = 0.0
        for (i in 0 until n) sum += pcm[i] * pcm[i]
        return sqrt(sum / n).toFloat()
    }

    /** Returns whether the longest recording is reached. */
    private fun append(pcm: FloatArray, n: Int): Boolean = synchronized(lock) {
        if (count + n > samples.size) samples = samples.copyOf(minOf(maxOf(samples.size * 2, count + n), maxOf(LONGEST, count + n)))
        pcm.copyInto(samples, count, 0, n)
        count += n
        for (i in 0 until n) loudest = maxOf(loudest, kotlin.math.abs(pcm[i]))
        count >= LONGEST
    }

    companion object {
        const val RATE = 16_000
        const val LONGEST = RATE * 60 * 10
    }
}
