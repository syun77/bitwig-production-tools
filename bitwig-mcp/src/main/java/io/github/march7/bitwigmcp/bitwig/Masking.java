package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import static io.github.march7.bitwigmcp.bitwig.MasterAudio.*;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import static io.github.march7.bitwigmcp.bitwig.Production.*;

final class Masking {
    static final List<Integer> EDGES=List.of(20,60,120,350,2000,5000,12000);

    // Hann-windowed stereo power. Keep channels separate so opposite phases don't disappear.
    static final class Bands implements SampleAudio.Frames {
        final List<double[]> windows=new ArrayList<>();
        int size,used,rate;
        double[] left,right,re,im,hann;
        int[] bins;
        public void start(int hz,int channels) {
            require(hz>=24000 && hz<=192000,"Expected 24..192 kHz stems");
            rate=hz;
            size=Integer.highestOneBit(rate/6);
            left=new double[size]; right=new double[size];
            re=new double[size]; im=new double[size]; hann=new double[size];
            bins=new int[size/2];
            for(int i=0;i<size;i++) hann[i]=.5-.5*Math.cos(2*Math.PI*i/size);
            for(int i=0;i<bins.length;i++) {
                int b=-1;
                while(b<6 && i*(double)rate/size>=EDGES.get(b+1)) b++;
                bins[i]=b;
            }
        }
        public void accept(double l,double r) {
            left[used]=l; right[used++]=r;
            if(used==size) flush();
        }
        void add(double[] samples,double[] power) {
            Arrays.fill(im,0);
            for(int i=0;i<size;i++) re[i]=samples[i]*hann[i];
            PresetWavMeasurements.fft(re,im);
            for(int i=0;i<bins.length;i++) {
                int b=bins[i];
                if(b>=0 && b<6) power[b]+=re[i]*re[i]+im[i]*im[i];
            }
        }
        void flush() {
            require(windows.size()<72000,"Split long stems");
            var power=new double[6];
            add(left,power); add(right,power);
            for(int b=0;b<6;b++) power[b]=10*Math.log10(Math.max(1e-15,power[b]/(.375*size*size)));
            windows.add(power);
            System.arraycopy(left,size/2,left,0,size/2);
            System.arraycopy(right,size/2,right,0,size/2);
            used=size/2;
        }
        double step() { return size*.5/rate; }
    }

    record Stem(String name,Bands bands,double seconds) {}
    static Stem read(String name,Path path) throws Exception {
        var bands=new Bands();
        double seconds=SampleAudio.scan(path,bands).duration();
        require(!bands.windows.isEmpty(),"Use longer stems (at least 0.17s)");
        return new Stem(name,bands,seconds);
    }

    static List<Map<String,Object>> overlaps(List<Stem> stems,double floor,double gap) {
        var rows=new ArrayList<Map<String,Object>>();
        for(int i=0;i<stems.size();i++) for(int k=i+1;k<stems.size();k++) {
            var x=stems.get(i); var y=stems.get(k);
            require(x.bands.rate==y.bands.rate && Math.abs(x.seconds-y.seconds)<.5/x.bands.rate,
                "Align stem sample rates and lengths");
            int n=x.bands.windows.size();
            for(int b=0;b<6;b++) {
                int count=0,best=0;
                double strongest=Double.NEGATIVE_INFINITY;
                for(int t=0;t<n;t++) {
                    double l=x.bands.windows.get(t)[b],r=y.bands.windows.get(t)[b];
                    if(Math.min(l,r)<floor || Math.abs(l-r)>gap) continue;
                    count++;
                    if(Math.min(l,r)>strongest) { best=t; strongest=Math.min(l,r); }
                }
                if(count>0) rows.add(Map.of("pair",List.of(x.name,y.name),"band_hz",EDGES.subList(b,b+2),
                    "overlap_fraction",(double)count/n,"strongest_seconds",(best+1)*x.bands.step(),
                    "levels_dbfs",List.of(x.bands.windows.get(best)[b],y.bands.windows.get(best)[b])));
            }
        }
        rows.sort(Comparator.comparingDouble(row->-number(row.get("overlap_fraction"))));
        return rows;
    }
    static Map<String,Object> run(Production host,Map<String,Object> a,Job job) throws Exception {
        double floor=option(a,"floor_dbfs",-48,-100,0),gap=option(a,"gap_db",9,0,60);
        var sections=new ArrayList<Map<String,Object>>();
        if(a.containsKey("stems")) {
            require(Collections.disjoint(a.keySet(),List.of("tracks","ranges","project_name")),"Specify stems or live tracks");
            var files=Composition.rows(a,"stems",12);
            require(files.size()>=2,"Supply at least two stems");
            job.total=files.size();
            var stems=new ArrayList<Stem>();
            var names=new HashSet<String>();
            for(var file:files) {
                job.check();
                require(names.add(text(file,"name")),"Duplicate stem name");
                stems.add(read(text(file,"name"),input(text(file,"wav_path"))));
                job.done++;
            }
            sections.add(Map.of("name","WAV","duration_seconds",stems.getFirst().seconds,"pairs",overlaps(stems,floor,gap)));
        } else {
            String name=text(a,"project_name");
            host.api.productionPosition(name,null);
            var tracks=indices(a,"tracks");
            var ranges=new StudioWorkflow(host,new ProjectAssets(host.reader,name),job).ranges(a);
            job.total=ranges.size()*tracks.size();
            require(tracks.size()>=2 && tracks.size()<=12 && job.total<=96,"Use 2..12 tracks and up to 96 renders");
            for(var range:ranges) {
                var stems=new ArrayList<Stem>();
                for(int track:tracks) {
                    job.check();
                    Path file=scratch();
                    try {
                        host.bounce(name,range.bounds(),file,track,null);
                        stems.add(read(Integer.toString(track),file));
                        job.done++;
                    } finally { discard(file); }
                }
                sections.add(Map.of("name",range.name(),"start_beat",range.start(),"end_beat",range.end(),
                    "pairs",overlaps(stems,floor,gap)));
            }
        }
        return Map.of("sections",sections,"floor_dbfs",floor,"gap_db",gap,"band_edges_hz",EDGES,
            "interpretation","Concurrent band energy, not proof of audible masking. Times relative to each section.");
    }
}
