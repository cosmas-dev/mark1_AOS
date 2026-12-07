#include <jni.h>
#include <array>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>
#include "ggml-backend.h"
#include "llama-cpp.h"
#include "mtmd-helper.h"

namespace {
void check(bool ok, const char *message) {
    if (!ok) throw std::runtime_error(message);
}

std::string bytes(JNIEnv *env, jbyteArray input) {
    const auto size = env->GetArrayLength(input);
    std::string value(size, '\0');
    env->GetByteArrayRegion(input, 0, size, reinterpret_cast<jbyte *>(value.data()));
    check(!env->ExceptionCheck(), "Reading JNI input failed");
    return value;
}

std::string generate(JNIEnv *env, const std::string &root, const std::string &instruction,
                     jobjectArray rgbViews) {
    static std::once_flag init;
    std::call_once(init, [] { ggml_backend_load_all(); llama_backend_init(); });
    auto modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0;
    llama_model_ptr model(llama_model_load_from_file((root + "/base-Q4_K_M.gguf").c_str(), modelParams));
    check(bool(model), "Gemma base load failed");
    // The model owns its loaded adapter.
    auto *adapter = llama_adapter_lora_init(model.get(), (root + "/explain-lora.gguf").c_str());
    check(adapter != nullptr, "Gemma LoRA load failed");
    auto contextParams = llama_context_default_params();
    contextParams.n_ctx = 1536;
    contextParams.n_batch = contextParams.n_ubatch = 128;
    contextParams.n_threads = contextParams.n_threads_batch = 4;
    llama_context_ptr context(llama_init_from_model(model.get(), contextParams));
    check(bool(context), "Gemma context allocation failed");
    float scale = 1.0f;
    check(llama_set_adapters_lora(context.get(), &adapter, 1, &scale) == 0, "Gemma LoRA activation failed");

    auto visionParams = mtmd_context_params_default();
    visionParams.use_gpu = visionParams.warmup = false;
    visionParams.n_threads = 4;
    visionParams.image_min_tokens = visionParams.image_max_tokens = 64;
    mtmd::context_ptr vision(mtmd_init_from_file((root + "/mmproj-q8.gguf").c_str(), model.get(), visionParams));
    check(vision && mtmd_support_vision(vision.get()), "Gemma vision load failed");

    // The frozen non-thinking template has a single user turn with five images before the text.
    std::string prompt = "<|turn>user\n";
    mtmd::bitmaps images;
    constexpr std::array<int, 5> sizes{448, 224, 224, 224, 224};
    check(env->GetArrayLength(rgbViews) == sizes.size(), "Expected five RGB views");
    for (size_t i = 0; i < sizes.size(); ++i) {
        auto view = static_cast<jbyteArray>(env->GetObjectArrayElement(rgbViews, i));
        check(view && env->GetArrayLength(view) == sizes[i] * sizes[i] * 3, "Unexpected RGB view size");
        auto rgb = bytes(env, view);
        env->DeleteLocalRef(view);
        images.entries.emplace_back(sizes[i], sizes[i], reinterpret_cast<const unsigned char *>(rgb.data()));
        check(bool(images.entries.back().ptr), "RGB bitmap allocation failed");
        prompt += mtmd_default_marker();
    }
    prompt += instruction + "<turn|>\n<|turn>model\n";
    auto pointers = images.c_ptr();
    mtmd_input_text text{prompt.data(), prompt.size(), true, true};
    mtmd::input_chunks_ptr chunks(mtmd_input_chunks_init());
    check(chunks && mtmd_tokenize(vision.get(), chunks.get(), &text, pointers.data(), pointers.size()) == 0,
          "Gemma multimodal tokenization failed");
    constexpr int maxTokens = 512;
    check(mtmd_helper_get_n_pos(chunks.get()) + maxTokens <= llama_n_ctx(context.get()), "Gemma context too short");
    llama_pos position = 0;
    check(mtmd_helper_eval_chunks(vision.get(), context.get(), chunks.get(), 0, 0, 128, true, &position) == 0,
          "Gemma image or prompt evaluation failed");

    const auto *vocab = llama_model_get_vocab(model.get());
    llama_sampler_ptr sampler(llama_sampler_init_greedy());
    llama_batch_ext_ptr batch(llama_batch_ext_init(context.get()));
    check(sampler && batch, "Gemma decoder allocation failed");
    std::string output;
    std::vector<char> piece(128);
    for (int step = 0; step < maxTokens; ++step) {
        const auto token = llama_sampler_sample(sampler.get(), context.get(), -1);
        if (llama_vocab_is_eog(vocab, token)) return output;
        int n = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, true);
        if (n < 0) {
            piece.resize(-n);
            n = llama_token_to_piece(vocab, token, piece.data(), piece.size(), 0, true);
        }
        check(n >= 0, "Gemma token decoding failed");
        output.append(piece.data(), n);
        llama_batch_ext_clear(batch.get());
        const int idx = llama_batch_ext_add_token(batch.get(), 0, token);
        check(idx >= 0 && llama_batch_ext_set_pos(batch.get(), idx, &position) &&
              llama_batch_ext_set_output_logits(batch.get(), idx, true), "Gemma decoder batch failed");
        check(llama_process(context.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()) == 0, "Gemma generation failed");
        ++position;
    }
    throw std::runtime_error("Gemma generation reached token limit");
}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_cosmasbio_mark1_shadow_GemmaShadowEngine_generateNative(
    JNIEnv *env, jobject, jbyteArray root, jbyteArray instruction, jobjectArray views) {
    try {
        const auto result = generate(env, bytes(env, root), bytes(env, instruction), views);
        auto out = env->NewByteArray(result.size());
        if (out) env->SetByteArrayRegion(out, 0, result.size(), reinterpret_cast<const jbyte *>(result.data()));
        return out;
    } catch (const std::exception &error) {
        if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
        return nullptr;
    }
}
