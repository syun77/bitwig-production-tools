#include "audio.hpp"
#include "midi.hpp"

#include <muscriptor/muscriptor.hpp>
#include <nlohmann/json.hpp>

#include <algorithm>
#include <cctype>
#include <cmath>
#include <csignal>
#include <cstdlib>
#include <iostream>
#include <map>
#include <stdexcept>
#include <string_view>

namespace {
namespace fs = std::filesystem;
using nlohmann::json;

volatile std::sig_atomic_t interrupted = 0;

void interruptHandler(int) {
    interrupted = 1;
}

bool cancelled() {
    return interrupted != 0;
}

enum class Exit { argument = 2, input = 3, model = 4, inference = 5, output = 6, cancelled = 130 };

int failure(Exit exit, std::string_view message) {
    std::string_view code;
    switch (exit) {
        case Exit::argument: code = "INVALID_ARGUMENT"; break;
        case Exit::input: code = "INPUT_ERROR"; break;
        case Exit::model: code = "MODEL_ERROR"; break;
        case Exit::inference: code = "INFERENCE_ERROR"; break;
        case Exit::output: code = "OUTPUT_ERROR"; break;
        case Exit::cancelled: code = "CANCELLED"; break;
    }
    std::cerr << message << '\n';
    std::cout << json{{"schema_version", 1}, {"status", "error"}, {"code", code}, {"message", message}}
        .dump(-1, ' ', false, json::error_handler_t::replace) << '\n';
    return static_cast<int>(exit);
}

void usage() {
    std::cout << "Usage: neuralnote transcribe AUDIO --bpm BPM --instrument NAME --output FILE.mid\n"
                 "                            [--model PATH] [--device auto|metal|cpu]\n"
                 "       neuralnote instruments\n"
                 "       neuralnote --version\n";
}

struct Arguments {
    fs::path input;
    fs::path output;
    fs::path model;
    double bpm = 0;
    msl::InstrumentGroup instrument = msl::InstrumentGroup::Voice;
    std::string_view device;
};

Arguments parse(int argc, char** argv) {
    if (argc < 3 || std::string_view(argv[1]) != "transcribe") {
        throw std::runtime_error("Expected transcribe AUDIO");
    }
    std::map<std::string_view, std::string_view> options;
    for (int i = 3; i < argc; i += 2) {
        const std::string_view name = argv[i];
        if (name != "--bpm" && name != "--instrument" && name != "--output"
            && name != "--model" && name != "--device") {
            throw std::runtime_error("Unknown option: " + std::string(name));
        }
        if (i + 1 >= argc || std::string_view(argv[i + 1]).starts_with("--")
            || std::string_view(argv[i + 1]).empty()) {
            throw std::runtime_error("Missing value for " + std::string(name));
        }
        if (!options.emplace(name, argv[i + 1]).second) {
            throw std::runtime_error("Duplicate option: " + std::string(name));
        }
    }
    for (const auto name : {"--bpm", "--instrument", "--output"}) {
        if (!options.contains(name)) {
            throw std::runtime_error("Required option: " + std::string(name));
        }
    }

    Arguments args;
    args.input = argv[2];
    args.output = options.at("--output");
    if (args.output.extension() != ".mid") {
        throw std::runtime_error("--output must end in .mid");
    }
    const auto bpm = options.at("--bpm");
    char* end = nullptr;
    args.bpm = std::strtod(bpm.data(), &end);
    if (end != bpm.data() + bpm.size()
        || !std::isfinite(args.bpm) || args.bpm < 20 || args.bpm > 300) {
        throw std::runtime_error("--bpm must be between 20 and 300");
    }

    const auto groups = msl::allInstrumentGroups();
    const auto instrument = std::ranges::find(groups, options.at("--instrument"), msl::instrumentName);
    if (instrument == groups.end()) {
        throw std::runtime_error("Unknown instrument. Run neuralnote instruments to list supported names");
    }
    args.instrument = *instrument;
    args.device = options.contains("--device") ? options.at("--device") : "auto";
    if (args.device != "auto" && args.device != "metal" && args.device != "cpu") {
        throw std::runtime_error("--device must be auto, metal or cpu");
    }
    if (options.contains("--model")) {
        args.model = options.at("--model");
    } else if (const char* home = std::getenv("HOME"); home && *home) {
        args.model = fs::path(home) / "Library/NeuralNote/models/muscriptor-medium-f16.gguf";
    }
    return args;
}

int transcribe(int argc, char** argv) {
    auto stage = Exit::argument;
    try {
        auto args = parse(argc, argv);
        stage = Exit::output;
        args.output = fs::absolute(args.output);
        if (!fs::is_directory(args.output.parent_path()) || fs::exists(fs::symlink_status(args.output))) {
            throw std::runtime_error("Output must be a new file in an existing directory: " + args.output.string());
        }

        stage = Exit::input;
        const auto audio = readAudio(args.input, cancelled);
        stage = Exit::model;
        if (args.model.empty() || !fs::is_regular_file(args.model)) {
            throw std::runtime_error(args.model.empty() ? "Pass --model with the path to a local GGUF file"
                : "Model file not found: " + args.model.string());
        }

        msl::setLogCallback([](msl::LogLevel, std::string_view line) { std::cerr << line; });
        msl::LoadOptions load;
        load.should_cancel = cancelled;
        if (args.device != "auto") {
            stage = Exit::inference;
            const auto devices = msl::availableDevices();
            const auto backend = args.device == "metal" ? "Metal" : "CPU";
            const auto device = std::ranges::find(devices, backend, &msl::Device::backend);
            if (device == devices.end()) {
                throw std::runtime_error(std::string(backend) + " backend is unavailable");
            }
            load.device = std::distance(devices.begin(), device);
        }
        stage = Exit::model;
        auto engine = msl::Transcriber::load(args.model, load);
        if (!engine) {
            if (engine.error() == msl::Error::DeviceUnavailable || engine.error() == msl::Error::UnsupportedCpu) {
                stage = Exit::inference;
            }
            throw std::runtime_error(msl::describe(engine.error()));
        }

        stage = Exit::inference;
        static_assert(modelSampleRate == msl::Transcriber::SAMPLE_RATE);
        auto backend = engine->device().backend;
        std::cerr << "Transcribing " << msl::instrumentName(args.instrument) << " on " << backend << '\n';
        msl::TranscribeOptions options;
        options.instruments = {args.instrument};
        options.should_cancel = cancelled;
        const auto notes = engine->transcribe(audio.samples, options);
        if (!notes) {
            throw std::runtime_error(msl::describe(notes.error()));
        }

        stage = Exit::output;
        const auto count = writeMidi(args.output, *notes, args.instrument, audio.duration, args.bpm, cancelled);
        if (count == 0 && cancelled()) {
            return failure(Exit::cancelled, "Cancelled");
        }
        std::ranges::transform(backend, backend.begin(), [](unsigned char c) {
            return static_cast<char>(std::tolower(c));
        });
        std::cout << json{{"schema_version", 1}, {"status", count ? "ok" : "no_notes"},
            {"midi_path", count ? json(args.output.string()) : json(nullptr)},
            {"instrument", msl::instrumentName(args.instrument)}, {"bpm", args.bpm},
            {"device", backend}, {"note_count", count}}
            .dump(-1, ' ', false, json::error_handler_t::replace) << '\n';
        return 0;
    } catch (const std::exception& error) {
        return cancelled() ? failure(Exit::cancelled, "Cancelled") : failure(stage, error.what());
    }
}
} // namespace

int main(int argc, char** argv) {
    const auto command = argc >= 2 ? std::string_view(argv[1]) : std::string_view{};
    if (argc == 1 || (argc == 2 && command == "--help")
        || (argc == 3 && command == "transcribe" && std::string_view(argv[2]) == "--help")) {
        usage();
        return 0;
    }
    if (argc == 2 && command == "--version") {
        std::cout << "neuralnote " << NEURALNOTE_VERSION << '\n';
        return 0;
    }
    if (argc == 2 && command == "instruments") {
        for (const auto group : msl::allInstrumentGroups()) {
            std::cout << msl::instrumentName(group) << '\n';
        }
        return 0;
    }

    std::signal(SIGINT, interruptHandler);
    return transcribe(argc, argv);
}
