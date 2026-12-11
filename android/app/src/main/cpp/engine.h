// A small wrapper around llama.cpp: load a model, then turn one prompt into one reply.
// Shared by the phone app (through JNI) and by tools/llm/cli.cpp for testing on a computer.
#pragma once

#include <atomic>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "llama.h"
#include "sampling.h"

namespace lekha {

class Engine {
public:
    ~Engine() {
        if (ctx_) llama_free(ctx_);
        if (model_) llama_model_free(model_);
    }

    // Returns an empty string on success, otherwise a short reason.
    std::string load(const std::string &path, int threads, int n_ctx) {
        llama_backend_init();
        llama_model_params model_params = llama_model_default_params();
        model_ = llama_model_load_from_file(path.c_str(), model_params);
        if (!model_) return "could not read the model file";

        llama_context_params params = llama_context_default_params();
        params.n_ctx = n_ctx;
        params.n_batch = kBatch;
        params.n_ubatch = kBatch;
        params.n_threads = threads;
        params.n_threads_batch = threads;
        ctx_ = llama_init_from_model(model_, params);
        if (!ctx_) return "could not set up the model (out of memory?)";
        n_ctx_ = static_cast<int>(llama_n_ctx(ctx_));
        return "";
    }

    // Stops a running generate() soon. Safe to call from another thread.
    void cancel() { cancel_.store(true); }

    int tokens_in(const std::string &text) const {
        return static_cast<int>(common_tokenize(ctx_, text, false, true).size());
    }

    // `prompt` is already in the model's chat format. Writes the reply to `out`.
    // Returns an empty string on success, otherwise a short reason.
    std::string generate(const std::string &prompt, int max_new, std::string &out) {
        cancel_.store(false);
        out.clear();
        llama_memory_clear(llama_get_memory(ctx_), false);

        auto tokens = common_tokenize(ctx_, prompt, false, true);
        if (tokens.empty()) return "empty prompt";
        // Keep room for the reply.
        const int room = n_ctx_ - max_new - 8;
        if (room < 16) return "context too small";
        if (static_cast<int>(tokens.size()) > room) tokens.erase(tokens.begin(), tokens.end() - room);

        common_batch batch(ctx_);
        int position = 0;
        for (size_t start = 0; start < tokens.size(); start += kBatch) {
            if (cancel_.load()) return "cancelled";
            batch.clear();
            const size_t end = std::min(tokens.size(), start + static_cast<size_t>(kBatch));
            for (size_t i = start; i < end; i++) {
                batch.add(tokens[i], position++, 0, i == tokens.size() - 1);
            }
            if (llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) return "failed while reading the prompt";
        }

        common_params_sampling sampling;
        sampling.temp = 0.4f;
        sampling.top_k = 20;
        sampling.top_p = 0.8f;
        sampling.penalty_repeat = 1.05f;
        common_sampler *sampler = common_sampler_init(model_, sampling);
        const llama_vocab *vocab = llama_model_get_vocab(model_);

        std::string reason;
        for (int i = 0; i < max_new; i++) {
            if (cancel_.load()) {
                reason = "cancelled";
                break;
            }
            const llama_token token = common_sampler_sample(sampler, ctx_, -1);
            common_sampler_accept(sampler, token, true);
            if (llama_vocab_is_eog(vocab, token)) break;
            out += common_token_to_piece(ctx_, token);
            batch.clear();
            batch.add(token, position++, 0, true);
            if (llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
                reason = "failed while writing";
                break;
            }
        }
        common_sampler_free(sampler);
        return reason;
    }

private:
    static constexpr int kBatch = 512;
    llama_model *model_ = nullptr;
    llama_context *ctx_ = nullptr;
    int n_ctx_ = 0;
    std::atomic<bool> cancel_{false};
};

}  // namespace lekha
