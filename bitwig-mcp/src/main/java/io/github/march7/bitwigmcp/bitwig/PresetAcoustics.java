package io.github.march7.bitwigmcp.bitwig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Measurements of a rendered take. Null means that a measurement was not observable. */
public record PresetAcoustics(double centroidHz, double rolloff85Hz, double flatness, double flux,
        double contrastDb, double harmonicRatio, double crestDb, Double stereoCorrelation,
        Double decay6DbSeconds, Double sustainDb, Double integratedLufs) {

    static final class Analyzer {
        private final int rate, size, first, last;
        private final double[] previous, acf, imaginary, sorted;
        private final Biquad leftShelf, rightShelf, leftCut, rightCut;
        private final List<Double> loudness = new ArrayList<>();
        private int samples;
        private double leftPower, rightPower, cross, kEnergy;
        private double weight, centroid, rolloff, flatness, flux, contrast, harmonic;
        private double previousEnergy, fluxWeight;

        Analyzer(int rate,int size) {
            this.rate=rate;
            this.size=size;
            first=Math.max(1,(int)Math.ceil(20.0*size/rate));
            last=Math.min(size/2,20000*size/rate);
            previous=new double[size/2+1];
            acf=new double[size];
            imaginary=new double[size];
            sorted=new double[size/2+1];
            leftShelf=new Biquad(rate,true);
            rightShelf=new Biquad(rate,true);
            leftCut=new Biquad(rate,false);
            rightCut=new Biquad(rate,false);
        }

        void sample(double l,double r) {
            leftPower+=l*l;
            rightPower+=r*r;
            cross+=l*r;
            double a=leftCut.filter(leftShelf.filter(l)), b=rightCut.filter(rightShelf.filter(r));
            kEnergy+=a*a+b*b;
            if (++samples==Math.round(rate*.1)) {
                loudness.add(kEnergy/samples);
                samples=0;
                kEnergy=0;
            }
        }

        // Stereo power, Hann window, non-overlapping frames. Weight by frame energy to suppress silent tails.
        void frame(double[] power) {
            double energy=0, mass=0, magnitude=0, logs=0;
            for (int i=first;i<=last;i++) {
                energy+=power[i];
                mass+=i*power[i];
                magnitude+=Math.sqrt(power[i]);
                logs+=Math.log(Math.max(1e-30,power[i]));
            }
            if (energy<1e-12) { previousEnergy=0; return; }
            int n=last-first+1;
            weight+=energy;
            centroid+=mass*rate/size;
            flatness+=Math.exp(logs/n)*n;
            double cumulative=0, delta=0;
            int cutoff=first;
            Arrays.fill(acf,0);
            for (int i=first;i<=last;i++) {
                if (cumulative<energy*.85) cutoff=i;
                cumulative+=power[i];
                double value=Math.sqrt(power[i])/magnitude;
                delta+=Math.max(0,value-previous[i]);
                previous[i]=value;
                acf[i]=acf[size-i]=power[i];
            }
            rolloff+=energy*cutoff*rate/size;
            double overlap=Math.min(energy,previousEnergy);
            flux+=delta*overlap;
            fluxWeight+=overlap;
            previousEnergy=energy;

            // Positive, nonzero-lag local maximum of the normalized stereo autocorrelation.
            PresetWavMeasurements.fft(acf,imaginary);
            double best=0;
            for (int lag=Math.max(2,rate/2000);lag<Math.min(size/2,rate/40);lag++)
                if (acf[lag]>acf[lag-1] && acf[lag]>=acf[lag+1]) best=Math.max(best,acf[lag]);
            harmonic+=energy*Math.min(1,best/acf[0]);

            double sum=0;
            int bands=0, start=first;
            for (int hz=250;start<=last;hz*=2) {
                int end=Math.min(last+1,(int)Math.ceil((double)hz*size/rate));
                int bins=end-start;
                if (bins>=3) {
                    System.arraycopy(power,start,sorted,0,bins);
                    Arrays.sort(sorted,0,bins);
                    double floor=energy*1e-10;
                    sum+=10*Math.log10((sorted[(int)(.9*bins)]+floor)/(sorted[(int)(.1*bins)]+floor));
                    bands++;
                }
                start=end;
            }
            contrast+=energy*sum/Math.max(1,bands);
        }

        PresetAcoustics finish(List<Double> env,int onset,double step,double off,double crest) {
            int stop=Math.min(env.size(),(int)Math.floor(off/step));
            Double decay=null,sustain=null;
            if (stop-onset>=4) {
                int peak=onset;
                for (int i=onset;i<Math.min(stop,onset+(int)(.55/step));i++)
                    if (env.get(i)>env.get(peak)) peak=i;
                double top=env.get(peak);
                for (int i=peak+1;i+1<stop;i++) {
                    if (Math.max(env.get(i),env.get(i+1))<=top*Math.pow(10,-.3)) {
                        decay=(i-peak)*step;
                        break;
                    }
                }
                int start=stop-Math.max(1,(stop-onset)/4);
                double tail=0;
                for (int i=start;i<stop;i++) tail+=env.get(i)*env.get(i);
                sustain=20*Math.log10(Math.max(1e-6,Math.sqrt(tail/(stop-start))/top));
            }
            double scale=Math.max(weight,1e-20);
            Double correlation=leftPower*rightPower==0?null:Math.max(-1,Math.min(1,cross/Math.sqrt(leftPower*rightPower)));
            return new PresetAcoustics(centroid/scale,rolloff/scale,flatness/scale,flux/Math.max(1e-20,fluxWeight),
                contrast/scale,harmonic/scale,crest,correlation,decay,sustain,integrated());
        }

        // 400 ms blocks with 75% overlap; absolute -70 LUFS and relative -10 LU gates.
        Double integrated() {
            double absolute=Math.pow(10,(-70+.691)/10);
            var blocks=new ArrayList<Double>();
            for (int i=3;i<loudness.size();i++) {
                double power=(loudness.get(i)+loudness.get(i-1)+loudness.get(i-2)+loudness.get(i-3))/4;
                if (power>absolute) blocks.add(power);
            }
            if (blocks.isEmpty()) return null;
            double gate=blocks.stream().mapToDouble(x->x).average().orElseThrow()/10;
            return -.691+10*Math.log10(blocks.stream().mapToDouble(x->x).filter(x->x>gate).average().orElseThrow());
        }
    }

    private static final class Biquad {
        final double b0,b1,b2,a1,a2;
        double z1,z2;
        Biquad(int rate,boolean shelf) {
            double k=Math.tan(Math.PI*(shelf?1681.974450955533:38.13547087602444)/rate);
            double q=shelf?.7071752369554196:.5003270373238773;
            double v=Math.pow(10,3.999843853973347/20), mid=Math.pow(v,.4996667741545416);
            double d=1+k/q+k*k;
            b0=shelf?(v+mid*k/q+k*k)/d:1;
            b1=shelf?2*(k*k-v)/d:-2;
            b2=shelf?(v-mid*k/q+k*k)/d:1;
            a1=2*(k*k-1)/d;
            a2=(1-k/q+k*k)/d;
        }
        double filter(double x) {
            double y=b0*x+z1;
            z1=b1*x-a1*y+z2;
            z2=b2*x-a2*y;
            return y;
        }
    }
}
