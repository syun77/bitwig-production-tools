// SPDX-License-Identifier: GPL-3.0-or-later
// Minimal macOS test host for CLAP instruments.
#include <clap/clap.h>
#include <algorithm>
#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <string>
#include <fstream>
#include <vector>

static double render(const clap_plugin_t *plugin, int rate, int block)
{
    assert(plugin->activate(plugin, rate, block, block));
    assert(plugin->start_processing(plugin));
    clap_event_midi_t note{{sizeof(note), 0, CLAP_CORE_EVENT_SPACE_ID, CLAP_EVENT_MIDI, 0},
                           0, {0x90, 60, 100}};
    clap_input_events_t input{
        nullptr, [](const clap_input_events_t *in) { return in->ctx ? 1u : 0u; },
        [](const clap_input_events_t *in, uint32_t) {
            return static_cast<const clap_event_header_t *>(in->ctx);
        }};
    clap_output_events_t output{
        nullptr, [](const clap_output_events_t *, const clap_event_header_t *) { return true; }};
    float left[512]{}, right[512]{};
    float *channels[]{left, right};
    clap_audio_buffer_t buffer{channels, nullptr, 2, 0, 0};
    clap_process_t process{0, static_cast<uint32_t>(block), nullptr, nullptr, &buffer, 0, 1, &input, &output};
    float peak = 0;
    double held = 0;
    for (int frame = 0; frame < rate; frame += block)
    {
        if (frame == 0 || frame == rate / 3 / block * block)
        {
            note.data[0] = frame == 0 ? 0x90 : 0x80;
            input.ctx = &note.header;
        }
        process.steady_time = frame;
        assert(plugin->process(plugin, &process) != CLAP_PROCESS_ERROR);
        input.ctx = nullptr;
        for (auto channel : channels)
            for (int i = 0; i < block; ++i)
            {
                assert(std::isfinite(channel[i]));
                if (frame+i >= rate/4 && frame+i < rate*3/10)
                    held += double(channel[i]) * channel[i];
                peak = std::max(peak, std::abs(channel[i]));
            }
    }
    plugin->stop_processing(plugin);
    plugin->deactivate(plugin);
    std::printf("%d Hz, %d frames, peak %g\n", rate, block, peak);
    assert(peak > 1e-5f);
    return held;
}

static void checkPluck(const clap_plugin_t *plugin, const clap_plugin_params_t *params, const char *label)
{
    clap_param_info_t info{};
    int found = 0;
    for (uint32_t i = 0; i < params->count(plugin); ++i) {
        clap_param_info_t item{};
        assert(params->get_info(plugin, i, &item));
        if (!std::strcmp(label, item.name)) { info = item; ++found; }
    }
    assert(found == 1 && info.default_value == 0 && info.min_value == 0 && info.max_value == 1);
    auto read = [&] {
        double x;
        assert(params->get_value(plugin, info.id, &x));
        return x;
    };
    auto set = [&](double x) {
        clap_event_param_value_t event{{sizeof(event),0,CLAP_CORE_EVENT_SPACE_ID,CLAP_EVENT_PARAM_VALUE,0},
                                       info.id,info.cookie,-1,-1,-1,-1,x};
        clap_input_events_t in{&event.header, [](const clap_input_events_t*) { return 1u; },
            [](const clap_input_events_t *list, uint32_t) { return static_cast<const clap_event_header_t*>(list->ctx); }};
        clap_output_events_t out{nullptr, [](const clap_output_events_t*,const clap_event_header_t*) { return true; }};
        params->flush(plugin, &in, &out);
        assert(std::abs(read()-x) < 1e-6);
    };
    const auto state = static_cast<const clap_plugin_state_t*>(plugin->get_extension(plugin, CLAP_EXT_STATE));
    struct Stream { std::vector<uint8_t> bytes; size_t offset = 0; } stream;
    clap_ostream_t sink{&stream, [](const clap_ostream_t *s, const void *data, uint64_t n) -> int64_t {
        auto& bytes = static_cast<Stream*>(s->ctx)->bytes;
        auto p = static_cast<const uint8_t*>(data);
        bytes.insert(bytes.end(), p, p+n);
        return n;
    }};
    clap_istream_t src{&stream, [](const clap_istream_t *s, void *data, uint64_t n) -> int64_t {
        auto& b = *static_cast<Stream*>(s->ctx);
        size_t len = std::min<size_t>(n, b.bytes.size()-b.offset);
        std::memcpy(data, b.bytes.data()+b.offset, len);
        b.offset += len;
        return len;
    }};
    set(.8);
    assert(state && state->save(plugin, &sink) && !stream.bytes.empty());
    set(.2);
    assert(state->load(plugin, &src) && std::abs(read()-.8) < 1e-6);
    const double longTail = render(plugin, 48000, 128);
    set(.2);
    const double shortTail = render(plugin, 48000, 128);
    std::printf("%s: held energy at 20 = %g, 80 = %g\n", label, shortTail, longTail);
    assert(longTail > 0 && shortTail < longTail * .5);
    set(0);
}

