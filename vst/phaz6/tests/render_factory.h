// Optional offline measurement pass. One isolated synthetic note per recording.
static void renderFactory(DexedAudioProcessor& synth,File folder,bool dry) {
    auto file=folder.getChildFile(dry ? "factory-dry.f32" : "factory-wet.f32");
    FileOutputStream output(file);
    output.setPosition(0);
    output.truncate();
    synth.setRateAndBufferSizeDetails(48000,256);
    for(int bank=0;bank<33;++bank) {
        String name=bank==0 ? String("Dexed_01.syx") : "SynprezFM_"+String(bank).paddedLeft('0',2)+".syx";
        Cartridge cart;
        if(cart.load(synth.dexedCartDir.getChildFile(name))!=0) throw std::runtime_error("missing bank");
        synth.loadCartridge(cart);
        for(int slot=0;slot<32;++slot) {
            synth.setCurrentProgram(slot);
            if(dry) synth.effects.restore({});
            for(int key:{48,72}) {
                synth.prepareToPlay(48000,256);
                AudioBuffer<float> audio(2,256);
                MidiBuffer events;
                for(int block=0;block<288;++block) {
                    audio.clear();
                    events.clear();
                    if(block==0) events.addEvent(MidiMessage::noteOn(1,key,(uint8_t)92),0);
                    if(block==156) events.addEvent(MidiMessage::noteOff(1,key),0);
                    synth.processBlock(audio,events);
                    for(int ch=0;ch<(dry?1:2);++ch) {
                        auto* samples=audio.getReadPointer(ch);
                        if(!std::all_of(samples,samples+256,[](float v){return std::isfinite(v);})
                            || !output.write(samples,256*sizeof(float))) throw std::runtime_error("invalid render");
                    }
                }
                synth.releaseResources();
            }
        }
    }
    output.flush();
    check(file.getSize()==(int64_t)1056*2*288*256*4*(dry?1:2),"1056 factory render pairs");
}
