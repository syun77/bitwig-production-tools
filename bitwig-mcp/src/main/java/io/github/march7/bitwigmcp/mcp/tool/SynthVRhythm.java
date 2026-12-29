package io.github.march7.bitwigmcp.mcp.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.march7.bitwigmcp.mcp.tool.SynthVTool.Note;

/** One output note, retaining the pitch of the indicated destination note. */
record SynthVRhythm(int index, long tick, long duration, int pitch, String lyric) {
    boolean matches(Note note) {
        return tick == note.tick() && duration == note.duration() && pitch == note.pitch() && lyric.equals(note.lyric());
    }

    static boolean matchesAll(List<SynthVRhythm> plan, List<Note> notes) {
        if (plan.size() != notes.size()) return false;
        for (int i=0; i<plan.size(); i++) if (!plan.get(i).matches(notes.get(i))) return false;
        return true;
    }

    Map<String,Object> data(long quarter) {
        return Map.of("destination_index", index, "start_beat", (double)tick/quarter,
            "duration_beats", (double)duration/quarter, "pitch", pitch, "lyrics", lyric);
    }

    private static void validate(List<Note> notes, long quarter) {
        long end = 0;
        for (var note : notes) {
            if (note.quarter()!=quarter || note.tick()<end || note.duration()<=0)
                throw new IllegalArgumentException("Rhythm sync requires monophonic notes on the same timebase");
            end = Math.addExact(note.tick(), note.duration());
        }
    }

    static List<SynthVRhythm> plan(List<Note> source, List<Note> target) {
        int m = source.size(), n = target.size();
        if (n==0 || m<n || m>2000) throw new IllegalArgumentException("Cannot remove or infer destination notes");
        long quarter = target.getFirst().quarter();
        validate(source, quarter);
        validate(target, quarter);
        // Find all reachable ordered assignments. Each source must overlap its destination.
        // Staying on a destination splits it. Advancing by exactly one preserves every pitch.
        boolean[][] paths = new boolean[m+1][n+1];
        paths[0][0] = true;
        for (int i=1; i<=m; i++) {
            var s = source.get(i-1);
            if (s.lyric().isBlank() || s.lyric().chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Invalid source lyric");
            for (int j=Math.max(1,n-m+i); j<=Math.min(n,i); j++) {
                var d = target.get(j-1);
                if (s.tick()<d.tick()+d.duration() && d.tick()<s.tick()+s.duration())
                    paths[i][j] = paths[i-1][j-1] || paths[i-1][j];
            }
        }
        if (!paths[m][n]) throw new IllegalArgumentException("No complete rhythm alignment");
        // Walk only complete paths. Multiple splits are equivalent only inside
        // the same group at the same pitch. Prefer retaining the later onset.
        boolean[] viable = new boolean[n+1];
        viable[n] = true;
        var result = new ArrayList<SynthVRhythm>(m);
        int chosen = n;
        for (int i=m; i>0; i--) {
            var s = source.get(i-1);
            var dest = target.get(chosen-1);
            var prior = new boolean[n+1];
            for (int j=Math.max(1,n-m+i); j<=Math.min(n,i); j++) {
                if (!viable[j]) continue;
                var other = target.get(j-1);
                if (other.pitch()!=dest.pitch() || !group(other).equals(group(dest)))
                    throw new IllegalArgumentException("Ambiguous destination at beat "+(double)s.tick()/quarter);
                if (paths[i-1][j-1]) prior[j-1] = true;
                if (paths[i-1][j]) prior[j] = true;
            }
            result.add(new SynthVRhythm(chosen-1, s.tick(), s.duration(), dest.pitch(), s.lyric()));
            if (paths[i-1][chosen-1]) chosen--;
            viable = prior;
        }
        return result.reversed();
    }

    private static String group(Note n) {
        return n.row().split("\t", 2)[0];
    }
}
