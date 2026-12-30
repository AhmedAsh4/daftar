// The bridge between model/Engine.kt and the three engines: llama.cpp, whisper.cpp and TinyASR (native/voice). Text crosses as UTF-8 bytes, because
// JNI strings use another encoding and abort on characters outside it. Failures return null.

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <exception>
#include <jni.h>
#include <memory>
#include <string>
#include <vector>

#include "llama.h"
#include "whisper.h"

// native/voice/src/lib.rs
extern "C" int64_t daftar_voice_transcribe(const char * model, const char * vad, const char * language, const float * samples,
                                           size_t count, uint32_t threads, uint8_t * out, size_t out_len);

namespace {

// More threads than big cores slow every phone down.
constexpr int THREADS = 4;
// llama.cpp's threads wait for each other hundreds of times a word. With four, one core busy drawing the screen made an
// answer ten times slower. Two stay quick, and a model this small hardly needs more.
constexpr int LANGUAGE_THREADS = 2;

using Context = std::unique_ptr<llama_context, decltype(&llama_free)>;
using Sampler = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>;
using Batch = std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)>;

std::string text(JNIEnv * env, jbyteArray bytes) {
    std::string result(env->GetArrayLength(bytes), '\0');
    env->GetByteArrayRegion(bytes, 0, (jsize) result.size(), reinterpret_cast<jbyte *>(result.data()));
    return result;
}

jbyteArray bytes(JNIEnv * env, const std::string & text) {
    jbyteArray result = env->NewByteArray((jsize) text.size());
    if (result) env->SetByteArrayRegion(result, 0, (jsize) text.size(), reinterpret_cast<const jbyte *>(text.data()));
    return result;
}

/** The question in the words the model was trained to be asked in, or as it is when those are unknown. */
std::string asked(const llama_model * model, const std::string & question) {
    const char * form = llama_model_chat_template(model, nullptr);
    if (!form) return question;
    const llama_chat_message message = {"user", question.c_str()};
    std::string result(question.size() * 2 + 256, '\0');
    int length = llama_chat_apply_template(form, &message, 1, true, result.data(), (int) result.size());
    if (length > (int) result.size()) {
        result.resize(length);
        length = llama_chat_apply_template(form, &message, 1, true, result.data(), (int) result.size());
    }
    if (length <= 0) return question;
    result.resize(length);
    return result;
}

/** Runs the tokens through the model, so that the next one can be picked. */
bool read(llama_context * context, llama_batch_ext * batch, const std::vector<llama_token> & tokens, llama_pos & position) {
    llama_batch_ext_clear(batch);
    for (size_t i = 0; i < tokens.size(); i++) {
        const int32_t index = llama_batch_ext_add_token(batch, 0, tokens[i]);
        if (index < 0) return false;
        const llama_pos here = position++;
        if (!llama_batch_ext_set_pos(batch, index, &here)) return false;
        if (i + 1 == tokens.size()) llama_batch_ext_set_output_logits(batch, index, true);
    }
    return llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) == 0;
}

/** How likely the model itself finds this token next, whatever the rules allow. */
double chance(const float * logits, int size, llama_token token) {
    const float most = *std::max_element(logits, logits + size);
    double all = 0;
    for (int i = 0; i < size; i++) all += std::exp((double) logits[i] - most);
    return std::exp((double) logits[token] - most) / all;
}

/** [sureness] becomes the chance of the least likely token in the answer, its end included. */
bool answer(const llama_model * model, const std::string & question, const std::string & grammar, int most, std::string & result, float & sureness) {
    const llama_vocab * vocab = llama_model_get_vocab(model);
    const std::string prompt = asked(model, question);
    const int count = -llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), nullptr, 0, true, true);
    if (count <= 0) return false;
    std::vector<llama_token> tokens(count);
    if (llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), tokens.data(), count, true, true) != count) return false;

    llama_context_params settings = llama_context_default_params();
    settings.n_ctx = count + most;
    settings.n_batch = count;
    settings.n_threads = LANGUAGE_THREADS;
    settings.n_threads_batch = LANGUAGE_THREADS;
    Context context(llama_init_from_model(const_cast<llama_model *>(model), settings), llama_free);
    if (!context) return false;

    Sampler sampler(llama_sampler_chain_init(llama_sampler_chain_default_params()), llama_sampler_free);
    llama_sampler * rules = llama_sampler_init_grammar(vocab, grammar.c_str(), "root");
    if (!rules) return false;
    llama_sampler_chain_add(sampler.get(), rules);
    llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());

    Batch batch(llama_batch_ext_init(context.get()), llama_batch_ext_free);
    llama_pos position = 0;
    sureness = 1;
    for (int i = 0; i < most; i++) {
        if (!read(context.get(), batch.get(), tokens, position)) return false;
        const llama_token next = llama_sampler_sample(sampler.get(), context.get(), -1);
        sureness = std::min(sureness, (float) chance(llama_get_logits_ith(context.get(), -1), llama_vocab_n_tokens(vocab), next));
        if (llama_vocab_is_eog(vocab, next)) return true;
        char piece[256];
        const int length = llama_token_to_piece(vocab, next, piece, sizeof piece, 0, false);
        if (length < 0) return false;
        result.append(piece, length);
        tokens = {next};
    }
    // Half a name could still look like one.
    result.resize(result.rfind('\n') + 1);
    return true;
}

}  // namespace

