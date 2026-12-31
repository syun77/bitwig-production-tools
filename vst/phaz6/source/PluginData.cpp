/**
 *
 * Copyright (c) 2014-2025 Pascal Gauthier.
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301  USA
 *
 */

#include <time.h>

#include "PluginData.h"
#include "debugger/Logger.h"
#include "PluginProcessor.h"

#include <fstream>

void DexedAudioProcessor::loadCartridge(Cartridge &sysex) {
    currentCart = sysex;
    currentCart.getProgramNames(programNames);
    programChanged.set(true);
}

// void DexedAudioProcessor::packOpSwitch() {
//     char value = (controllers.opSwitch[5] == '1') << 5;
//     value += (controllers.opSwitch[4] == '1') << 4;
//     value += (controllers.opSwitch[3] == '1') << 3;
//     value += (controllers.opSwitch[2] == '1') << 2;
//     value += (controllers.opSwitch[1] == '1') << 1;
//     value += (controllers.opSwitch[0] == '1');
//     //data[155] = value;
// }
//
// void DexedAudioProcessor::unpackOpSwitch(char packOpValue) {
//     controllers.opSwitch[5] = ((packOpValue >> 5) &1) + 48;
//     controllers.opSwitch[4] = ((packOpValue >> 4) &1) + 48;
//     controllers.opSwitch[3] = ((packOpValue >> 3) &1) + 48;
//     controllers.opSwitch[2] = ((packOpValue >> 2) &1) + 48;
//     controllers.opSwitch[1] = ((packOpValue >> 1) &1) + 48;
//     controllers.opSwitch[0] = (packOpValue &1) + 48;
// }

int DexedAudioProcessor::updateProgramFromSysex(const uint8_t *rawdata) {
    applyProgram(Program(rawdata));
    if (sysexChecksum(rawdata, 155) != rawdata[155]) // rawdata[155] is a checksum in a sysex dump
        return 1; // just return 1 if the checksum doesn't match, might be normal if it is loaded from a cartridge
    return 0;
}

void DexedAudioProcessor::setupStartupCart() {
    File startup = dexedCartDir.getChildFile("Dexed_01.syx");

    if ( currentCart.load(startup) != -1 ) {
        loadCartridge(currentCart);
        return;
    }
    
    // The user deleted the file :/, load from the builtin zip file.
    MemoryInputStream *mis = new MemoryInputStream(BinaryData::builtin_pgm_zip, BinaryData::builtin_pgm_zipSize, false);
    ZipFile *builtin_pgm = new ZipFile(mis, true);
    InputStream *is = builtin_pgm->createStreamForEntry(builtin_pgm->getIndexOfFileName(("Dexed_01.syx")));
    Cartridge init;
    
    if ( init.load(*is) != -1 ) {
        loadCartridge(init);
    }

    delete is;
    delete builtin_pgm;
}

void DexedAudioProcessor::resetToInitVoice() {
    effects.recall({FactoryEffects::neutral});
    applyProgram(Program::initialProgram());
}

void DexedAudioProcessor::copyToClipboard(int srcOp) {
    DexedClipboard clipboard(activeProgram.getParameters(srcOp *21), 21);
    clipboard.write(String("Program: '") + getProgramName(getCurrentProgram()) + "' operator: " + String(6-srcOp));
}

static void setParam(DexedApvts &apvts, const String &id, float value) {
    if ( auto *p = apvts.getParameter(id) ) {
        p->beginChangeGesture();
        p->setValueNotifyingHost(p->convertTo0to1(value));
        p->endChangeGesture();
    }
}

void DexedAudioProcessor::pasteOpFromClipboard(int destOp) {
    DexedClipboard clipboard;
    if ( !clipboard.isOperatorData() )
        return;

    pasteEnvFromClipboard(destOp);

    const uint8_t *d = clipboard.getRawData();
    String op = "op" + String(6 - destOp);
    static const char *names[] = { "breakpoint", "lScaleDepth", "rScaleDepth", "lKeyScale", "rKeyScale",
        "rateScaling", "ampModeSens", "keyVelocity", "outputLevel", "mode", "frequencyCoarse",
        "frequencyFine", "detune" };

    for (int k = 0; k < 13; k++)
        setParam(parameters, op + names[k], d[8+k] - (k == 12 ? 7 : 0)); // detune display offset is 7
}

