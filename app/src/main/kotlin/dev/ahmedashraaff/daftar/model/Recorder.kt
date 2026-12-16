package dev.ahmedashraaff.daftar.model

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.util.Log
import androidx.annotation.RequiresPermission

private const val SAMPLES_A_SECOND = 16_000
private const val LONGEST_SECONDS = 30

/** Whisper refuses anything shorter than a second. */
private const val SHORTEST_SAMPLES = SAMPLES_A_SECOND * 11 / 10

/** Listens until [isDone] or half a minute has passed. The sound stays in memory. Null when the microphone is taken. */
@RequiresPermission(Manifest.permission.RECORD_AUDIO)
fun recordSpeech(isDone: () -> Boolean): FloatArray? = try {
    record(isDone)
} catch (e: RuntimeException) {
    // A microphone without this format, or a permission taken back a moment ago.
    Log.e("Daftar", "Could not record: ${e.javaClass.simpleName}")
    null
}

@RequiresPermission(Manifest.permission.RECORD_AUDIO)
private fun record(isDone: () -> Boolean): FloatArray? {
    val smallest = AudioRecord.getMinBufferSize(SAMPLES_A_SECOND, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    if (smallest <= 0) return null
    val microphone = AudioRecord(
        AudioSource.VOICE_RECOGNITION, SAMPLES_A_SECOND, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(smallest, SAMPLES_A_SECOND),
    )
    try {
        if (microphone.state != AudioRecord.STATE_INITIALIZED) return null
        microphone.startRecording()
        if (microphone.recordingState != AudioRecord.RECORDSTATE_RECORDING) return null
        val sound = ShortArray(SAMPLES_A_SECOND * LONGEST_SECONDS)
        var length = 0
        while (!isDone() && length < sound.size) {
            val read = microphone.read(sound, length, minOf(SAMPLES_A_SECOND / 10, sound.size - length))
            if (read < 0) return null
            length += read
        }
        return FloatArray(maxOf(length, SHORTEST_SAMPLES)) { if (it < length) sound[it] / 32768f else 0f }
    } finally {
        microphone.release()
    }
}
