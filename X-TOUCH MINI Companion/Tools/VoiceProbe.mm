// Isolate vendor code. Batch workers accept only one instrument and format per process.
#import <Cocoa/Cocoa.h>
#include <dlfcn.h>
#include <unistd.h>
#include <string>
#include <clap/clap.h>
#include "public.sdk/source/common/memorystream.h"
#include "public.sdk/source/vst/hosting/hostclasses.h"
#include "pluginterfaces/vst/ivsteditcontroller.h"
#include "pluginterfaces/vst/ivstaudioprocessor.h"
#include "pluginterfaces/vst/ivstmessage.h"

using namespace Steinberg;
using namespace Steinberg::Vst;
using Values = NSMutableDictionary<NSString *, NSString *> *;

struct Instrument {
    const char *name, *bundle, *classID;
};
static const Instrument instruments[] = {
    {"Sylenth1", "VST3/Sylenth1.vst3", "56535473796C3173796C656E74683100"},
    {"Spire", "VST3/Spire.vst3", "2D929CC57005469F9B6744A937E0E8D9"},
    {"Serum 2", "VST3/Serum2.vst3", "56534558667350736572756D20320000"},
    {"ZENOLOGY", "VST3/Roland/ZENOLOGY.vst3", "324755DF8FDF4788B4CE5B70A8037EC4"},
    {"Xpand!2", "VST3/Xpand!2.vst3", "97E9E4584231B468945DA6A5C9A4E249"},
    {"KORG M1", "VST3/M1.vst3", "5653544B4C4D316D3100000000000000"},
    {"VPS Avenger", "VST3/VPS Avenger.vst3", "6B417564564E47435752505241766772"},
    {"Hive", "CLAP/u-he/Hive.clap", "com.u-he.Hive"},
    {"Spire", "CLAP/Spire.clap", "org.reveal-sound.spire"}
};

// Bitwig stores the vendor state as a ZIP member after its own document header.
static NSData *state(NSString *path) {
    NSTask *task = [NSTask new];
    task.executableURL = [NSURL fileURLWithPath:@"/usr/bin/unzip"];
    task.arguments = @[@"-p", path, @"plugin-states/*"];
    NSPipe *pipe = [NSPipe pipe];
    task.standardOutput = pipe;
    if (![task launchAndReturnError:nil]) return nil;
    NSData *bytes = [pipe.fileHandleForReading readDataOfLength:64 * 1024 * 1024];
    if (bytes.length == 64 * 1024 * 1024) { [task terminate]; return nil; }
    [task waitUntilExit];
    // unzip returns warning 1 for the leading Bitwig header.
    return task.terminationStatus <= 1 ? bytes : nil;
}

static uint64_t little64(const uint8_t *p) {
    uint64_t n;
    memcpy(&n, p, sizeof n);
    return CFSwapInt64LittleToHost(n);
}

#include "StoredVoices.h"

static NSData *chunk(NSData *data, const char *kind) {
    const auto *b = (const uint8_t *)data.bytes;
    uint64_t list = little64(b + 40);
    if (list < 48 || list > data.length - 8 || memcmp(b + list, "List", 4)) return nil;
    uint32_t count;
    memcpy(&count, b + list + 4, 4);
    if (CFSwapInt32LittleToHost(count) != (data.length - list - 8) / 20) return nil;
    for (uint64_t i = list + 8; i + 20 <= data.length; i += 20) {
        if (memcmp(b + i, kind, 4)) continue;
        uint64_t offset = little64(b + i + 4), length = little64(b + i + 12);
        if (offset < 48 || offset > list || length > list - offset) return nil;
        return [data subdataWithRange:NSMakeRange(offset, length)];
    }
    return nil;
}

static NSString *text(const String128 s) {
    size_t length = 0;
    while (length < 128 && s[length]) ++length;
    return [[NSString alloc] initWithCharacters:(const unichar *)s length:length];
}

static bool wanted(NSString *name) {
    static NSRegularExpression *filter = [NSRegularExpression regularExpressionWithPattern:
        @"^(Mono( Toggle| Legato)?|Legato|Poly(phony)?|Mode|Voices|Voice Mode|Voice Assign|Key Mode|"
         "Solo SW|Tone Common Level|Legato SW|Porta(mento)?( Time| Mode| SW| Always)?|Glide|"
         "Part [A-D] (On|Voice Mode|Polyphony|Glide)|PITCH[1-8] Porta[.](Mode|Time)|"
         "(Track|Timbre) ?[1-8] (Voice Assign|Key Mode|Mono|Portamento( Time| SW)?))$"
        options:NSRegularExpressionCaseInsensitive error:nil];
    return [filter firstMatchInString:name options:0 range:NSMakeRange(0, name.length)] != nil;
}