#define NATIVE(type, name) extern "C" JNIEXPORT type JNICALL Java_dev_ahmedashraaff_daftar_model_Native_##name

NATIVE(jlong, openReader)(JNIEnv * env, jobject, jbyteArray path) {
    try {
        llama_backend_init();
        llama_model_params settings = llama_model_default_params();
        settings.n_gpu_layers = 0;
        return reinterpret_cast<jlong>(llama_model_load_from_file(text(env, path).c_str(), settings));
    } catch (...) {
        return 0;
    }
}

NATIVE(jbyteArray, answer)(JNIEnv * env, jobject, jlong model, jbyteArray question, jbyteArray grammar, jint most, jfloatArray sureness) {
    try {
        std::string result;
        float sure = 0;
        if (!answer(reinterpret_cast<llama_model *>(model), text(env, question), text(env, grammar), most, result, sure)) return nullptr;
        env->SetFloatArrayRegion(sureness, 0, 1, &sure);
        return bytes(env, result);
    } catch (...) {
        return nullptr;
    }
}

NATIVE(void, closeReader)(JNIEnv *, jobject, jlong model) {
    llama_model_free(reinterpret_cast<llama_model *>(model));
}

/** [samples] are 16,000 a second, from -1 to 1. */
NATIVE(jbyteArray, transcribe)(JNIEnv * env, jobject, jbyteArray path, jfloatArray samples, jbyteArray language) {
    try {
        whisper_context_params settings = whisper_context_default_params();
        settings.use_gpu = false;
        std::unique_ptr<whisper_context, decltype(&whisper_free)> context(
            whisper_init_from_file_with_params(text(env, path).c_str(), settings), whisper_free);
        if (!context) return nullptr;

        std::vector<float> sound(env->GetArrayLength(samples));
        env->GetFloatArrayRegion(samples, 0, (jsize) sound.size(), sound.data());
        const std::string spoken = text(env, language);

        whisper_full_params how = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        how.n_threads = THREADS;
        how.language = spoken.c_str();
        how.no_timestamps = true;
        how.suppress_nst = true;
        how.print_progress = false;
        how.print_realtime = false;
        how.print_timestamps = false;
        if (whisper_full(context.get(), how, sound.data(), (int) sound.size()) != 0) return nullptr;

        std::string result;
        for (int i = 0; i < whisper_full_n_segments(context.get()); i++) result += whisper_full_get_segment_text(context.get(), i);
        return bytes(env, result);
    } catch (...) {
        return nullptr;
    }
}

/** The same for a TinyASR model, which also needs Silero VAD at [vad]. */
NATIVE(jbyteArray, transcribeTiny)(JNIEnv * env, jobject, jbyteArray path, jbyteArray vad, jfloatArray samples, jbyteArray language) {
    try {
        std::vector<float> sound(env->GetArrayLength(samples));
        env->GetFloatArrayRegion(samples, 0, (jsize) sound.size(), sound.data());
        // A spoken entry is a sentence or two: this is far more than it can be.
        std::vector<uint8_t> out(16 * 1024);
        const int64_t length = daftar_voice_transcribe(text(env, path).c_str(), text(env, vad).c_str(), text(env, language).c_str(),
                                                       sound.data(), sound.size(), THREADS, out.data(), out.size());
        if (length < 0) return nullptr;
        return bytes(env, std::string(reinterpret_cast<const char *>(out.data()), (size_t) length));
    } catch (...) {
        return nullptr;
    }
}
