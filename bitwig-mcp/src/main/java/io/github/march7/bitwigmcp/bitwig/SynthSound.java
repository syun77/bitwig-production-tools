package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import io.github.march7.bitwigmcp.common.data.ArrangementNoteQuery;
import java.nio.file.Path;
import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;

/** Single-note quality checks. Estimate the period independently of the expected note. */
final class SynthSound implements SampleAudio.Frames {
    private final TrackMeter meter=new TrackMeter();
    private final double[] left=new double[48000],right=new double[48000];
    private double l2,r2,lSum,rSum,rate,peak;
    private int step,frames,count;
    private final double[] envelope=new double[24001];
    private int block,blocks;

    public void start(int hz,int channels) {
        meter.start(hz,channels);
        step=Math.max(1,hz/16000);
        rate=hz/(double)step;
        block=hz/200;
    }
    public void accept(double l,double r) {
        meter.accept(l,r);
        l2+=l*l; r2+=r*r;
        double p=Math.max(Math.abs(l),Math.abs(r));
        peak=Math.max(p,peak);
        blocks=frames/block;
        require(blocks<envelope.length,"Use a single note up to 120 seconds");
        envelope[blocks]=Math.max(p,envelope[blocks]);
        frames++;
        if(count>=left.length) return;
        lSum+=l; rSum+=r;
        if(frames%step==0) {
            left[count]=lSum/step; right[count++]=rSum/step;
            lSum=rSum=0;
        }
    }

    record Pitch(double hz,double confidence) {}
    Pitch estimate() {
        // Pick the strongest sustained window, using one channel to avoid phase cancellation.
        int size=Math.min(count,(int)(rate*.24));
        if(size<rate*.025) return null;
        double[] x=left;
        double best=0;
        int start=0;
        for(double[] channel:List.of(left,right)) {
            for(int p=0;p+size<=count;p+=size/4) {
                double energy=0;
                for(int i=p;i<p+size;i++) energy+=channel[i]*channel[i];
                if(energy>best) { start=p; best=energy; x=channel; }
            }
        }
        int limit=Math.min(size/2,(int)(rate/20));
        double[] diff=new double[limit+1];
        double sum=0;
        for(int lag=1;lag<=limit;lag++) {
            double d=0;
            for(int i=start;i<start+size-limit;i++) {
                double delta=x[i]-x[i+lag];
                d+=delta*delta;
            }
            sum+=d;
            diff[lag]=sum==0?1:d*lag/sum;
        }
        for(int lag=Math.max(2,(int)(rate/4000));lag<limit;lag++) {
            if(diff[lag]>.18 || diff[lag]>diff[lag-1] || diff[lag]>=diff[lag+1]) continue;
            double a=diff[lag-1],b=diff[lag],c=diff[lag+1];
            double offset=.5*(a-c)/(a-2*b+c);
            return new Pitch(rate/(lag+offset),1-b);
        }
        return null;
    }

