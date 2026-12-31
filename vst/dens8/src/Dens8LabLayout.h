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

#ifndef OBXF_SRC_DENS8LABLAYOUT_H
#define OBXF_SRC_DENS8LABLAYOUT_H
#include "Dens8Macros.h"

struct Dens8LabLayout
{
    using M = Dens8Macros;
    static bool compact(int w, int h) { return w < 1040 || h < 540; }
    static juce::Rectangle<int> canvas(int w, int h)
    {
        return compact(w, h) ? juce::Rectangle<int>(864, 432) : juce::Rectangle<int>(1100, 600);
    }
    static juce::AffineTransform fit(int w, int h)
    {
        auto bounds = canvas(w, h);
        float scale = std::min(float(w) / bounds.getWidth(), float(h) / bounds.getHeight());
        return juce::AffineTransform::scale(scale).translated(
            (w - bounds.getWidth() * scale) * .5f, (h - bounds.getHeight() * scale) * .5f);
    }
    struct Destination
    {
        int target;
        juce::Rectangle<int> bounds;
    };
    // Keep hit testing and modulation markers on the same rectangles.
    using Fields = std::array<Destination, M::count + 1>;
    static Fields fullFields()
    {
        return {{
            {M::index("Dens8Edge"), {546, 146, 154, 32}},
            {M::index("Osc2Detune"), {362, 146, 154, 32}},
            {M::index("FilterCutoff"), {730, 116, 154, 30}},
            {M::index("FilterResonance"), {730, 146, 154, 32}},
            {M::index("FilterEnvAmount"), {540, 208, 156, 32}},
            {M::index("FilterEnvAttack"), {363, 324, 82, 32}},
            {M::index("FilterEnvDecay"), {447, 324, 82, 32}},
            {M::index("FilterEnvSustain"), {531, 324, 82, 32}},
            {M::index("FilterEnvRelease"), {615, 324, 82, 32}},
            {M::index("AmpEnvAttack"), {731, 324, 82, 32}},
            {M::index("AmpEnvDecay"), {815, 324, 82, 32}},
            {M::index("AmpEnvSustain"), {899, 324, 82, 32}},
            {M::index("AmpEnvRelease"), {914, 146, 154, 32}},
            {M::index("AmpEnvRelease"), {983, 324, 82, 32}},
        }};
    }

    static Fields smallFields(bool analysis)
    {
        Fields f{};
        static const int order[]{M::index("Osc2Detune"),       M::edgeIndex,
                                 M::index("FilterCutoff"),     M::index("FilterResonance"),
                                 M::index("FilterEnvAmount"),  M::index("FilterEnvAttack"),
                                 M::index("FilterEnvDecay"),   M::index("FilterEnvSustain"),
                                 M::index("FilterEnvRelease"), M::index("AmpEnvAttack"),
                                 M::index("AmpEnvDecay"),      M::index("AmpEnvSustain"),
                                 M::index("AmpEnvRelease")};
        static_assert(std::size(order) == M::count);
        for (int i = 0; i < 5; ++i)
            f[i] = {order[i], {12 + i * 169, 49, 163, 80}};
        if (!analysis)
            for (int i = 0; i < 8; ++i)
                f[5 + i] = {order[5 + i], {20 + (i / 4) * 424 + (i % 4) * 100, 218, 99, 47}};
        return f;
    }
};
#endif
