// The bridge between model/Engine.kt and the two engines: llama.cpp and TinyASR (native/voice). Text crosses as UTF-8 bytes, because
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

// native/voice/src/lib.rs
struct Listener;
extern "C" {
Listener * daftar_voice_open(const char * model, const char * vad, const char * language, uint32_t threads);
void daftar_voice_hear(Listener * listener, const float * samples, size_t count);
size_t daftar_voice_finish(Listener * listener, uint8_t * out, size_t out_len);
void daftar_voice_close(Listener * listener);
}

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
    // The largest vocabulary full of these adds less than 0.00000000001 to a sum that is at least 1.
    constexpr double NOTHING = -38;
    double all = 0;
    for (int i = 0; i < size; i++) {
        const double below = (double) logits[i] - most;
        if (below > NOTHING) all += std::exp(below);
    }
    return std::exp((double) logits[token] - most) / all;
}

/** The likeliest of [some] that the [rules] allow, or null. They are in the order to take equally likely ones in. */
const llama_token_data * allowed(llama_sampler * rules, std::vector<llama_token_data> & some) {
    llama_token_data_array array = {some.data(), some.size(), -1, false};
    llama_sampler_apply(rules, &array);
    const auto best = std::max_element(some.begin(), some.end(), [](const auto & a, const auto & b) { return a.logit < b.logit; });
    return best->logit == -INFINITY ? nullptr : &*best;
}

/** The likeliest token that the [rules] allow. Looking them up takes much longer than the rest, so the likeliest ones go first. */
llama_token pick(llama_sampler * rules, const float * logits, int size) {
    const llama_token likeliest = (llama_token) (std::max_element(logits, logits + size) - logits);
    std::vector<llama_token_data> some = {{likeliest, logits[likeliest], 0}};
    if (allowed(rules, some)) return likeliest;

    std::vector<llama_token_data> all(size);
    for (llama_token i = 0; i < size; i++) all[i] = {i, logits[i], 0};
    some.resize(std::min(size, 256));
    std::partial_sort_copy(all.begin(), all.end(), some.begin(), some.end(), [](const auto & a, const auto & b) {
        return a.logit > b.logit || (a.logit == b.logit && a.id < b.id);
    });
    if (const auto best = allowed(rules, some)) return best->id;
    const auto best = allowed(rules, all);
    return best ? best->id : 0;
}

/** A model, and what it works in while it answers, which takes a while to set up. */
struct Reader {
    llama_model * model;
    Context context{nullptr, llama_free};

    explicit Reader(llama_model * model) : model(model) {}
    Reader(const Reader &) = delete;
    ~Reader() {
        context.reset();
        llama_model_free(model);
    }

    /** Empty, with room for [count] tokens and [most] after them. */
    llama_context * start(int count, int most) {
        if (context && (uint32_t) (count + most) <= llama_n_ctx(context.get()) && (uint32_t) count <= llama_n_batch(context.get())) {
            llama_memory_clear(llama_get_memory(context.get()), true);
            return context.get();
        }
        // Room for a longer question too. More of it takes more memory.
        count = (count / 64 + 1) * 64;
        llama_context_params settings = llama_context_default_params();
        settings.n_ctx = count + most;
        settings.n_batch = count;
        settings.n_threads = LANGUAGE_THREADS;
        settings.n_threads_batch = LANGUAGE_THREADS;
        context.reset();  // First, so that there are never two.
        context.reset(llama_init_from_model(model, settings));
        return context.get();
    }
};

/** [sureness] becomes the chance of the least likely token in the answer, its end included. */
bool answer(Reader & reader, const std::string & question, const std::string & grammar, int most, std::string & result, float & sureness) {
    const llama_vocab * vocab = llama_model_get_vocab(reader.model);
    const std::string prompt = asked(reader.model, question);
    const int count = -llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), nullptr, 0, true, true);
    if (count <= 0) return false;
    std::vector<llama_token> tokens(count);
    if (llama_tokenize(vocab, prompt.c_str(), (int) prompt.size(), tokens.data(), count, true, true) != count) return false;

    llama_context * context = reader.start(count, most);
    if (!context) return false;
    Sampler rules(llama_sampler_init_grammar(vocab, grammar.c_str(), "root"), llama_sampler_free);
    if (!rules) return false;

    Batch batch(llama_batch_ext_init(context), llama_batch_ext_free);
    llama_pos position = 0;
    sureness = 1;
    for (int i = 0; i < most; i++) {
        if (!read(context, batch.get(), tokens, position)) return false;
        const float * logits = llama_get_logits_ith(context, -1);
        const llama_token next = pick(rules.get(), logits, llama_vocab_n_tokens(vocab));
        llama_sampler_accept(rules.get(), next);
        sureness = std::min(sureness, (float) chance(logits, llama_vocab_n_tokens(vocab), next));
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
        llama_model * model = llama_model_load_from_file(text(env, path).c_str(), settings);
        return model ? reinterpret_cast<jlong>(new Reader(model)) : 0;
    } catch (...) {
        return 0;
    }
}

NATIVE(jbyteArray, answer)(JNIEnv * env, jobject, jlong reader, jbyteArray question, jbyteArray grammar, jint most, jfloatArray sureness) {
    try {
        std::string result;
        float sure = 0;
        if (!answer(*reinterpret_cast<Reader *>(reader), text(env, question), text(env, grammar), most, result, sure)) return nullptr;
        env->SetFloatArrayRegion(sureness, 0, 1, &sure);
        return bytes(env, result);
    } catch (...) {
        return nullptr;
    }
}

NATIVE(void, closeReader)(JNIEnv *, jobject, jlong reader) {
    delete reinterpret_cast<Reader *>(reader);
}

/** [path] is a TinyASR model, and [vad] is Silero VAD. */
NATIVE(jlong, openListener)(JNIEnv * env, jobject, jbyteArray path, jbyteArray vad, jbyteArray language) {
    try {
        return reinterpret_cast<jlong>(daftar_voice_open(text(env, path).c_str(), text(env, vad).c_str(), text(env, language).c_str(), THREADS));
    } catch (...) {
        return 0;
    }
}

/** [samples] are the next ones, 16,000 a second, from -1 to 1. False when they could not be kept. */
NATIVE(jboolean, hear)(JNIEnv * env, jobject, jlong listener, jfloatArray samples) {
    try {
        std::vector<float> sound(env->GetArrayLength(samples));
        env->GetFloatArrayRegion(samples, 0, (jsize) sound.size(), sound.data());
        daftar_voice_hear(reinterpret_cast<Listener *>(listener), sound.data(), sound.size());
        return true;
    } catch (...) {
        return false;
    }
}

NATIVE(jbyteArray, writeDown)(JNIEnv * env, jobject, jlong listener) {
    try {
        // A spoken entry is a sentence or two: this is far more than it can be.
        std::vector<uint8_t> out(16 * 1024);
        const size_t length = daftar_voice_finish(reinterpret_cast<Listener *>(listener), out.data(), out.size());
        return bytes(env, std::string(reinterpret_cast<const char *>(out.data()), length));
    } catch (...) {
        return nullptr;
    }
}

NATIVE(void, closeListener)(JNIEnv *, jobject, jlong listener) {
    daftar_voice_close(reinterpret_cast<Listener *>(listener));
}
