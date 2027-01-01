"""Generate the macOS processor overlay without modifying the pinned checkout."""
from pathlib import Path
import sys
import json

src, out = map(Path, sys.argv[1:])
out.mkdir(parents=True, exist_ok=True)

def write(name, text):
    path = out / name
    if not path.exists() or path.read_text() != text:
        path.write_text(text)

def replace(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one occurrence of {old}")
    return text.replace(old, new)

source = (src / "PluginProcessor.cpp").read_text()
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

# Append the new parameter after every original ID.
source = replace(source, '    grindAmpParams.setup (*this);', '''    grindAmpParams.setup (*this);
    pluck = addExtParam ("morphPluck", "MORPH Pluck", "PLUCK", "",
                         { 0.f, 100.f, 1.f, 1.f }, 0.f, 0.f);
    vowelPos = addExtParam ("morphVowelPos", "Vowel Pos", "Pos", "", { 0.f, 1.f, 0.f, 1.f }, 0.f, 0.f);
    vowelQ = addExtParam ("morphVowelQ", "Vowel Q", "Q", "", { .5f, 12.f, 0.f, 1.f }, 5.f, 0.f);
    vowelMix = addExtParam ("morphVowelMix", "Vowel Mix", "Mix", "%", { 0.f, 100.f, 0.f, 1.f }, 0.f, 0.f);
    stepGlide = addExtParam ("morphStepGlide", "Step Glide", "Glide", "%", { 0.f, 100.f, 0.f, 1.f }, 0.f, 0.f);''')
source = replace(source, '    modMatrix.addParameter (pp, polyParam,',
                 '    modMatrix.addParameter (pp, polyParam || pp == vowelPos || pp == vowelQ || pp == vowelMix,')
source = replace(source, '    modMatrix.setMonoValue (modSrcMonoStep, modStepLFO.getOutput());',
                 '''    const float glide = modMatrix.getValue (stepGlide) * .01f;
        modMatrix.setMonoValue (modSrcMonoStep, glide <= 0 ? modStepLFO.getOutput() :
            morph::stepCurve (modStepLFO.getCurrentPhase(), n, glide,
                [&] (int i) { return stepLfoParams.level[i]->getProcValue(); }));''')
write('PluginProcessor.cpp', source)

# Generate sibling headers and translation units together so quoted includes
# cannot silently bind to an unmodified voice or processor definition.
for path in src.iterdir():
    if path.suffix not in ('.h', '.cpp') or path.name == 'PluginProcessor.cpp':
        continue
    text = path.read_text()
    if path.name == 'PluginProcessor.h':
        text = replace(text, '    WavetableAudioProcessor();',
                       '    gin::Parameter* pluck = nullptr;\n    WavetableAudioProcessor();')
        text = '#include "Brostep.h"\n' + text
        text = replace(text, '    gin::Parameter* pluck = nullptr;', '''    gin::Parameter* pluck = nullptr;
    gin::Parameter *vowelPos = nullptr, *vowelQ = nullptr, *vowelMix = nullptr, *stepGlide = nullptr;''')
    elif path.name == 'Editor.h':
        text = replace(text, '    FilterBox filter', '    VowelBox vowel { proc };\n    FilterBox filter')
    elif path.name == 'Editor.cpp':
        text = replace(text, '    addAndMakeVisible (filter);',
                       '    addAndMakeVisible (filter);\n    addAndMakeVisible (vowel);')
    elif path.name == 'Panels.h':
        text = replace(text, 'class StepBox :', '#include "BrostepPanels.h"\n\nclass StepBox :')
        text = replace(text, 'auto g = new gin::StepLFOComponent (Cfg::numStepLFOSteps);',
                       '''addControl (new gin::Knob (proc.stepGlide), 2, 1);
        auto g = new GlideDisplay (proc);''')
        marker = 'addControl (new gin::Knob (preset.velocityTracking), 4, 1);'
        text = replace(text, marker, marker + '\n        addControl (new gin::Knob (proc.pluck), 5, 1);')
    elif path.name == 'WavetableVoice.h':
        text = replace(text, '#include "Cfg.h"', '#include "Cfg.h"\n#include "Pluck.h"\n#include "Brostep.h"')
        text = replace(text, '    gin::Filter filter;', '''    morph::VowelFilter vowel;
    StereoPluck pluck;
    float pluckHz = 0;
    gin::Filter filter;''')
    elif path.name == 'WavetableVoice.cpp':
        marker = '    postFilter.addFrom (0, 0, preFilter, 0, 0, numSamples);'
        text = replace(text, marker, '''    vowel.process (preFilter.getWritePointer (0), preFilter.getWritePointer (1),
                   numSamples, float (getSampleRate()), getValue (proc.vowelPos),
                   getValue (proc.vowelQ), getValue (proc.vowelMix) * .01f);

''' + marker)
        text = replace(text, 'proc.modMatrix.setPolyValue (*this, proc.modSrcStep, modStepLFO.getOutput());',
                       '''const float glide = proc.modMatrix.getValue (proc.stepGlide) * .01f;
        proc.modMatrix.setPolyValue (*this, proc.modSrcStep, glide <= 0 ? modStepLFO.getOutput() :
            morph::stepCurve (modStepLFO.getCurrentPhase(), n, glide,
                [&] (int i) { return proc.stepLfoParams.level[i]->getProcValue(); }));''')
        for method in ('noteStarted', 'noteRetriggered'):
            marker = f'void WavetableVoice::{method}()\n{{'
            text = replace(text, marker, marker + '\n    pluck = {};\n    vowel = {};')
        marker = '    for (int i = 0; i < Cfg::numOSCs; i++)'
        pos = text.index(marker, text.index('void WavetableVoice::updateParams'))
        text = text[:pos] + '''    float key = noteSmoother.getCurrentValue() * 127.f;
    if (glideInfo.glissando) key = std::round (key);
    pluckHz = gin::getMidiNoteInHertz (key + float (retuneSemitones + note.totalPitchbendInSemitones));

''' + text[pos:]
        text = replace(text, '    // Run ADSR', '''    const float amount = getValue (proc.pluck);
    const float duration = amount > 0 ? PluckVoice::seconds (amount * .01f) : 0.f;
    const float invRate = 1.f / float (getSampleRate());
    auto* left = postFilter.getWritePointer (0);
    auto* right = postFilter.getWritePointer (1);
    for (int i = 0; i < numSamples; ++i)
        pluck.process (left[i], right[i], duration, pluckHz, invRate);

    // Run ADSR''')
    write(path.name, text)

layout = json.loads((src.parent / 'Resources/layout.json').read_text())
amp = next(c for c in layout['components'] if c['id'] == 'adsr')['components']
next(c for c in amp if c['id'] == 'A')['x'] = '(parW-252)/2'
vel = next(c for c in amp if c['id'] == 'Vel')
amp.insert(amp.index(vel) + 1, dict(vel, id='PLUCK'))
boxes = layout['components']
adsr = next(c for c in boxes if c['id'] == 'adsr')
adsr['w'] = 252
boxes.insert(boxes.index(adsr), dict(id='vowel', x='prevR+1', y='prevY', w=117, h=163, components=[
    dict(id='Pos', x=30, y=23, w=57, h=70),
    dict(id='Q', x=2, y=93, w=56, h=70),
    dict(id='Mix', x=58, y=93, w=56, h=70),
]))
step = next(c for c in boxes if c['id'] == 'step')['components']
next(c for c in step if c['id'] == 'Beat')['x'] = 46
length = next(c for c in step if c['id'] == 'Length')
step.insert(step.index(length) + 1, dict(length, id='Glide'))
write('layout.json', json.dumps(layout, indent=2))
