package dev.ahmedashraaff.daftar

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/** Writes a real but untrained Gemma 3 model, the only kind the app is built to run, of a few kilobytes: one layer, one token per byte, random weights. */
fun writeTinyModel(file: File) {
    val width = 16
    val inner = 32
    val tokens = listOf("<unk>", "<s>", "</s>") + (0..255).map { "<0x%02X>".format(it) }
    val tensors = listOf(
        "token_embd.weight" to listOf(width, tokens.size), "output_norm.weight" to listOf(width), "output.weight" to listOf(width, tokens.size),
        "blk.0.attn_norm.weight" to listOf(width), "blk.0.attn_q.weight" to listOf(width, width), "blk.0.attn_k.weight" to listOf(width, width),
        "blk.0.attn_v.weight" to listOf(width, width), "blk.0.attn_output.weight" to listOf(width, width), "blk.0.ffn_norm.weight" to listOf(width),
        "blk.0.ffn_gate.weight" to listOf(width, inner), "blk.0.ffn_down.weight" to listOf(inner, width), "blk.0.ffn_up.weight" to listOf(width, inner),
        "blk.0.attn_q_norm.weight" to listOf(width / 2), "blk.0.attn_k_norm.weight" to listOf(width / 2),
        "blk.0.post_attention_norm.weight" to listOf(width), "blk.0.post_ffw_norm.weight" to listOf(width),
    )
    val out = Gguf()
    out.raw("GGUF".encodeToByteArray())
    out.int(3)
    out.long(tensors.size.toLong())
    out.long(14)
    out.text("general.architecture", "gemma3")
    out.number("gemma3.context_length", 4096)
    out.number("gemma3.embedding_length", width)
    out.number("gemma3.block_count", 1)
    out.number("gemma3.feed_forward_length", inner)
    out.number("gemma3.attention.head_count", 2)
    out.string("gemma3.attention.layer_norm_rms_epsilon"); out.int(6); out.float(1e-5f)
    out.text("tokenizer.ggml.model", "llama")
    out.string("tokenizer.ggml.tokens"); out.list(8, tokens.size); tokens.forEach(out::string)
    out.string("tokenizer.ggml.scores"); out.list(6, tokens.size); tokens.forEach { _ -> out.float(0f) }
    // 2 is unknown, 3 is control, 6 is a byte.
    out.string("tokenizer.ggml.token_type"); out.list(5, tokens.size); tokens.indices.forEach { out.int(if (it == 0) 2 else if (it < 3) 3 else 6) }
    out.number("tokenizer.ggml.bos_token_id", 1)
    out.number("tokenizer.ggml.eos_token_id", 2)
    out.number("tokenizer.ggml.unknown_token_id", 0)
    var offset = 0L
    tensors.forEach { (name, shape) ->
        out.string(name); out.int(shape.size); shape.forEach { out.long(it.toLong()) }; out.int(0); out.long(offset)
        offset += padded(shape.reduce(Int::times) * 4)
    }
    out.pad()
    val random = Random(1)
    tensors.forEach { (_, shape) -> repeat(shape.reduce(Int::times)) { out.float(random.nextFloat() - 0.5f) }; out.pad() }
    file.writeBytes(out.bytes.toByteArray())
}

private const val ALIGNMENT = 32

private fun padded(size: Int) = (size + ALIGNMENT - 1) / ALIGNMENT * ALIGNMENT

private class Gguf {
    val bytes = ByteArrayOutputStream()
    fun raw(data: ByteArray) = bytes.write(data)
    fun int(value: Int) = raw(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
    fun long(value: Long) = raw(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array())
    fun float(value: Float) = int(value.toRawBits())
    fun string(value: String) { long(value.encodeToByteArray().size.toLong()); raw(value.encodeToByteArray()) }
    fun text(key: String, value: String) { string(key); int(8); string(value) }
    fun number(key: String, value: Int) { string(key); int(4); int(value) }
    fun list(type: Int, size: Int) { int(9); int(type); long(size.toLong()) }
    fun pad() = raw(ByteArray(padded(bytes.size()) - bytes.size()))
}