struct Handler final : IComponentHandler {
    uint32 addRef() override { return 1; }
    uint32 release() override { return 1; }
    tresult queryInterface(const TUID,void **p) override { *p = nullptr; return kNoInterface; }
    tresult beginEdit(ParamID) override { return kResultOk; }
    tresult endEdit(ParamID) override { return kResultOk; }
    tresult performEdit(ParamID,ParamValue) override { return kResultOk; }
    tresult restartComponent(int32) override { return kResultOk; }
};

static bool batch = false;
static bool vst(void *lib, NSBundle *bundle, NSData *data, Values values) {
    static IComponent *co = nullptr;
    static IEditController *ctl = nullptr;
    // Avenger omits unused PITCH banks from the state. Use a fresh component
    // for every preset, retaining only the library and factory in batch mode.
    bool fresh = batch && [bundle.bundlePath.lastPathComponent isEqualToString:@"VPS Avenger.vst3"];
    bool separate = false;
    IConnectionPoint *a = nullptr, *b = nullptr;
    if (!co) {
        auto entry = (bool(*)(CFBundleRef))dlsym(lib, "bundleEntry");
        auto factory = (IPluginFactory*(*)())dlsym(lib, "GetPluginFactory");
        static IPluginFactory *f = nullptr;
        if (!f) {
            if (!factory || (entry && !entry(CFBundleCreate(NULL, (__bridge CFURLRef)bundle.bundleURL)))) return false;
            f = factory();
        }
        PClassInfo ci{};
        if (!f || f->getClassInfo(0, &ci)) return false;
        static HostApplication host;
        if (f->createInstance(ci.cid, IComponent_iid, (void**)&co) || !co || co->initialize(&host)) return false;
        co->queryInterface(IEditController_iid,(void**)&ctl);
        if (!ctl) {
            separate = true;
            TUID uid;
            if (co->getControllerClassId(uid) || f->createInstance(uid,IEditController_iid,(void**)&ctl)
                || !ctl || ctl->initialize(&host)) return false;
            co->queryInterface(IConnectionPoint_iid,(void**)&a);
            ctl->queryInterface(IConnectionPoint_iid,(void**)&b);
            if (a && b && a != b) { a->connect(b); b->connect(a); }
        }
        MemoryStream initial;
        if (!co->getState(&initial)) {
            initial.seek(0,0,nullptr);
            ctl->setComponentState(&initial);
        }
        static Handler handler;
        ctl->setComponentHandler(&handler);
        IAudioProcessor *ap = nullptr;
        co->queryInterface(IAudioProcessor_iid,(void**)&ap);
        ProcessSetup setup = {kOffline,kSample32,512,44100};
        if (ap) { ap->setupProcessing(setup); ap->release(); }
        co->setActive(true);
        [[NSRunLoop currentRunLoop] runUntilDate:[NSDate dateWithTimeIntervalSinceNow:(fresh ? 0.02 : 0.6)]];
    }
    NSData *component = chunk(data,"Comp"), *controller = chunk(data,"Cont");
    if (!component || (!component.length && !controller.length)) return false;
    if (component.length) {
        MemoryStream in((void*)component.bytes,component.length);
        if (co->setState(&in)) return false;
        in.seek(0,0,nullptr);
        auto status = ctl->setComponentState(&in);
        if (status && status != kNotImplemented) return false;
    }
    if (controller.length) {
        MemoryStream in((void*)controller.bytes,controller.length);
        if (ctl->setState(&in)) return false;
    }
    [[NSRunLoop currentRunLoop] runUntilDate:[NSDate dateWithTimeIntervalSinceNow:(batch ? 0.003 : 0.15)]];
    for (int i = 0; i < ctl->getParameterCount(); ++i) {
        ParameterInfo p{};
        if (ctl->getParameterInfo(i,p)) continue;
        NSString *name = text(p.title);
        if (!wanted(name)) continue;
        String128 label{};
        if (!ctl->getParamStringByValue(p.id,ctl->getParamNormalized(p.id),label))
            values[name] = text(label);
    }
    if (fresh) {
        co->setActive(false);
        ctl->setComponentHandler(nullptr);
        if (a && b && a != b) { a->disconnect(b); b->disconnect(a); }
        if (a) a->release();
        if (b) b->release();
        if (separate) ctl->terminate();
        ctl->release();
        co->terminate();
        co->release();
        ctl = nullptr;
        co = nullptr;
    }
    return true;
}

