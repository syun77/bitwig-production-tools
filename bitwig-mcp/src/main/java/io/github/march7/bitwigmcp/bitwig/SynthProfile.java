package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

/** Role defaults for exposed controls. Values are normalized at the plug-in boundary. */
record SynthProfile(String role, boolean pitch, boolean pan, boolean modulation, boolean fx) {
    static final List<String> ROLES=List.of("init","bass_mono","bass_stereo","lead","chord","pluck","pad","arp");
    static SynthProfile parse(Map<String,Object> args) {
        String role=text(args,"profile");
        require(ROLES.contains(role),"Expected profile in "+ROLES);
        return new SynthProfile(role,flag(args,"reset_pitch",true),flag(args,"reset_pan",true),
            flag(args,"reset_modulation",true),flag(args,"reset_fx",true));
    }
    static SynthPlugin identify(SynthParameters scan) {
        for(var s:SynthPlugin.values()) if(s.identify(scan.pluginId())!=null) return s;
        throw invalid("Expected PHAZ6, DENS8, Prism XT or MORPH");
    }
    boolean mono() { return role.equals("bass_mono"); }
    boolean bass() { return role.startsWith("bass_"); }
    boolean pad() { return role.equals("pad"); }
    boolean shortNote() { return role.equals("pluck") || role.equals("arp"); }
    boolean wide() { return pad() || role.equals("chord") || role.equals("bass_stereo"); }
    double pluck() { return role.equals("arp")?.28:shortNote()?.42:0; }

