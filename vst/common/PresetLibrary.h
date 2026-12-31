// SPDX-License-Identifier: GPL-3.0-or-later
#ifndef PHAZ_AUDIO_PRESET_LIBRARY_H
#define PHAZ_AUDIO_PRESET_LIBRARY_H
#include <juce_core/juce_core.h>
#include <map>

struct PresetLibrary
{
    using Ratings = std::map<juce::String, int>;
    static Ratings readRatings(const juce::File &file)
    {
        Ratings result;
        for (auto line : juce::StringArray::fromLines(file.loadFileAsString()))
        {
            if (line.isEmpty())
                continue;
            int tab = line.lastIndexOfChar('\t');
            int value = 5; // legacy Favorites.txt
            if (tab > 0 && tab == line.length() - 2 && line[tab+1] >= '1' && line[tab+1] <= '5')
            {
                value = line[tab+1] - '0';
                line = line.substring(0, tab);
            }
            result[line] = value;
        }
        return result;
    }

    static bool rate(const juce::File &file, Ratings &ratings, const juce::String &id, int score)
    {
        if (score < 1 || score > 5 || id.isEmpty())
            return false;
        auto next = readRatings(file);
        if (next[id] == score)
            next.erase(id);
        else
            next[id] = score;
        juce::StringArray lines;
        for (const auto &[key, value] : next)
            lines.add(key + (value == 5 ? juce::String() : "\t" + juce::String(value)));
        if (!file.replaceWithText(lines.joinIntoString("\n")))
            return false;
        ratings = std::move(next);
        return true;
    }

    static bool matches(const juce::String &query, const juce::String &name,
                        const juce::String &bank, int score, int minimum)
    {
        return score >= minimum && (query.isEmpty() || name.containsIgnoreCase(query) ||
                                    bank.containsIgnoreCase(query));
    }

    static bool remember(const juce::File &file, juce::StringArray &recent, const juce::String &id)
    {
        auto next = juce::StringArray::fromLines(file.loadFileAsString());
        next.removeEmptyStrings();
        next.removeString(id);
        next.insert(0, id);
        while (next.size() > 32)
            next.remove(32);
        if (!file.replaceWithText(next.joinIntoString("\n")))
            return false;
        recent = std::move(next);
        return true;
    }
};
#endif
