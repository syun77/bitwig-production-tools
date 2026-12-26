// Some instruments expose these parameters only in the saved component.
#include <zlib.h>
#include <vector>
#include <cmath>

static void m1Assignment(NSData *component, Values values) {
    // KORG Collection M1 2.4.1. The Program record includes a longer name and
    // an extra byte before oscillator mode. ASSIGN bit 0 follows oscillator mode.
    const auto *bytes = (const uint8_t*)component.bytes;
    if (component.length <= 32 || memcmp(bytes,"m1a ",4) || memcmp(bytes+16,"KLM1",4)
        || memcmp(bytes+20,"\x02\x04\x01\x00",4)) return;
    uLongf size = 3507036;
    std::vector<uint8_t> state(size);
    if (uncompress(state.data(),&size,bytes+32,component.length-32) != Z_OK
        || size != state.size()) return;
    auto read = [&](size_t offset, NSString *name) {
        if (state[offset+13] > 2 || !state[offset] || !memcmp(&state[offset],"------------",12)) return;
        values[name] = state[offset+14] & 1 ? @"Mono" : @"Poly";
    };
    if (state[3506977] == 2) {
        read(3503270,@"Voice Assign");
    } else if (state[3506977] == 0) {
        for (unsigned i = 0; i < 8; ++i)
            read(3472960 + 206 + i*1869, [NSString stringWithFormat:@"Timbre %u Voice Assign",i+1]);
    }
}

static void serumLimit(NSData *component, Values values) {
    // XferJson stores explicitly set plainParams in a zstd-compressed CBOR map.
    // Absence of the key does not establish the default voice count.
    const auto *b = (const uint8_t*)component.bytes;
    if (component.length < 25 || memcmp(b,"XferJson\0",9)) return;
    uint64_t header = little64(b+9);
    if (header > component.length-25) return;
    size_t start = 17 + header;
    uint32_t length;
    memcpy(&length,b+start,4);
    length = CFSwapInt32LittleToHost(length);
    if (length == 0 || length > 64*1024*1024) return;
    static void *lib = dlopen("/opt/homebrew/lib/libzstd.dylib",RTLD_LOCAL|RTLD_NOW);
    if (!lib) return;
    auto decompress = (size_t(*)(void*,size_t,const void*,size_t))dlsym(lib,"ZSTD_decompress");
    if (!decompress) return;
    NSMutableData *decoded = [NSMutableData dataWithLength:length];
    if (decompress(decoded.mutableBytes,length,b+start+8,component.length-start-8) != length) return;
    NSData *key = [@"okParamPolyCount" dataUsingEncoding:NSASCIIStringEncoding];
    NSRange all = NSMakeRange(0,length);
    NSRange match = [decoded rangeOfData:key options:0 range:all];
    if (match.location == NSNotFound ||
        [decoded rangeOfData:key options:NSDataSearchBackwards range:all].location != match.location) return;
    size_t pos = NSMaxRange(match);
    auto *data = (const uint8_t*)decoded.bytes;
    double number;
    if (pos+5 <= length && data[pos] == 0xfa) {
        CFSwappedFloat32 x;
        memcpy(&x,data+pos+1,4);
        number = CFConvertFloat32SwappedToHost(x);
    } else if (pos+9 <= length && data[pos] == 0xfb) {
        CFSwappedFloat64 x;
        memcpy(&x,data+pos+1,8);
        number = CFConvertFloat64SwappedToHost(x);
    } else return;
    if (number >= 1 && number <= 256 && std::floor(number) == number)
        values[@"Polyphony"] = [NSString stringWithFormat:@"%d",(int)number];
}

static void zenCore(NSData *component, Values values) {
    // ZENOLOGY 2.0.9 PRST tones store the active ZEN-Core bank separately
    // from the zero-filled model expansion controls exposed to automation.
    if (component.length != 163228) return;
    auto word = [&](size_t offset) {
        uint32_t n;
        memcpy(&n,(const uint8_t*)component.bytes+offset,4);
        return CFSwapInt32BigToHost(n);
    };
    if (word(0) != 163224) return;
    constexpr size_t base = 2060;
    for (unsigned i=0; i<20; ++i)
        if (word(base+8*i) != 40000+4*i) return;
    auto value = [&](unsigned i) { return word(base+8*i+4); };
    if (!value(2) || value(10)>1 || value(13)>1 || value(17)>1023) return;
    [values removeAllObjects];
    values[@"Mono/Poly"] = value(10) ? @"Poly" : @"Mono";
    values[@"Portamento SW"] = value(13) ? @"On" : @"Off";
    values[@"Portamento Time"] = [@(value(17)) stringValue];
}
