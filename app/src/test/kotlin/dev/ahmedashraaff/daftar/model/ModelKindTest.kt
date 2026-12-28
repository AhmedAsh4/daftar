package dev.ahmedashraaff.daftar.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModelKindTest {

    @Test
    fun `voice entry takes TinyASR and Whisper models`() {
        assertTrue(ModelKind.VOICE.takes("TZF7".encodeToByteArray()))
        assertTrue(ModelKind.VOICE.takes("TZF6".encodeToByteArray()))
        assertTrue(ModelKind.VOICE.takes("lmgg".encodeToByteArray()))
        assertFalse(ModelKind.VOICE.takes("GGUF".encodeToByteArray()))
        // A zipped .tzf.gz is unzipped before this check, so its own start is not a model.
        assertFalse(ModelKind.VOICE.takes(byteArrayOf(0x1f, 0x8b.toByte(), 8, 0)))
    }

    @Test
    fun `message reading takes only gguf`() {
        assertTrue(ModelKind.READER.takes("GGUF".encodeToByteArray()))
        assertFalse(ModelKind.READER.takes("TZF7".encodeToByteArray()))
        assertFalse(ModelKind.READER.takes("lmgg".encodeToByteArray()))
    }
}
