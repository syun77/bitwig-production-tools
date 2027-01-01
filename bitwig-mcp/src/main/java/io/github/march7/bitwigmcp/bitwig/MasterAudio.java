package io.github.march7.bitwigmcp.bitwig;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.io.*;
import io.github.march7.bitwigmcp.features.samples.SampleAudio;
import tools.jackson.databind.json.JsonMapper;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;

final class MasterAudio {
    private static final List<String> FFMPEG=List.of("/opt/homebrew/bin/ffmpeg","/usr/local/bin/ffmpeg","/usr/bin/ffmpeg");
    static Path input(String raw) throws IOException {
        Path path=Path.of(raw);
        require(path.isAbsolute() && Files.isRegularFile(path) && raw.toLowerCase(Locale.ROOT).endsWith(".wav"),"Expected absolute WAV file");
        return path.toRealPath();
    }
    static Path fresh(String raw) {
        Path p=Path.of(raw).normalize();
        require(p.isAbsolute() && p.getParent()!=null && Files.isDirectory(p.getParent())
            && Files.notExists(p,LinkOption.NOFOLLOW_LINKS),"Specify a new absolute output path under an existing directory");
        return p;
    }
    private static List<String> ffmpeg() {
        return new ArrayList<>(List.of(FFMPEG.stream().filter(x->Files.isExecutable(Path.of(x))).findFirst()
            .orElseThrow(()->invalid("Install FFmpeg first")),"-nostdin","-hide_banner","-nostats","-n"));
    }
    // Bitwig ships a Java runtime without java.desktop. Use explicit WAV inputs, never a playlist.
    static void join(List<Path> parts,Path output) throws Exception {
        var args=ffmpeg();
        var graph=new StringBuilder();
        for(int i=0;i<parts.size();i++) {
            args.addAll(List.of("-protocol_whitelist","file","-f","wav","-i",parts.get(i).toString()));
            graph.append("[").append(i).append(":a:0]");
        }
        graph.append("concat=n=").append(parts.size()).append(":v=0:a=1[out]");
        args.addAll(List.of("-filter_complex",graph.toString(),"-map","[out]","-map_metadata","-1",
            "-c:a","pcm_s16le",output.toString()));
        execute(args);
    }
    static String process(Path wav,String filter,Path output,String codec) throws Exception {
        var args=ffmpeg();
        args.addAll(List.of("-protocol_whitelist","file","-f","wav","-i",wav.toString(),"-map","0:a:0","-map_metadata","-1","-af",filter));
        if(output==null) args.addAll(List.of("-f","null","-"));
        else {
            args.addAll(List.of("-ar",Integer.toString(((Number)SampleAudio.measure(wav).get("sample_rate")).intValue()),"-c:a",codec));
            if(codec.equals("libmp3lame")) args.addAll(List.of("-b:a","320k"));
            args.add(output.toString());
        }
        return execute(args);
    }
    private static String execute(List<String> args) throws Exception {
        Path log=Files.createTempFile("bitwig-meter-",".log");
        try {
            Process p=new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            try {
                if(!p.waitFor(15,TimeUnit.MINUTES)) throw invalid("FFmpeg timed out");
                String report=Files.readString(log);
                if(p.exitValue()!=0) throw invalid("FFmpeg failed: "+report.substring(Math.max(0,report.length()-400)));
                return report;
            } finally { if(p.isAlive()) p.destroyForcibly(); }
        } finally { Files.deleteIfExists(log); }
    }
    static double option(Map<String,Object> a,String key,double fallback,double lo,double hi) {
        double x=number(a.getOrDefault(key,fallback));
        require(x>=lo && x<=hi,key+" must be "+lo+".."+hi);
        return x;
    }
    static String loudness(Map<String,Object> a) {
        return "loudnorm=I="+option(a,"target_lufs",-14,-40,-5)+":TP="+option(a,"true_peak",-1,-9,0)
            +":LRA="+option(a,"lra",11,1,50);
    }
    static Map<String,Double> meter(Path wav,String filter) throws Exception {
        String report=process(wav,filter+":print_format=json",null,null);
        int begin=report.lastIndexOf('{');
        require(begin>=0,"No loudnorm measurements");
        var node=JsonMapper.shared().readTree(report.substring(begin,report.lastIndexOf('}')+1));
        var values=new LinkedHashMap<String,Double>();
        for(String key:List.of("input_i","input_tp","input_lra","input_thresh","target_offset")) {
            double value=node.path(key).asDouble(Double.NaN);
            if(Double.isFinite(value)) values.put(key,value);
        }
        return values;
    }
    static Map<String,Object> analyze(Path wav) throws Exception {
        var out=new LinkedHashMap<>(SampleAudio.measure(wav));
        var m=meter(wav,loudness(Map.of()));
        out.put("integrated_lufs",m.get("input_i"));
        out.put("true_peak_dbtp",m.get("input_tp"));
        out.put("lra_lu",m.get("input_lra"));
        return out;
    }
    static Map<String,Object> normalize(Path wav,Path target,Map<String,Object> a) throws Exception {
        require(target.toString().endsWith(".wav"),"Expected .wav output");
        String chain=(a.containsKey("highpass_hz")?"highpass=f="+option(a,"highpass_hz",26,10,200)+",":"")
            +(a.containsKey("width")?"extrastereo=m="+option(a,"width",1,0,2)+":c=0,":"")+loudness(a);
        var m=meter(wav,chain);
        require(m.size()==5,"Input too quiet or short for two-pass mastering");
        String pass=chain+":measured_I="+m.get("input_i")+":measured_TP="+m.get("input_tp")
            +":measured_LRA="+m.get("input_lra")+":measured_thresh="+m.get("input_thresh")
            +":offset="+m.get("target_offset")+":linear=true";
        process(wav,pass,target,"pcm_s24le");
        var out=analyze(target);
        out.put("output_path",target.toString());
        out.put("target_lufs",a.getOrDefault("target_lufs",-14));
        out.put("within_tolerance",out.get("integrated_lufs") instanceof Number l && out.get("true_peak_dbtp") instanceof Number p
            && Math.abs(l.doubleValue()-number(out.get("target_lufs")))<=.5 && p.doubleValue()<=number(a.getOrDefault("true_peak",-1))+.05);
        return out;
    }
    static Map<String,Object> compare(Path a,Path b,Path dir) throws Exception {
        var first=analyze(a);
        var second=analyze(b);
        double x=number(first.get("integrated_lufs")),y=number(second.get("integrated_lufs"));
        Files.createDirectory(dir);
        process(a,"volume="+Math.min(0,y-x)+"dB",dir.resolve("A.wav"),"pcm_s24le");
        process(b,"volume="+Math.min(0,x-y)+"dB",dir.resolve("B.wav"),"pcm_s24le");
        return Map.of("before",first,"after",second,"matched_lufs",Math.min(x,y),"output_dir",dir.toString());
    }
    static List<String> export(Path wav,Path dir,Map<String,Object> a,Production.Job job) throws Exception {
        var formats=(List<?>)a.getOrDefault("formats",List.of("wav","mp3","flac"));
        require(!formats.isEmpty() && new HashSet<>(formats).size()==formats.size()
            && List.of("wav","mp3","flac").containsAll(formats),"Expected distinct wav, mp3, flac");
        var files=new ArrayList<String>();
        for(Object format:formats) {
            job.check();
            Path path=dir.resolve("Master."+format);
            if(format.equals("wav")) Files.copy(wav,path);
            else process(wav,"anull",path,format.equals("mp3")?"libmp3lame":"flac");
            files.add(path.toString());
            job.done++;
        }
        return files;
    }
}