void DexedAudioProcessor::pasteEnvFromClipboard(int destOp) {
    DexedClipboard clipboard;
    if ( !clipboard.isOperatorData() )
        return;

    const uint8_t *d = clipboard.getRawData();
    String op = "op" + String(6 - destOp);

    for (int j = 0; j < 4; j++) {
        setParam(parameters, op + "egRate" + String(j+1), d[j]);
        setParam(parameters, op + "egLevel" + String(j+1), d[4+j]);
    }
}

void DexedAudioProcessor::sendCurrentSysexProgram() {
    if ( sysexComm.isOutputActive() ) {
        sysexComm.send(activeProgram.toMidiMessage(sysexComm.getChl()));
    }
}

void DexedAudioProcessor::sendCurrentSysexCartridge() {
    uint8_t raw[4104];

    currentCart.saveVoice(raw);
    raw[2] = raw[2] | sysexComm.getChl();
    if ( sysexComm.isOutputActive() ) {
        sysexComm.send(MidiMessage(raw, 4104));
    }
}

void DexedAudioProcessor::sendSysexCartridge(File cart) {
    if ( ! sysexComm.isOutputActive() )
        return;
    
    std::unique_ptr<juce::FileInputStream> fis = cart.createInputStream();
    if ( fis == NULL ) {
        String f = cart.getFullPathName();
        AlertWindow::showMessageBoxAsync (AlertWindow::WarningIcon,
                                          "Error",
                                          "Unable to open: " + f);
    }
    
    uint8 syx_data[65535];
    int sz = fis->read(syx_data, 65535);
    
    if (syx_data[0] != 0xF0) {
        String f = cart.getFullPathName();
        AlertWindow::showMessageBoxAsync (AlertWindow::WarningIcon,
                                          "Error",
                                          "File: " + f + " doesn't seems to contain any sysex data");
        return;
    }
    sysexComm.send(MidiMessage(syx_data, sz));
}

File DexedAudioProcessor::dexedAppDir;
File DexedAudioProcessor::dexedCartDir;

void DexedAudioProcessor::resolvAppDir() {
    #if JUCE_MAC || JUCE_IOS
        File parent = File::getSpecialLocation(File::currentExecutableFile).getParentDirectory().getParentDirectory().getParentDirectory().getSiblingFile("PHAZ6");
    
        if ( parent.isDirectory() ) {
            dexedAppDir = parent;
        } else {
            dexedAppDir = File("~/Library/Application Support/PHAZ6 Audio/PHAZ6");
        }
    #elif JUCE_WINDOWS
        if ( File::getSpecialLocation(File::currentExecutableFile).getSiblingFile("PHAZ6").isDirectory() ) {
            dexedAppDir = File::getSpecialLocation(File::currentExecutableFile).getSiblingFile("PHAZ6");
        } else {
            dexedAppDir = File::getSpecialLocation(File::userApplicationDataDirectory).getChildFile("PHAZ6 Audio").getChildFile("PHAZ6");
        }
    #else
        if ( File::getSpecialLocation(File::currentExecutableFile).getSiblingFile("PHAZ6").isDirectory() ) {
            dexedAppDir = File::getSpecialLocation(File::currentExecutableFile).getSiblingFile("PHAZ6");
        } else {
            char *xdgHome = getenv("XDG_DATA_HOME");
            if ( xdgHome == nullptr ) {
                dexedAppDir = File("~/.local/share").getChildFile("PHAZ6 Audio").getChildFile("PHAZ6");
            } else {
                dexedAppDir = File(xdgHome).getChildFile("PHAZ6 Audio").getChildFile("PHAZ6");
            }
        }
    #endif
    
    if ( ! dexedAppDir.exists() ) {
        dexedAppDir.createDirectory();
    }
    
    dexedCartDir = dexedAppDir.getChildFile("Cartridges");

    if ( ! dexedCartDir.exists() ) {
        // Initial setup, we unzip the built-in cartridges
        dexedCartDir.createDirectory();
        File synprezFmDir = dexedCartDir.getChildFile("SynprezFM");
        synprezFmDir.createDirectory();
        
        MemoryInputStream *mis = new MemoryInputStream(BinaryData::builtin_pgm_zip, BinaryData::builtin_pgm_zipSize, false);
        ZipFile *builtin_pgm = new ZipFile(mis, true);
        
        for(int i=0;i<builtin_pgm->getNumEntries();i++) {
            if ( builtin_pgm->getEntry(i)->filename == "Dexed_01.syx" ) {
                builtin_pgm->uncompressEntry(i, dexedCartDir);
            } else {
                builtin_pgm->uncompressEntry(i, synprezFmDir);
            }
        }
        delete builtin_pgm;
    }
}

