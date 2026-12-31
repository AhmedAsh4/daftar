package dev.ahmedashraaff.daftar.model

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder.AudioSource
import android.util.Log
import androidx.annotation.RequiresPermission

private const val SAMPLES_A_SECOND = 16_000
private const val LONGEST_SECONDS = 30

/** Shorter ones are filled up with silence. */
private const val SHORTEST_SAMPLES = SAMPLES_A_SECOND * 11 / 10

/** Listens until [isDone] or half a minute has passed, and gives the sound to [hear] as it comes, which stays in memory. False when the microphone is taken. */
@RequiresPermission(Manifest.permission.RECORD_AUDIO)
fun recordSpeech(isDone: () -> Boolean, hear: (FloatArray) -> Unit): Boolean = try {
    record(isDone, hear)
} catch (e: RuntimeException) {
    // A microphone without this format, or a permission taken back a moment ago.
    Log.e("Daftar", "Could not record: ${e.javaClass.simpleName}")
    false
}

@RequiresPermission(Manifest.permission.RECORD_AUDIO)
private fun record(isDone: () -> Boolean, hear: (FloatArray) -> Unit): Boolean {
    val smallest = AudioRecord.getMinBufferSize(SAMPLES_A_SECOND, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    if (smallest <= 0) return false
    val microphone = AudioRecord(
        AudioSource.VOICE_RECOGNITION, SAMPLES_A_SECOND, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(smallest, SAMPLES_A_SECOND),
    )
    try {
        if (microphone.state != AudioRecord.STATE_INITIALIZED) return false
        microphone.startRecording()
        if (microphone.recordingState != AudioRecord.RECORDSTATE_RECORDING) return false
        val sound = ShortArray(SAMPLES_A_SECOND / 10)
        var length = 0
        while (!isDone() && length < SAMPLES_A_SECOND * LONGEST_SECONDS) {
            val read = microphone.read(sound, 0, sound.size)
            if (read < 0) return false
            hear(FloatArray(read) { sound[it] / 32768f })
            length += read
        }
        if (length < SHORTEST_SAMPLES) hear(FloatArray(SHORTEST_SAMPLES - length))
        return true
    } finally {
        microphone.release()
    }
}
