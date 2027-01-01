// Functions behind `in.sharadraj.localboli.ai.Llm`. The Kotlin side makes every call from one thread, except stop().
#include "llama.h"

#include <algorithm>
#include <atomic>
#include <jni.h>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>

namespace {

struct Llm {
    llama_model * model = nullptr;
    llama_context * context = nullptr;
    llama_sampler * sampler = nullptr;
    const llama_vocab * vocab = nullptr;
    llama_token last = 0;
    int used = 0;
    std::atomic<bool> stopped{false};

    ~Llm() {
        if (sampler) llama_sampler_free(sampler);
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};

// What goes wrong becomes a Java exception instead of a crash.
template <typename T, typename F> T guard(JNIEnv * env, T none, F f) {
    try {
        return f();
    } catch (const std::exception & e) {
        env->ThrowNew(env->FindClass("java/lang/RuntimeException"), e.what());
    } catch (...) {
        env->ThrowNew(env->FindClass("java/lang/RuntimeException"), "the model failed unexpectedly");
    }
    return none;
}

// Text crosses as UTF-8 bytes: JNI's own strings spell emoji differently, and a token may end inside a letter.
std::string bytes(JNIEnv * env, jbyteArray a) {
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, (jsize) s.size(), (jbyte *) s.data());
    return s;
}

// False if stop() was called meanwhile.
bool decode(Llm & l, llama_token * tokens, int n) {
    int r = llama_decode(l.context, llama_batch_get_one(tokens, n));
    if (l.stopped) return false;
    if (r != 0) throw std::runtime_error("the model could not go on (" + std::to_string(r) + ")");
    l.used += n;
    return true;
}

} // namespace

#define JNI(type, name) extern "C" JNIEXPORT type JNICALL Java_in_sharadraj_localboli_ai_Llm_##name

JNI(jlong, load)(JNIEnv * env, jclass, jbyteArray path, jint room, jint threads) {
    return guard<jlong>(env, 0, [&]() -> jlong {
        llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
        static const bool ready = (llama_backend_init(), true);
        (void) ready;
        auto l = std::make_unique<Llm>();
        l->model = llama_model_load_from_file(bytes(env, path).c_str(), llama_model_default_params());
        if (!l->model) throw std::runtime_error("the model file could not be read");
        l->vocab = llama_model_get_vocab(l->model);
        auto p = llama_context_default_params();
        p.n_ctx = room;
        p.n_batch = p.n_ubatch = 256;
        p.n_threads = p.n_threads_batch = threads;
        p.abort_callback = [](void * d) { return ((Llm *) d)->stopped.load(); };
        p.abort_callback_data = l.get();
        l->context = llama_init_from_model(l->model, p);
        if (!l->context) throw std::runtime_error("not enough memory for the model");
        return (jlong) l.release();
    });
}

JNI(void, free)(JNIEnv *, jclass, jlong h) { delete (Llm *) h; }

/// From any thread: what runs now ends soon.
JNI(void, stop)(JNIEnv *, jclass, jlong h) { ((Llm *) h)->stopped = true; }

/// Reads the prompt. Returns how many tokens it has, or -1 when it does not fit with `reserve` tokens for the answer.
JNI(jint, start)(JNIEnv * env, jclass, jlong h, jbyteArray prompt, jfloat temperature, jint reserve) {
    return guard<jint>(env, -1, [&]() -> jint {
        Llm & l = *(Llm *) h;
        l.stopped = false;
        std::string s = bytes(env, prompt);
        std::vector<llama_token> tokens(s.size() + 8);
        int n = llama_tokenize(l.vocab, s.data(), (int) s.size(), tokens.data(), (int) tokens.size(), true, true);
        if (n <= 0) throw std::runtime_error("the text could not be read");
        if (n + reserve > (int) llama_n_ctx(l.context)) return -1;
        llama_memory_clear(llama_get_memory(l.context), true);
        l.used = 0;
        if (l.sampler) llama_sampler_free(l.sampler);
        l.sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (temperature > 0) {
            llama_sampler_chain_add(l.sampler, llama_sampler_init_top_k(40));
            llama_sampler_chain_add(l.sampler, llama_sampler_init_top_p(0.9f, 1));
            llama_sampler_chain_add(l.sampler, llama_sampler_init_temp(temperature));
            llama_sampler_chain_add(l.sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        } else {
            llama_sampler_chain_add(l.sampler, llama_sampler_init_greedy());
        }
        const int step = (int) llama_n_batch(l.context);
        for (int i = 0; i < n; i += step) if (!decode(l, tokens.data() + i, std::min(step, n - i))) return n;
        return n;
    });
}

/// The next piece of the answer as UTF-8 bytes, or null at its end.
JNI(jbyteArray, next)(JNIEnv * env, jclass, jlong h) {
    return guard<jbyteArray>(env, nullptr, [&]() -> jbyteArray {
        Llm & l = *(Llm *) h;
        if (l.stopped || l.used + 1 >= (int) llama_n_ctx(l.context)) return nullptr;
        l.last = llama_sampler_sample(l.sampler, l.context, -1);
        if (llama_vocab_is_eog(l.vocab, l.last)) return nullptr;
        char piece[256];
        int n = llama_token_to_piece(l.vocab, l.last, piece, sizeof piece, 0, false);
        if (n < 0) n = 0;
        if (!decode(l, &l.last, 1)) return nullptr;
        jbyteArray a = env->NewByteArray(n);
        if (a) env->SetByteArrayRegion(a, 0, n, (const jbyte *) piece);
        return a;
    });
}
