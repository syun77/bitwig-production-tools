package io.github.march7.bitwigmcp.bitwig;

import java.util.*;

/** Full-length streaming measurements. No fades, clipping or normalization. */
public final class TrackMeter {
    private PresetWavMeasurements.Spectrum spectrum;
    private double left, right, cross, peak;
    private int channels, rate;
    private long frames;

    public void start(int rate, int channels) {
        this.channels = channels;
        this.rate = rate;
        spectrum = new PresetWavMeasurements.Spectrum(rate);
    }

    public void accept(double l, double r) {
        frames++;
        peak = Math.max(peak,Math.max(Math.abs(l),Math.abs(r)));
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
