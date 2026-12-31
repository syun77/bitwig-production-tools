/*
 * OB-Xd was originally written by Vadim Filatov, and then a version
 * was released under the GPL3 at https://github.com/reales/OB-Xd.
 * Subsequently, the product was continued by DiscoDSP and the copyright
 * holders as an excellent closed source product.
 *
 * This repository is a successor to OB-Xd version 2.11.
 * Copyright 2013-2025 by the authors as indicated in the original release,
 * and subsequent authors as per GitHub transaction log.
 *
 * OB-Xf is released under the GNU General Public Licence v3 or later
 * (GPL-3.0-or-later). The license is found in the file "LICENSE"
 * in the root of this repository or at:
 * https://www.gnu.org/licenses/gpl-3.0.en.html
 *
 * Source code is available at https://github.com/surge-synthesizer/OB-Xf
 */

#ifndef OBXF_SRC_LABPREVIEW_H
#define OBXF_SRC_LABPREVIEW_H

#include <juce_audio_basics/juce_audio_basics.h>
#include <atomic>

// The editor, mailbox and audio thread each own one slot. Only the editor resizes buffers.
class LabPreview
{
    static constexpr int pending = 4;
    std::array<juce::AudioBuffer<float>, 3> buffers;
    std::atomic<int> mailbox{1};
    int writer{0}, reader{2}, cursor{0};
    std::atomic<double> rate{0};

  public:
    double sampleRate() const { return rate.load(); }
    juce::AudioBuffer<float> &staging() { return buffers[writer]; }
    void publish() { writer = mailbox.exchange(writer | pending) & ~pending; }
    void stop()
    {
        staging().setSize(0, 0);
        publish();
    }

    void mix(juce::AudioBuffer<float> &out, double sampleRate, bool blocked)
    {
        rate.store(blocked ? 0.0 : sampleRate);
        if ((mailbox.load() & pending) != 0)
        {
            reader = mailbox.exchange(reader) & ~pending;
            cursor = 0;
        }
        const auto &src = buffers[reader];
        if (blocked)
            cursor = src.getNumSamples();
        const int count = std::min(out.getNumSamples(), src.getNumSamples() - cursor);
        if (count <= 0)
            return;
        for (int ch = 0; ch < std::min(2, out.getNumChannels()); ++ch)
            out.addFrom(ch, 0, src, ch, cursor, count);
        cursor += count;
    }
};
#endif