// The MCP catalog and the plug-in read the same embedded zip. Never load a
// same-named user cartridge in place of an immutable factory voice.
void DexedAudioProcessor::serviceFactoryRequest() {
    const int request = factoryRequest->get();
    // VST3 can deliver the same change on the controller and audio paths.
    // Keep it nonzero across the host round trip so it cannot be re-armed
    // while the resulting voice parameter changes are still being delivered.
    if (request != pendingFactoryRequest) {
        pendingFactoryRequest = request;
        factoryTicks = 0;
    }
    if (!request) return;
    if (++factoryTicks == 4) applyFactoryRequest(request);
    if (factoryTicks < 9) return;
    pendingFactoryRequest = factoryTicks = 0;
    factoryRequest->beginChangeGesture();
    factoryRequest->setValueNotifyingHost(0.0f);
    factoryRequest->endChangeGesture();
}

void DexedAudioProcessor::applyFactoryRequest(int request) {
    if (request == 1057) {
        // Keep the snapshot until the next selection. Re-delivery of a restore
        // must restore the same bank, not consume an empty history slot.
        if (const auto& saved = previousFactoryVoice) {
            loadCartridge(saved->bank);
            activeFileCartridge = saved->file;
            currentProgram = saved->slot;
            applyProgram(saved->voice);
            macros.restore(saved->macros);
            effects.recall(saved->fx);
        }
    } else {
        const int bank = (request - 1) / 32;
        const String filename = bank == 0 ? String("Dexed_01.syx")
            : "SynprezFM_" + String(bank).paddedLeft('0', 2) + ".syx";
        MemoryInputStream input(BinaryData::builtin_pgm_zip, BinaryData::builtin_pgm_zipSize, false);
        ZipFile zip(input);
        const int entry = zip.getIndexOfFileName(filename);
        std::unique_ptr<InputStream> stream(entry >= 0 ? zip.createStreamForEntry(entry) : nullptr);
        Cartridge cart;
        if (stream && cart.load(*stream) == 0) {
            const int slot = (request - 1) % 32;
            const auto requested = cart.unpackProgram(slot);
            const auto* preset=FactoryEffects::lookup(cart.getRawVoice()+128*slot);
            const auto fxState=effects.snapshot();
            const bool unchanged = (!preset || (fxState.levels==preset->levels && fxState.decay==preset->decay)) && previousFactoryVoice && macros.read() == Phaz6Macros::Snapshot{} && currentProgram == slot
                && std::memcmp(currentCart.getRawVoice(), cart.getRawVoice(), 4096) == 0
                && std::memcmp(activeProgram.getRawData(), requested.getRawData(), Program::PROGRAM_SIZE + 1) == 0;
            if (!unchanged)
                previousFactoryVoice = std::make_unique<PreviousVoice>(
                    PreviousVoice{currentCart, activeFileCartridge, activeProgram, currentProgram, macros.read(), fxState});
            loadCartridge(cart);
            activeFileCartridge = File();
            setCurrentProgram((request - 1) % 32);
        }
    }
    updateHostDisplay();
}