    Map<String,Double> controls(SynthPlugin synth) {
        var v=new LinkedHashMap<String,Double>();
        switch(synth) {
            case DENS8 -> {
                var d=new LinkedHashMap<String,Double>();
                for(String key:SynthFactory.DENS.labels().keySet()) {
                    if(key.startsWith("PanVoice")) {
                        if(pan) d.put(key,wide() ? (Integer.parseInt(key.substring(8))%2==1 ? .32 : .68) : .5);
                    } else if(Set.of("Tune","Transpose","Osc1Pitch","Osc2Pitch").contains(key)) {
                        if(pitch) d.put(key,.5);
                    } else if(key.startsWith("LFO") || key.startsWith("EnvTo") || key.endsWith("Slop")) {
                        if(modulation) d.put(key,0.);
                    } else if(!key.equals("HQMode")) d.put(key,0.);
                }
                d.putAll(Map.of("Volume",.28,"Polyphony",mono()?0.:15./31,"Osc1SawWave",1.,"Osc1Vol",.92,
                    "Osc2SawWave",1.,"Osc2Vol",role.equals("init")?0.:.62,"Osc2Keytrack",1.,"OscBrightness",1.,
                    "BendUpRange",2./48,"BendDownRange",2./48));
                if(pitch) d.put("Osc2Detune",wide()?.10:mono()?0.:.035);
                else d.remove("Osc2Detune");
                d.put("FilterCutoff",bass()?.34:pad()?.51:shortNote()?.39:.76);
                d.put("FilterResonance",bass()?.1:.045);
                d.put("FilterEnvAmount",shortNote()?.78:bass()?.68:.53);
                d.put("FilterEnvDecay",role.equals("arp")?.11:.17);
                d.put("AmpEnvAttack",pad()?.48:.001);
                d.put("AmpEnvDecay",shortNote()?.18:.23);
                d.put("AmpEnvSustain",shortNote()?0.:bass()?.43:.82);
                d.put("AmpEnvRelease",pad()?.54:shortNote()||bass()?.063:.22);
                d.forEach((key,x)->v.put(SynthFactory.DENS.labels().get(key),x));
                if(modulation) for(var m:BitwigDens8.MACROS) v.put(m.label(),0.);
                if(fx) v.put(BitwigDens8.EDGE.label(),0.);
            }
            case PRISM -> {
                PrismSession.CONTROLS.forEach((key,c)->{
                    if(!pitch && (key.endsWith("Octave") || key.contains("Detune") || key.endsWith("Pitch"))) return;
                    if(!pan && (key.endsWith("Pan") || key.contains("Width") || key.endsWith("Spread"))) return;
                    if(!modulation && key.contains("Motion")) return;
                    if(!fx && key.startsWith("PX FX ")) return;
                    v.put(key,c.factory()[0]);
                });
                if(pan) v.put("PX Easy Width",mono()?0.:wide()?.92:.62);
                v.put("PX Easy Size",mono()?0.:wide()?.74:.46);
                v.put("PX Easy Filter",bass()?.38:pad()?.56:.84);
                if(fx) {
                    v.put("PX FX Pluck",pluck());
                    v.put("PX FX Delay",0.);
                    v.put("PX FX Reverb",0.);
                }
                if(mono()) {
                    v.put("PX Saw Voices",0.);
                    for(String layer:List.of("Air","Body","Noise","Sub")) v.put("PX "+layer+" Level",0.);
                }
                for(String layer:List.of("Air","Body","Core","Main","Sub","Noise")) {
                    v.put("PX "+layer+" Attack s",pad()?.6:.002);
                    v.put("PX "+layer+" Release s",pad()?.54:shortNote()||bass()?.012:.065);
                }
            }
            case MORPH -> {
                for(int i=1;i<=2;i++) {
                    String o="OSC"+i+" ";
                    v.put(o+"Enable",i==1?1.:0.);
                    v.put(o+"Level",1.);
                    v.put(o+"Unison",wide()?2./7:0.);
                    v.put(o+"Pos",pad()?.42:0.);
                    v.put(o+"Formant",.5);
                    if(pitch) {
                        v.put(o+"Tune",.5); v.put(o+"Fine Tune",.5);
                        v.put(o+"Bend",.5); v.put(o+"Detune",wide()?.13:0.);
                    }
                    if(pan) { v.put(o+"Pan",.5); v.put(o+"Spread",wide()?.87:.5); }
                }
                v.put("SUB Enable",0.); v.put("Noise Enable",0.);
                v.put("FLT Freq",bass()?.35:pad()?.59:.78); v.put("FLT Res",.03); v.put("FLT Amount",.5);
                v.put("AMP Attack",pad()?.62:.07); v.put("AMP Decay",shortNote()?.31:.4);
                v.put("AMP Sustain",shortNote()?0.:.85); v.put("AMP Release",pad()?.63:bass()||shortNote()?.14:.35);
                if(modulation) {
                    for(int i=1;i<=3;i++) v.put("LFO"+i+" Depth",0.);
                    v.put("Step LFOEnable",0.);
                }
                if(fx) { v.put("MORPH Pluck",pluck()); v.put("Vowel Mix",0.); }
            }
            case PHAZ6 -> {
                var specs=Phaz6Model.PARAMETERS;
                v.put("Algorithm",specs.get("algorithm").normalized(5));
                v.put("Feedback",0.);
                for(int i=1;i<=6;i++) {
                    String op="op"+i+".";
                    var d=new LinkedHashMap<String,Integer>();
                    d.put("enabled",1);
                    d.put("level",switch(i) {
                        case 1 -> 96;
                        case 2 -> bass()?68:shortNote()?57:role.equals("init")?0:46;
                        case 3 -> wide()?76:0;
                        case 4 -> wide()?43:0;
                        default -> 0;
                    });
                    if(pitch) {
                        d.put("mode",0); d.put("coarse",i==2 && !bass()?2:1);
                        d.put("fine",0); d.put("detune",0);
                    }
                    int[] rates={pad()?39:99,role.equals("arp")?84:68,56,pad()?42:79};
                    int[] levels={99,shortNote()?57:86,shortNote()?0:78,0};
                    for(int j=1;j<=4;j++) { d.put("rate"+j,rates[j-1]); d.put("eg_level"+j,levels[j-1]); }
                    d.forEach((k,x)->{var spec=specs.get(op+k);v.put(spec.label(),spec.normalized(x));});
                }
                if(pitch) v.put("Transpose",.5);
                if(modulation) for(int i=1;i<=4;i++) v.put("PHAZ6 M"+i+" Value",0.);
                if(fx) {
                    v.put("PHAZ6 FX Bypass",shortNote()?0.:1.);
                    v.put("PHAZ6 Pluck",pluck());
                    for(String stage:List.of("Drive","EQ","Compressor","Phaser","Chorus","Delay","Reverb","Harmonizer"))
                        v.put("PHAZ6 Bypass "+stage,1.);
                    v.put("PHAZ6 Bypass Pluck",0.);
                }
            }
        }
        return v;
    }
}
