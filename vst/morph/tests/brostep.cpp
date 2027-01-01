#include "../Brostep.h"
#include <cassert>
#include <complex>
#include <cstdio>
#include <vector>

using morph::VowelFilter;

static void peaks(int rate, int vowel)
{
    VowelFilter filter;
    std::vector<float> l(rate/4), r(l.size());
    auto run = [&](int start, int n) {
        filter.process(l.data()+start, r.data()+start, n, rate, vowel*.25f, 12, 1);
    };
    run(0,32);
    l[0] = 1;
    run(0,int(l.size()));
    for (float sample : r) assert(sample == 0);
    for (float hz : VowelFilter::hz[vowel])
    {
        double best = 0;
        int peak = 0;
        for (int f = int(.90f*hz); f <= 1.10f*hz; f+=2)
        {
            auto w = std::polar(1., -6.283185307179586*f/rate);
            std::complex<double> sum{};
            for (auto v : l) sum = sum*w + double(v);
            if (std::abs(sum) > best) { best = std::abs(sum); peak = f; }
        }
        assert(std::abs(peak - hz) <= .05f*hz);
    }
}

int main()
{
    auto point = [](int i){ return i%2 ? 1.f : -1.f; };
    for (int n : {2,8,32})
    {
        for(int i=0;i<n;++i)
        {
            auto at = [&](float part, float glide){
                return morph::stepCurve((i+part)/n,n,glide,point);
            };
            assert(at(.99f,0) == point(i));
            assert(at(.5f,.5f) == point(i));
            assert(at(.75f,.5f) == 0);
            assert(at(.5f,1) == 0);
            assert(at(1,1) == point((i+1)%n));
        }
    }
    for (int rate : {44100,48000,96000})
    {
        for (int i=0;i<5;++i) peaks(rate,i);
        for (int n : {32,128,512})
        {
            VowelFilter f;
            float l[512]{}, r[512]{};
            l[0]=1;
            f.process(l,r,n,rate,0,5,0);
            assert(l[0]==1);
            for (int b=0;b<400;++b)
            {
                for(int i=0;i<n;++i) { l[i]=std::sin(.073f*(b*n+i)); r[i]=-l[i]; }
                f.process(l,r,n,rate,(b%101)*.01f,b%2 ? .5f : 12.f,b<398 ? 1 : 0);
                for (int i=0;i<n;++i)
                {
                    assert(std::isfinite(l[i]) && std::abs(l[i]) < 10 && l[i]==-r[i]);
                    if (b==399) assert(l[i]==std::sin(.073f*(b*n+i)));
                }
            }
        }
    }
    puts("Step curves, 45 formant peaks, stereo sweeps and bypass passed");
}
