"""Generate the macOS processor overlay without modifying the pinned checkout."""
from pathlib import Path
import sys

source = Path(sys.argv[1]).read_text()
start = source.index('#include <mutex>')
end = source.index('// Builds a conversion function', start)
source = source[:start] + '#include <dlfcn.h>\n\n' + source[end:]
start = source.index('    juce::File userResourceRoot()')
end = source.index('\n}', start)
source = source[:start] + '''    juce::File userResourceRoot()
    {
        return juce::File::getSpecialLocation (juce::File::userHomeDirectory)
            .getChildFile ("Library/Audio/Presets/PHAZ6 Audio/MORPH");
    }

    juce::File systemResourceRoot()
    {
        // Resolve this image, even when the host executable is Bitwig.
        Dl_info image {};
        if (dladdr (reinterpret_cast<const void*> (&systemResourceRoot), &image) && image.dli_fname)
            return juce::File (image.dli_fname).getParentDirectory().getSiblingFile ("Resources");
        return userResourceRoot();
    }''' + source[end:]
start = source.index('    launchCrashReporterOnce();')
end = source.index('mtsClient = MTS_RegisterClient();', start)
source = source[:start] + '    ' + source[end:]
# The reverb also publishes "Decay". Preserve the original IDs for preset loading.
start = source.index('void WavetableAudioProcessor::ADSRParams::setup')
end = source.index('\n}', start)
amp = source[start:end]
for label in ("Attack", "Decay", "Sustain", "Release"):
    amp = amp.replace(f'"{label}"', f'"AMP {label}"')
source = source[:start] + amp + source[end:]
Path(sys.argv[2]).write_text(source)
