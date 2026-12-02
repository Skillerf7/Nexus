// JNI-Brücke zwischen Kotlin (com.nexus.localai.runtime.JniLlama) und llama.cpp.
// Nur die öffentliche C-API aus llama.h wird benutzt. Eine Generierung erzeugt einen frischen Kontext,
// damit kein Zustand zwischen Anfragen übrig bleibt und das Modell jederzeit sauber entladen werden kann.
#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <mutex>
#include <string>
#include <vector>

#include "llama.h"

#define TAG "NexusLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

constexpr jint ERR_FAILED = -1;
constexpr jint ERR_PROMPT_TOO_LONG = -2;
constexpr jint ERR_CONTEXT = -3;
constexpr jint ERR_DECODE = -4;

struct Handle {
    llama_model * model = nullptr;
    const llama_vocab * vocab = nullptr;
    int n_ctx = 2048;
    int n_threads = 4;
    std::atomic<bool> cancel{false};
    std::mutex gen_mutex;
};

std::mutex g_err_mutex;
std::string g_last_error;
bool g_backend_ready = false;

void set_error(const std::string & msg) {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    g_last_error = msg;
    LOGE("%s", msg.c_str());
}

std::string bytes_to_string(JNIEnv * env, jbyteArray arr) {
    if (arr == nullptr) return std::string();
    const jsize len = env->GetArrayLength(arr);
    std::string s(static_cast<size_t>(len), '\0');
    if (len > 0) env->GetByteArrayRegion(arr, 0, len, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

jbyteArray string_to_bytes(JNIEnv * env, const std::string & s) {
    jbyteArray out = env->NewByteArray(static_cast<jsize>(s.size()));
    if (out != nullptr && !s.empty()) {
        env->SetByteArrayRegion(out, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte *>(s.data()));
    }
    return out;
}

// Länge des längsten Präfixes, das nur vollständige UTF-8-Zeichen enthält (Rest wartet auf weitere Bytes).
size_t complete_utf8_prefix(const std::string & s) {
    size_t i = s.size();
    // höchstens 3 Fortsetzungsbytes zurückgehen
    size_t back = 0;
    while (i > 0 && back < 4) {
        const unsigned char c = static_cast<unsigned char>(s[i - 1]);
        if ((c & 0xC0) == 0x80) { i--; back++; continue; }   // Fortsetzungsbyte
        size_t need = 1;
        if ((c & 0x80) == 0) need = 1;
        else if ((c & 0xE0) == 0xC0) need = 2;
        else if ((c & 0xF0) == 0xE0) need = 3;
        else if ((c & 0xF8) == 0xF0) need = 4;
        const size_t have = s.size() - (i - 1);
        return have >= need ? s.size() : i - 1;
    }
    return s.size();
}

std::string token_to_piece(const llama_vocab * vocab, llama_token token) {
    std::string piece(32, '\0');
    int n = llama_token_to_piece(vocab, token, &piece[0], static_cast<int>(piece.size()), 0, true);
    if (n < 0) {
        piece.resize(static_cast<size_t>(-n));
        n = llama_token_to_piece(vocab, token, &piece[0], static_cast<int>(piece.size()), 0, true);
    }
    piece.resize(n > 0 ? static_cast<size_t>(n) : 0);
    return piece;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeLoad(JNIEnv * env, jobject, jstring jpath, jint n_ctx, jint n_threads) {
    const char * path = env->GetStringUTFChars(jpath, nullptr);
    std::string p(path);
    env->ReleaseStringUTFChars(jpath, path);

    if (!g_backend_ready) {
        llama_backend_init();
        g_backend_ready = true;
    }

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;   // reine CPU-Inferenz
    mp.use_mmap = true;
    llama_model * model = llama_model_load_from_file(p.c_str(), mp);
    if (model == nullptr) {
        set_error("llama.cpp konnte das Modell nicht laden (Format, Architektur oder Speicher).");
        return 0;
    }
    auto * h = new Handle();
    h->model = model;
    h->vocab = llama_model_get_vocab(model);
    h->n_ctx = n_ctx > 0 ? n_ctx : 2048;
    h->n_threads = n_threads > 0 ? n_threads : 4;
    LOGI("Modell geladen (n_ctx=%d, threads=%d)", h->n_ctx, h->n_threads);
    return reinterpret_cast<jlong>(h);
}

JNIEXPORT jstring JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeLastError(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> lock(g_err_mutex);
    return env->NewStringUTF(g_last_error.c_str());
}

JNIEXPORT void JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeCancel(JNIEnv *, jobject, jlong handle) {
    auto * h = reinterpret_cast<Handle *>(handle);
    if (h != nullptr) h->cancel.store(true);
}

JNIEXPORT void JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto * h = reinterpret_cast<Handle *>(handle);
    if (h == nullptr) return;
    h->cancel.store(true);
    {
        // wartet, bis eine laufende Generierung beendet ist
        std::lock_guard<std::mutex> lock(h->gen_mutex);
        if (h->model != nullptr) llama_model_free(h->model);
        h->model = nullptr;
    }
    delete h;
}

JNIEXPORT jstring JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeSystemInfo(JNIEnv * env, jobject) {
    return env->NewStringUTF(llama_print_system_info());
}

JNIEXPORT jbyteArray JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeFormatChat(JNIEnv * env, jobject, jlong handle, jbyteArray jsystem, jbyteArray juser) {
    auto * h = reinterpret_cast<Handle *>(handle);
    if (h == nullptr || h->model == nullptr) return nullptr;
    const char * tmpl = llama_model_chat_template(h->model, nullptr);
    if (tmpl == nullptr) return nullptr;

    const std::string system = bytes_to_string(env, jsystem);
    const std::string user = bytes_to_string(env, juser);
    std::vector<llama_chat_message> msgs;
    if (jsystem != nullptr && !system.empty()) msgs.push_back({"system", system.c_str()});
    msgs.push_back({"user", user.c_str()});

    std::vector<char> buf(user.size() + system.size() + 4096);
    int n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int32_t>(buf.size()));
    if (n > static_cast<int>(buf.size())) {
        buf.resize(static_cast<size_t>(n));
        n = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), static_cast<int32_t>(buf.size()));
    }
    if (n < 0) return nullptr;
    return string_to_bytes(env, std::string(buf.data(), static_cast<size_t>(n)));
}

