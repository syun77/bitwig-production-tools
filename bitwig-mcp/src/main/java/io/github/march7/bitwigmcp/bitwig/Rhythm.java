package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.MidiBatch.integer;
import io.github.march7.bitwigmcp.bitwig.MidiNoteFile.Note;

/** Pure transforms. All times except origin_beat are local to the requested span. */
final class Rhythm {
    static final int LIMIT=16384;

    static Map<String,Object> row(Note n,double start,double duration,int key) {
        return Map.of("channel",n.channel(),"key",key,"velocity",n.velocity(),
            "release_velocity",n.releaseVelocity(),"start_beat",start,"duration_beats",duration);
    }

    static Map<String,Object> run(String op,Map<String,Object> args) {
        double length=number(args.get("length_beats"));
        require(length>0 && length<=1_000_000,"Invalid length");
        var notes=MidiBatch.notes(args,length);
        if(op.equals("midi_analyze_rhythm")) return analyze(notes,length);
        List<Map<String,Object>> out=new ArrayList<>();
        switch(op) {
            case "midi_generate_polyrhythm" -> {
                double step=number(args.get("interval_beats"));
                double origin=number(args.getOrDefault("origin_beat",0));
                require(step>=1e-5 && origin>=0 && origin+length<=1e7,"Invalid grid");
                long first=(long)Math.ceil(origin/step-1e-9);
                var gaps=new ArrayList<double[]>();
                if(args.containsKey("breaks")) for(var gap:Composition.rows(args,"breaks",128)) {
                    double a=number(gap.get("start_beat")),b=number(gap.get("end_beat"));
                    require(a>=0 && b>a && b<=length,"Invalid break");
                    gaps.add(new double[]{a,b});
                }
                for(long j=first;;j++) {
                    double t=Math.max(0,j*step-origin);
                    if(t>=length-1e-9) break;
                    require(j-first<LIMIT,"Too many steps");
                    Note n=notes.get((int)(j%notes.size()));
                    double end=Math.min(length,t+Math.min(step,n.duration()));
                    for(var gap:gaps) if(t<gap[1]) end=Math.min(end,gap[0]);
                    if(end>t) out.add(row(n,t,end-t,n.key()));
                }
            }
            case "midi_regularize_rhythm" -> {
                double step=number(args.get("interval_beats"));
                double gap=number(args.getOrDefault("break_beats",length+1));
                require(step>0 && gap>0,"Invalid interval or break");
                double last=-1,t=0;
                for(Note n:notes) {
                    if(last<0 || n.start()-last>=gap) t=n.start();
                    else if(last!=n.start()) t+=step;
                    out.add(row(n,t,Math.min(n.duration(),step),n.key()));
                    last=n.start();
                }
            }
            case "midi_repeat_motif" -> {
                double period=number(args.get("motif_beats"));
                require(period>0 && period<=length && Math.ceil(length/period)*notes.size()<=LIMIT,"Invalid repeat count");
                for(Note n:notes) require(n.start()+n.duration()<=period+1e-9,"Note outside motif");
                for(int j=0;j*period<length;j++) for(Note n:notes) {
                    double t=j*period+n.start();
                    if(t<length-1e-9) out.add(row(n,t,Math.min(n.duration(),length-t),n.key()));
                }
            }
            case "midi_generate_variation" -> {
                require(args.get("scale") instanceof List<?>,"Expected pitch classes");
                var scale=new TreeSet<Integer>();
                for(Object v:(List<?>)args.get("scale")) scale.add(integer(v,0,11));
                require(scale.size()>=2,"Supply at least two pitch classes");
                var rng=new Random(integer(args.getOrDefault("seed",0),0,Integer.MAX_VALUE));
                double keep=number(args.getOrDefault("keep_beats",0));
                require(keep>=0 && keep<=length,"Invalid fixed prefix");
                for(Note n:notes) {
                    int key=n.key();
                    if(n.start()>=keep) {
                        int dir=rng.nextBoolean()?1:-1;
                        for(int k=1;k<=12;k++) {
                            int next=key+dir*k;
                            if(next<0 || next>127) { dir=-dir; k=0; continue; }
                            if(scale.contains(next%12)) { key=next; break; }
                        }
                    }
                    out.add(row(n,n.start(),n.duration(),key));
                }
            }
            default -> throw invalid("Unknown transformation");
        }
        if(!out.isEmpty()) MidiBatch.notes(Map.of("notes",out),length);
        return Map.of("notes",out,"note_count",out.size(),"length_beats",length);
    }

    static Map<String,Object> analyze(List<Note> notes,double length) {
        var onsets=new TreeMap<Double,Integer>();
        for(var n:notes) onsets.merge(n.start(),n.velocity(),Math::max);
        var times=new ArrayList<>(onsets.keySet());
        var distances=new ArrayList<Double>();
        for(int i=1;i<times.size();i++) distances.add(times.get(i)-times.get(i-1));
        // Prefix function gives the shortest repeating inter-onset sequence in linear time.
        int[] prefix=new int[distances.size()];
        for(int i=1;i<prefix.length;i++) {
            int k=prefix[i-1];
            while(k>0 && !close(distances.get(i),distances.get(k))) k=prefix[k-1];
            if(close(distances.get(i),distances.get(k))) k++;
            prefix[i]=k;
        }
        int n=prefix.length,period=n==0?0:n-prefix[n-1];
        if(period*2>n) period=0;
        return Map.of("onsets",times,"accents",onsets.values(),"intervals",distances,
            "length_beats",length,"period_steps",period,"period_beats",
            distances.stream().limit(period).mapToDouble(Double::doubleValue).sum());
    }
}