    Map<String,Object> result(int expected,double tolerance,boolean bass,Double gate) {
        var out=new LinkedHashMap<>(meter.result());
        var warnings=new ArrayList<String>();
        double hz=440*Math.pow(2,(expected-69)/12.);
        out.put("expected_hz",hz);
        out.put("expected_pitch",expected);
        boolean silent=peak<Math.pow(10,-90./20);
        if(silent) warnings.add("silence");
        if(peak>=.99996) warnings.add("clipping_risk");
        Pitch pitch=silent?null:estimate();
        out.put("pitch_confidence",pitch==null?0:pitch.confidence);
        out.put("detected_hz",pitch==null?null:pitch.hz);
        if(pitch==null) warnings.add("pitch_unconfirmed");
        else {
            double cents=1200*Math.log(pitch.hz/hz)/Math.log(2);
            out.put("pitch_error_cents",cents);
            if(Math.abs(cents)>tolerance) {
                int oct=(int)Math.round(cents/1200);
                if(oct!=0 && Math.abs(cents-oct*1200)<=tolerance) {
                    warnings.add("octave_shift");
                    out.put("octave_shift",oct);
                } else warnings.add("pitch_mismatch");
            }
        }
        if(!silent) {
            double balance=10*Math.log10(Math.max(1e-20,l2)/Math.max(1e-20,r2));
            out.put("left_minus_right_db",balance);
            if(Math.abs(balance)>(bass?1.5:4)) warnings.add("channel_imbalance");
            boolean mono=out.get("mono_fold_db") instanceof Number db && db.doubleValue()>=(bass?-1:-4);
            out.put("mono_compatible",mono);
            if(!mono) warnings.add("mono_loss");
            int onset=0,attack=0,last=blocks;
            while(envelope[onset]<peak*.1) onset++;
            while(envelope[attack]<peak*.9) attack++;
            while(envelope[last]<peak*.01) last--;
            double ms=1000.*block/(rate*step);
            out.put("attack_ms",(attack-onset)*ms);
            if(gate!=null) {
                require(gate>0 && gate<=frames/(rate*step)+.001,"Gate outside WAV");
                out.put("release_ms",Math.max(0,(last+1)*ms-1000*gate));
                out.put("tail_truncated",last==blocks);
            }
        }
        out.put("warnings",warnings);
        out.put("status",warnings.isEmpty()?"passed":silent?"failed":"warning");
        return out;
    }

    static Map<String,Object> check(Path wav,int note,double tolerance,boolean bass,Double gate) throws Exception {
        var sound=new SynthSound();
        SampleAudio.scan(wav,sound);
        return sound.result(note,tolerance,bass,gate);
    }

    static Map<String,Object> run(Production host,Map<String,Object> a) throws Exception {
        double tolerance=option(a,"tolerance_cents",35,1,100);
        boolean bass=a.containsKey("role") && text(a,"role").toLowerCase(Locale.ROOT).startsWith("bass");
        if(a.containsKey("wav_path")) {
            require(Collections.disjoint(a.keySet(),Set.of("project_name","track_index","end_beat","test_note")),
                "Choose WAV or arranger track");
            int note=MidiBatch.integer(a.get("expected_pitch"),0,127);
            return check(input(text(a,"wav_path")),note,tolerance,bass,a.containsKey("gate_seconds")?number(a.get("gate_seconds")):null);
        }
        require(!a.containsKey("gate_seconds"),"Live gate comes from the MIDI note");
        String project=text(a,"project_name");
        int track=index(a.get("track_index"));
        double end=option(a,"end_beat",8,.25,64);
        host.api.productionPosition(project,null);
        var query=new ArrangementNoteQuery(ArrangementNoteQuery.Detail.NOTES,track,null,null,16);
        var snapshot=host.reader.readNoteClips(query);
        var note=SynthBank.singleNote(snapshot,end);
        require(snapshot.tracks().getFirst().index()==track && ProjectAssets.clips(host.reader.listArrangerAudio(track),track).isEmpty(),
            "Use a single MIDI note without audio clips");
        if(a.containsKey("test_note")) require(MidiBatch.integer(a.get("test_note"),0,127)==note.midiNote(),"Wrong test note");
        int expected=MidiBatch.integer(a.getOrDefault("expected_pitch",note.midiNote()),0,127);
        var state=host.model.access(project,track,null,Map.of(),false,true);
        double bpm=number(host.api.getTransportStatus().get("current_tempo"));
        Path wav=Production.scratch();
        try {
            host.bounce(project,new double[]{0,end},wav,track,state.name());
            state.checkAnalysis(track,host.model.access(project,track,state,Map.of(),false,true));
            require(snapshot.equals(host.reader.readNoteClips(query)),"Test clip changed");
            var out=check(wav,expected,tolerance,bass,note.durationBeats()*60/bpm);
            out.put("test_note",note.midiNote());
            out.put("track_index",track);
            return out;
        } finally { Production.discard(wav); }
    }
}