JNIEXPORT jint JNICALL
Java_com_nexus_localai_runtime_JniLlama_nativeGenerate(JNIEnv * env, jobject, jlong handle, jbyteArray jprompt,
                                                       jint max_tokens, jfloat temperature, jobject sink) {
    auto * h = reinterpret_cast<Handle *>(handle);
    if (h == nullptr || h->model == nullptr) { set_error("Kein Modell geladen."); return ERR_FAILED; }

    jclass sink_cls = env->GetObjectClass(sink);
    jmethodID on_token = env->GetMethodID(sink_cls, "onToken", "([B)Z");
    if (on_token == nullptr) { set_error("TokenSink.onToken nicht gefunden."); return ERR_FAILED; }

    std::lock_guard<std::mutex> lock(h->gen_mutex);
    h->cancel.store(false);

    const std::string prompt = bytes_to_string(env, jprompt);

    // Tokenisieren
    int n_tokens = -llama_tokenize(h->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
    if (n_tokens <= 0) { set_error("Prompt konnte nicht tokenisiert werden."); return ERR_FAILED; }
    std::vector<llama_token> tokens(static_cast<size_t>(n_tokens));
    if (llama_tokenize(h->vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), tokens.data(),
                       static_cast<int32_t>(tokens.size()), true, true) < 0) {
        set_error("Prompt konnte nicht tokenisiert werden.");
        return ERR_FAILED;
    }
    if (n_tokens + 8 >= h->n_ctx) {
        set_error("Der Prompt ist länger als der Kontext des Modells.");
        return ERR_PROMPT_TOO_LONG;
    }

    // frischer Kontext je Anfrage
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(h->n_ctx);
    cp.n_batch = static_cast<uint32_t>(std::min(h->n_ctx, 512));
    cp.n_threads = h->n_threads;
    cp.n_threads_batch = h->n_threads;
    llama_context * ctx = llama_init_from_model(h->model, cp);
    if (ctx == nullptr) { set_error("Kontext konnte nicht angelegt werden (zu wenig Speicher?)."); return ERR_CONTEXT; }

    llama_sampler * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.95f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    jint result = 0;
    const int batch_size = static_cast<int>(cp.n_batch);

    // Prompt in Blöcken verarbeiten
    int pos = 0;
    while (pos < n_tokens) {
        if (h->cancel.load()) goto done;
        const int n = std::min(batch_size, n_tokens - pos);
        llama_batch batch = llama_batch_get_one(tokens.data() + pos, n);
        if (llama_decode(ctx, batch) != 0) { set_error("Dekodieren des Prompts fehlgeschlagen."); result = ERR_DECODE; goto done; }
        pos += n;
    }

    {
        std::string pending;
        int generated = 0;
        while (generated < max_tokens && !h->cancel.load()) {
            llama_token tok = llama_sampler_sample(smpl, ctx, -1);
            if (llama_vocab_is_eog(h->vocab, tok)) break;

            pending += token_to_piece(h->vocab, tok);
            generated++;

            const size_t ok_len = complete_utf8_prefix(pending);
            if (ok_len > 0) {
                jbyteArray arr = string_to_bytes(env, pending.substr(0, ok_len));
                jboolean cont = env->CallBooleanMethod(sink, on_token, arr);
                env->DeleteLocalRef(arr);
                if (env->ExceptionCheck()) { env->ExceptionClear(); break; }
                pending.erase(0, ok_len);
                if (!cont) break;
            }

            llama_batch next = llama_batch_get_one(&tok, 1);
            if (llama_decode(ctx, next) != 0) { set_error("Dekodieren fehlgeschlagen."); result = ERR_DECODE; break; }
        }
        if (result == 0) result = generated;
    }

done:
    llama_sampler_free(smpl);
    llama_free(ctx);
    return result;
}

} // extern "C"
