// SPDX-License-Identifier: GPL-3.0-or-later
// Minimal macOS test host for the two CLAP instruments.
#include <clap/clap.h>
#include <algorithm>
#include <cassert>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <string>

static void render(const clap_plugin_t *plugin, int rate, int block)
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
                peak = std::max(peak, std::abs(channel[i]));
            }
    }
    plugin->stop_processing(plugin);
    plugin->deactivate(plugin);
    std::printf("%d Hz, %d frames, peak %g\n", rate, block, peak);
    assert(peak > 1e-5f);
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
    render(plugin, 44100, 512);
    render(plugin, 48000, 128);
    plugin->destroy(plugin);
    entry->deinit();
}
