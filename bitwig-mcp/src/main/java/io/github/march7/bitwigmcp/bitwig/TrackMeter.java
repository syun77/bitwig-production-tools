package io.github.march7.bitwigmcp.bitwig;

import java.util.*;

/** Full-length streaming measurements. No fades, clipping or normalization. */
public final class TrackMeter implements io.github.march7.bitwigmcp.features.samples.SampleAudio.Frames {
    private PresetWavMeasurements.Spectrum spectrum;
    private double left, right, cross, peak;
    private int channels, rate;
    private long frames,peakFrame;

    public void start(int rate, int channels) {
        this.channels = channels;
        this.rate = rate;
        spectrum = new PresetWavMeasurements.Spectrum(rate);
    }

    public void accept(double l, double r) {
        frames++;
        double sample=Math.max(Math.abs(l),Math.abs(r));
        if(sample>peak) { peak=sample; peakFrame=frames-1; }
        left += l*l;
        right += r*r;
        cross += l*r;
        spectrum.analyzer.sample(l,channels==1 ? 0 : r);
        spectrum.add(l,r);
    }

    public Map<String,Object> result() {
        var out = new LinkedHashMap<String,Object>();
        double total = left+right;
        out.put("sample_rate",rate);
        out.put("channels",channels);
        out.put("duration_seconds",frames/(double)rate);
        out.put("peak_seconds",peakFrame/(double)rate);
        out.put("crest_db",total==0 ? null : 20*Math.log10(peak/Math.sqrt(total/(2*frames))));
        double mono=total==0?0:Math.clamp(.5+cross/total,0,1);
        out.put("mono_fold_db",mono==0?null:10*Math.log10(mono));
        out.put("peak_dbfs",peak==0 ? null : 20*Math.log10(peak));
        out.put("rms_dbfs",total==0 ? null : 10*Math.log10(total/(2*frames)));
        out.put("integrated_lufs",spectrum.analyzer.integrated());
        out.put("phase_correlation",left*right==0 || channels==1 ? null : Math.clamp(cross/Math.sqrt(left*right),-1,1));
        out.put("side_energy_ratio",total==0 ? null : Math.clamp(.5-cross/total,0,1));
        out.put("band_edges_hz",List.of(20,180,800,3500,rate/2));
        out.put("band_energy_ratios",spectrum.ratios());
        out.put("estimated_fundamental_hz",spectrum.fundamental());
        return out;
    }
}
