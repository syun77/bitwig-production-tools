// Minimal macOS CLAP host. Run with assertions enabled.
#include <algorithm>
#include <cassert>
#include <clap/clap.h>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <dlfcn.h>
#include <string>
#include <vector>

int main(int argc, char **argv) {
    assert(argc == 2);
    auto h =
        dlopen((std::string(argv[1]) + "/Contents/MacOS/Prism XT").c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!h) {
        puts(dlerror());
        return 1;
    }
    auto e = (const clap_plugin_entry *)dlsym(h, "clap_entry");
    assert(e && e->init(argv[1]));
    auto f = (const clap_plugin_factory *)e->get_factory(CLAP_PLUGIN_FACTORY_ID);
    assert(f && f->get_plugin_count(f) == 1);
    auto d = f->get_plugin_descriptor(f, 0);
    printf("%s %s\n", d->name, d->id);
    assert(!strcmp(d->id, "local.bitwigproductiontools.prismxt") && !strcmp(d->name, "Prism XT"));
    auto noop = [](const clap_host *) {};
    clap_host host{CLAP_VERSION,
                   nullptr,
                   "Check",
                   "Local",
                   "https://localhost",
                   "1",
                   [](const clap_host *, const char *) -> const void * { return nullptr; },
                   noop,
                   noop,
                   noop};
    auto p = f->create_plugin(f, &host, d->id);
    assert(p && p->init(p));
    auto params = (const clap_plugin_params *)p->get_extension(p, CLAP_EXT_PARAMS);
    auto notes = (const clap_plugin_note_ports *)p->get_extension(p, CLAP_EXT_NOTE_PORTS);
    clap_note_port_info_t port{};
    assert(params && notes && notes->get(p, 0, true, &port) &&
           (port.supported_dialects & CLAP_NOTE_DIALECT_MIDI));
    clap_param_info_t output{}, mode{};
    int count = 0;
    for (uint32_t i = 0; i < params->count(p); ++i) {
        clap_param_info_t info{};
        assert(params->get_info(p, i, &info));
        if (!strncmp(info.name, "PX ", 3))
            ++count;
        if (!strcmp(info.name, "PX Easy Output"))
            output = info;
        if (!strcmp(info.name, "PX Engine Prism"))
            mode = info;
    }
    printf("PX params %d\n", count);
    auto read = [&](clap_param_info_t info) {
        double v;
        assert(*info.name && params->get_value(p, info.id, &v));
        return v;
    };
    assert(count == 123 && read(mode) == 1 && std::abs(read(output) - .65) < 1e-5);
    auto state = (const clap_plugin_state *)p->get_extension(p, CLAP_EXT_STATE);
    using Bytes = std::vector<uint8_t>;
    Bytes bytes;
    clap_ostream_t sink{&bytes,
                        [](const clap_ostream_t *s, const void *buf, uint64_t n) -> int64_t {
                            auto &b = *static_cast<Bytes *>(s->ctx);
                            auto src = static_cast<const uint8_t *>(buf);
                            b.insert(b.end(), src, src + n);
                            return n;
                        }};
    assert(state && state->save(p, &sink) && !bytes.empty());
    clap_event_param_value_t change{};
    change.header = {sizeof(change), 0, CLAP_CORE_EVENT_SPACE_ID, CLAP_EVENT_PARAM_VALUE, 0};
    change.param_id = output.id;
    change.cookie = output.cookie;
    change.note_id = change.port_index = change.channel = change.key = -1;
    clap_input_events in{
        &change, [](const clap_input_events *i) { return i->ctx ? 1u : 0u; },
        [](const clap_input_events *i, uint32_t) { return (const clap_event_header *)i->ctx; }};
    clap_output_events out{
        nullptr, [](const clap_output_events *, const clap_event_header *) { return true; }};
    params->flush(p, &in, &out);
    assert(read(output) == 0);
    struct Reader {
        Bytes &b;
        size_t pos = 0;
    } reader{bytes};
    clap_istream_t source{&reader, [](const clap_istream_t *s, void *buf, uint64_t n) -> int64_t {
                              auto &r = *static_cast<Reader *>(s->ctx);
                              auto len = std::min<size_t>(n, r.b.size() - r.pos);
                              memcpy(buf, r.b.data() + r.pos, len);
                              r.pos += len;
                              return len;
                          }};
    assert(state->load(p, &source) && std::abs(read(output) - .65) < 1e-5);
    printf("restored Output %.3f\n", read(output));
    assert(p->activate(p, 48000, 256, 256) && p->start_processing(p));
    clap_event_midi_t midi{
        {sizeof(midi), 0, CLAP_CORE_EVENT_SPACE_ID, CLAP_EVENT_MIDI, 0}, 0, {0x90, 60, 100}};
    float l[256]{}, r[256]{}, *channels[] = {l, r};
    clap_audio_buffer buf{channels, nullptr, 2, 0, 0};
    clap_process proc{0, 256, nullptr, nullptr, &buf, 0, 1, &in, &out};
    auto render = [&](void *event, int blocks) {
        in.ctx = event;
        float peak = 0;
        for (int i = 0; i < blocks; i++) {
            assert(p->process(p, &proc) != CLAP_PROCESS_ERROR);
            peak = 0;
            for (auto c : channels)
                for (int j = 0; j < 256; j++) {
                    assert(std::isfinite(c[j]));
                    peak = fmaxf(peak, fabsf(c[j]));
                }
            in.ctx = nullptr;
            proc.steady_time += 256;
        }
        printf("last peak %f\n", peak);
        return peak;
    };
    assert(render(&midi, 32) > 1e-5);
    change.header.time = 128;
    assert(render(&change, 1) > 1e-5);
    for (auto channel : channels)
        for (int i = 128; i < 256; ++i)
            assert(channel[i] == 0);
    assert(render(nullptr, 1) == 0);
    change.header.time = 0;
    change.value = .65;
    assert(render(&change, 32) > 1e-5);
    midi.data[0] = 0x80;
    assert(render(&midi, 480) < 1e-7);
    p->stop_processing(p);
    p->deactivate(p);
    p->destroy(p);
    e->deinit();
}