// Optional contract check against one normalized parameter label per line.
static void checkControls(const clap_plugin_t *plugin, const clap_plugin_params_t *params, const char *file)
{
    std::ifstream labels(file);
    assert(labels);
    std::string label;
    unsigned checked = 0;
    while (std::getline(labels, label))
    {
        clap_param_info_t match{};
        unsigned found = 0;
        for (uint32_t i = 0; i < params->count(plugin); ++i)
        {
            clap_param_info_t info{};
            assert(params->get_info(plugin, i, &info));
            if (label == info.name) { match = info; ++found; }
        }
        if (found != 1) std::fprintf(stderr, "Expected one control named %s\n", label.c_str());
        assert(found == 1 && match.min_value == 0 && match.max_value == 1);
        double before;
        assert(params->get_value(plugin, match.id, &before));
        clap_event_param_value_t event{{sizeof(event), 0, CLAP_CORE_EVENT_SPACE_ID, CLAP_EVENT_PARAM_VALUE, 0},
                                        match.id, match.cookie, -1, -1, -1, -1, 0};
        clap_input_events_t in{&event.header, [](const clap_input_events_t *) { return 1u; },
            [](const clap_input_events_t *list, uint32_t) { return static_cast<const clap_event_header_t *>(list->ctx); }};
        clap_output_events_t out{nullptr, [](const clap_output_events_t *, const clap_event_header_t *) { return true; }};
        for (double value : {before < 0.5 ? 0.67 : 0.33, before})
        {
            event.value = value;
            params->flush(plugin, &in, &out);
            double actual;
            assert(params->get_value(plugin, match.id, &actual));
            assert(std::abs(actual - value) <= 1e-6);
        }
        ++checked;
    }
    assert(checked && labels.eof());
    std::printf("%u controls changed and restored\n", checked);
}

int main(int argc, char **argv)
{
    assert(argc == 4);
    auto path = std::string(argv[1]) + "/Contents/MacOS/" + argv[2];
    auto library = dlopen(path.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!library)
    {
        std::puts(dlerror());
        return 1;
    }
    auto entry = static_cast<const clap_plugin_entry_t *>(dlsym(library, "clap_entry"));
    assert(entry && entry->init(argv[1]));
    auto factory = static_cast<const clap_plugin_factory_t *>(entry->get_factory(CLAP_PLUGIN_FACTORY_ID));
    assert(factory && factory->get_plugin_count(factory) == 1);
    auto desc = factory->get_plugin_descriptor(factory, 0);
    assert(desc && !std::strcmp(desc->name, argv[2]) && !std::strcmp(desc->id, argv[3]));
    auto noop = [](const clap_host_t *) {};
    clap_host_t host{CLAP_VERSION, nullptr, "CLAP test", "Local", "https://localhost", "1",
                     [](const clap_host_t *, const char *) -> const void * { return nullptr; },
                     noop, noop, noop};
    auto plugin = factory->create_plugin(factory, &host, desc->id);
    assert(plugin && plugin->init(plugin));
    auto params = static_cast<const clap_plugin_params_t *>(plugin->get_extension(plugin, CLAP_EXT_PARAMS));
    assert(params && params->count(plugin) > 0);
    std::printf("%s, %u parameters\n", desc->id, params->count(plugin));
    if (std::getenv("CLAP_LIST_PARAMS"))
        for (uint32_t i = 0; i < params->count(plugin); ++i)
        {
            clap_param_info_t info{};
            assert(params->get_info(plugin, i, &info));
            std::printf("param: %s\n", info.name);
        }
    if (auto labels = std::getenv("CLAP_CHECK_CONTROLS")) checkControls(plugin, params, labels);
    render(plugin, 44100, 512);
    render(plugin, 48000, 128);
    if (auto label = std::getenv("CLAP_PLUCK")) checkPluck(plugin, params, label);
    plugin->destroy(plugin);
    entry->deinit();
}
