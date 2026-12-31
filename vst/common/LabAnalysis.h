// SPDX-License-Identifier: GPL-3.0-or-later
#ifndef PHAZ_AUDIO_LAB_ANALYSIS_H
#define PHAZ_AUDIO_LAB_ANALYSIS_H
#include <juce_dsp/juce_dsp.h>
#include <juce_graphics/juce_graphics.h>

struct LabAnalysis
{
    juce::dsp::FFT fft{11};
    std::array<float,4096> bins{};
    std::array<float,2048> samples{};

    void analyse(const float *frame)
    {
        std::copy_n(frame, samples.size(), samples.begin());
        bins.fill(0);
        for (int i=0; i<2048; ++i)
            bins[i]=samples[i]*(.5f-.5f*std::cos(juce::MathConstants<float>::twoPi*i/2047.f));
        fft.performFrequencyOnlyForwardTransform(bins.data(),true);
    }

    void draw(juce::Graphics &g, juce::Rectangle<float> waveArea, juce::Rectangle<float> spectrum,
              double sr, juce::Colour waveColour, juce::Colour barColour) const
    {
        juce::Path wave;
        float peak=juce::jmax(.001f,juce::FloatVectorOperations::findMinAndMax(samples.data(),2048).getLength()*.5f);
        int start=1;
        while(start<900 && !(samples[start-1]<=0 && samples[start]>0)) ++start;
        for(int j=0;j<930;++j)
        {
            float y=waveArea.getCentreY()-waveArea.getHeight()*.5f*juce::jlimit(-1.f,1.f, samples[start+j]/(1.1f*peak));
            if(!j) wave.startNewSubPath(waveArea.getX(),y);
            else wave.lineTo(waveArea.getX()+waveArea.getWidth()*j/930.f,y);
        }
        g.setColour(waveColour);
        g.strokePath(wave,juce::PathStrokeType(1.3f));
        double upper=juce::jmin(12000.,sr*.49);
        g.setColour(barColour);
        float width=spectrum.getWidth()/77;
        for(int j=0;j<77;++j)
        {
            int lo=1+(int)(upper*2048/sr*std::pow(j/77.,2));
            int hi=1+(int)(upper*2048/sr*std::pow((j+1)/77.,2));
            float a=juce::FloatVectorOperations::findMaximum(bins.data()+lo,juce::jmax(1,hi-lo));
            float h=spectrum.getHeight()*juce::jlimit(0.f,1.f,1+juce::Decibels::gainToDecibels(a/512.f)/68.f);
            g.fillRect(spectrum.getX()+width*j,spectrum.getBottom()-h,width*.67f,h);
        }
    }
};
#endif
