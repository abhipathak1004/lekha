// Development tool: run the same engine as the phone app on a computer.
//   lekha-llm-cli model.gguf prompt.txt [max_new_tokens] [threads]
// The prompt file holds the user message; the Qwen chat format is added here.
#include <chrono>
#include <fstream>
#include <iostream>
#include <sstream>

#include "engine.h"

int main(int argc, char **argv) {
    if (argc < 3) {
        std::cerr << "usage: lekha-llm-cli model.gguf prompt.txt [max_new_tokens] [threads]\n";
        return 2;
    }
    const int max_new = argc > 3 ? std::stoi(argv[3]) : 600;
    const int threads = argc > 4 ? std::stoi(argv[4]) : 8;
    std::ifstream in(argv[2]);
    std::stringstream user;
    user << in.rdbuf();

    lekha::Engine engine;
    auto begun = std::chrono::steady_clock::now();
    if (auto err = engine.load(argv[1], threads, 6144); !err.empty()) {
        std::cerr << "load: " << err << "\n";
        return 1;
    }
    const std::string prompt = "<|im_start|>user\n" + user.str() +
                               "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    const int prompt_tokens = engine.tokens_in(prompt);
    auto loaded = std::chrono::steady_clock::now();
    std::string out;
    auto err = engine.generate(prompt, max_new, out);
    auto done = std::chrono::steady_clock::now();
    auto seconds = [](auto a, auto b) { return std::chrono::duration<double>(b - a).count(); };
    std::cout << out << "\n";
    std::cerr << "load " << seconds(begun, loaded) << " s, prompt " << prompt_tokens << " tokens, reply "
              << seconds(loaded, done) << " s" << (err.empty() ? "" : ", " + err) << "\n";
    return err.empty() || err == "cancelled" ? 0 : 1;
}