static bool clapState(void *lib, NSString *path, const char *id, NSData *data, Values values) {
    static const clap_plugin_t *p = nullptr;
    if (!p) {
        auto e = (const clap_plugin_entry_t*)dlsym(lib,"clap_entry");
        if (!e || !e->init(path.fileSystemRepresentation)) return false;
        auto f = (const clap_plugin_factory_t*)e->get_factory(CLAP_PLUGIN_FACTORY_ID);
        auto noop = [](const clap_host_t*){};
        static clap_host_t host = {CLAP_VERSION,nullptr,"VoiceProbe","Local","https://localhost","1",
            [](const clap_host_t*,const char*)->const void* { return nullptr; },noop,noop,noop};
        p = f ? f->create_plugin(f,&host,id) : nullptr;
        if (!p || !p->init(p)) return false;
    }
    auto s = (const clap_plugin_state_t*)p->get_extension(p,CLAP_EXT_STATE);
    auto a = (const clap_plugin_params_t*)p->get_extension(p,CLAP_EXT_PARAMS);
    struct Input { const uint8_t *bytes; size_t left; };
    Input input{(const uint8_t*)data.bytes,data.length};
    clap_istream_t in{&input,[](const clap_istream_t *stream,void *dest,uint64_t size)->int64_t {
        auto &buf = *(Input*)stream->ctx;
        size_t n = std::min<size_t>(size,buf.left);
        memcpy(dest,buf.bytes,n);
        buf.left -= n;
        buf.bytes += n;
        return n;
    }};
    if (!s || !a || !s->load(p,&in)) return false;
    for (uint32_t i=0; i<a->count(p); ++i) {
        clap_param_info_t x{};
        if (!a->get_info(p,i,&x) || (strcmp(x.module,"VCC") && strcmp(x.module,"Common"))) continue;
        NSString *name = @(x.name);
        double v;
        char out[256]{};
        if (wanted(name) && a->get_value(p,x.id,&v) && a->value_to_text(p,x.id,v,out,sizeof out))
            values[name] = @(out);
    }
    return true;
}

static int inspect(const char *plugin, NSData *data, int output) {
    if (data.length < 48) return 3;
    const auto *bytes = (const uint8_t*)data.bytes;
    bool isClap = !memcmp(bytes,"clap",4);
    if (!isClap && memcmp(bytes,"VST3",4)) return 4;
    static const Instrument *active = nullptr;
    static void *lib = nullptr;
    for (auto &instrument : instruments) {
        if (strcmp(instrument.name,plugin)) continue;
        size_t n = strlen(instrument.classID);
        if (isClap != (strncmp(instrument.bundle,"CLAP/",5)==0)
            || memcmp(bytes+8,instrument.classID,n)) continue;
        if (isClap && (bytes[4] || bytes[5] || bytes[6] || bytes[7] != n)) return 5;
        if (active && active != &instrument) return 10;
        active = &instrument;
        Values values = [NSMutableDictionary dictionary];
        if (!strcmp(plugin,"ZENOLOGY")) zenCore(chunk(data,"Comp"),values);
        if (!strcmp(plugin,"KORG M1")) m1Assignment(chunk(data,"Comp"),values);
        if (!values.count) {
            NSString *path = [@"/Library/Audio/Plug-Ins" stringByAppendingPathComponent:@(instrument.bundle)];
            NSBundle *bundle = [NSBundle bundleWithPath:path];
            if (!lib) {
                [NSApplication sharedApplication];
                [NSApp setActivationPolicy:NSApplicationActivationPolicyProhibited];
                [NSApp finishLaunching];
                if (!bundle.executablePath) return 6;
                lib = dlopen(bundle.executablePath.fileSystemRepresentation,RTLD_NOW|RTLD_LOCAL);
                if (!lib) return 7;
            }
            bool ok = isClap
                ? clapState(lib,path,instrument.classID,[data subdataWithRange:NSMakeRange(8+n,data.length-8-n)],values)
                : vst(lib,bundle,data,values);
            if (!ok) return 8;
            if (!strcmp(plugin,"Serum 2")) serumLimit(chunk(data,"Comp"),values);
        }
        NSData *json = [NSJSONSerialization dataWithJSONObject:values options:0 error:nil];
        if (!json || write(output,json.bytes,json.length) != (ssize_t)json.length) return 9;
        return write(output,"\n",1) == 1 ? 0 : 9;
    }
    return 10;
}

int main(int argc, char **argv) {
    if (argc != 3) return 2;
    batch = !strcmp(argv[2],"--batch");
    if (!batch && argv[2][0] != '/') return 2;
    int output = dup(STDOUT_FILENO);
    freopen("/dev/null","w",stdout);
    do {
        @autoreleasepool {
            alarm(30);
            NSData *data;
            if (batch) {
                uint32_t size;
                if (fread(&size,4,1,stdin) != 1) _exit(0);
                size = CFSwapInt32LittleToHost(size);
                if (!size || size > 64*1024*1024) _exit(3);
                NSMutableData *buffer = [NSMutableData dataWithLength:size];
                if (fread(buffer.mutableBytes,1,size,stdin) != size) _exit(3);
                data = buffer;
            } else data = state(@(argv[2]));
            int status = inspect(argv[1],data,output);
            if (status || !batch) _exit(status);
        }
    } while (batch);
}
