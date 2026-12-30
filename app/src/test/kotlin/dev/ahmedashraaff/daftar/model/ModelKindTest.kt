package dev.ahmedashraaff.daftar.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModelKindTest {

    @Test
    fun `voice entry takes TinyASR models`() {
        assertTrue(ModelKind.VOICE.takes("TZF7".encodeToByteArray()))
        assertTrue(ModelKind.VOICE.takes("TZF6".encodeToByteArray()))
        // A Whisper model, which could be picked as a file up to 0.6.0.
        assertFalse(ModelKind.VOICE.takes("lmgg".encodeToByteArray()))
        assertFalse(ModelKind.VOICE.takes("GGUF".encodeToByteArray()))
        // A zipped .tzf.gz is unzipped before this check, so its own start is not a model.
        assertFalse(ModelKind.VOICE.takes(byteArrayOf(0x1f, 0x8b.toByte(), 8, 0)))
    }

    @Test
    fun `questions take a model for llama cpp`() {
        assertTrue(ModelKind.ASK.takes("GGUF".encodeToByteArray()))
        assertFalse(ModelKind.ASK.takes("TZF7".encodeToByteArray()))
    }
}
