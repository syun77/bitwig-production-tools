package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit;
import io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.NotePatch;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;

import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.UUID;
import static io.github.march7.bitwigmcp.bitwig.MixSession.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.asList;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.collectArrangerTracks;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.doubleValue;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.invoke;
import static io.github.march7.bitwigmcp.common.data.ArrangementMidiEdit.OPERATION;

/** Edits instrument events in a live arranger clip, leaving its clip metadata intact. */
final class BitwigArrangementMidi {
    interface ClipRewrite {
        void apply() throws ReflectiveOperationException;
        void rollback() throws ReflectiveOperationException;
    }

    static void applyRewrites(List<? extends ClipRewrite> work) throws ReflectiveOperationException {
        int attempted=0;
        try {
            for(var item:work) {
                attempted++;
                item.apply();
            }
        } catch(ReflectiveOperationException | RuntimeException failure) {
            boolean incomplete=false;
            for(int i=attempted-1;i>=0;i--) {
                try { work.get(i).rollback(); }
                catch(Exception rollback) { incomplete=true; }
            }
            if(incomplete) throw invalid("Rollback incomplete. Inspect clips and Undo before retrying");
            throw failure;
        }
    }

    private record Rewrite(NativeTimeline lane,List<Change> changes,List<?> events,List<Note> original) implements ClipRewrite {
        public void apply() throws ReflectiveOperationException {
            lane.apply(changes);
            var actual=asList(invoke(lane.apiTimeline,"getEvents"));
            int delta=changes.stream().mapToInt(c->c.after()==null?-1:1).sum();
            require(actual.size()==events.size()+delta,"Unexpected note count after rewrite");
        }
        public void rollback() throws ReflectiveOperationException {
            // Only additions and removals are allowed here. Retain original native objects including expression.
            var retained=new IdentityHashMap<Object,Boolean>();
            for(Object e:events) retained.put(invoke(e,"getTarget"),false);
            for(Object e:List.copyOf(asList(invoke(lane.apiTimeline,"getEvents")))) {
                Object raw=invoke(e,"getTarget");
                if(retained.containsKey(raw)) retained.put(raw,true);
                else lane.remove.invoke(invoke(raw,"G3y"),raw);
            }
            for(int i=0;i<events.size();i++) {
                Object raw=invoke(events.get(i),"getTarget");
                if(!retained.get(raw)) {
                    Note n=original.get(i);
                    lane.insert.invoke(lane.findLane.invoke(lane.timeline,n.channel(),n.key(),true),raw,null);
                }
            }
        }
    }

    static Map<String,Object> replace(BitwigArrangementReader reader,BitwigApiFacade api,Map<String,Object> args) {
        String name=text(args,"project_name");
        boolean dry=flag(args,"dry_run",true);
        var rows=Composition.rows(args,"clips",128);
        return reader.readProject("arrangement_batch_replace",(project,noteType,group)->{
            var tracks=MixModel.tracks(project,group,name);
            var references=new IdentityHashMap<Object,Integer>();
            for(int i=0;i<tracks.size();i++) {
                if(group.isInstance(tracks.get(i))) continue;
                var track=MixModel.track(tracks,group,i);
                for(Object c:asList(invoke(invoke(track,"clipTimeline"),"getEvents"))) if(noteType.isInstance(c)) {
                    Object lane=invoke(invoke(c,"getContent"),"getEventTimeline");
                    references.merge(invoke(lane,"getTarget"),1,Integer::sum);
                }
            }
            var work=new ArrayList<Rewrite>();
            var diffs=new ArrayList<Map<String,Object>>();
            var stamp=new ArrayList<Object>();
            stamp.add(System.identityHashCode(invoke(project,"getTarget")));
            int count=0;
            for(var row:rows) {
                Composition.fields(row,"track_index","clip_index","name","start_beat","range_start_beat","range_end_beat","notes");
                int i=index(row.get("track_index")),j=index(row.get("clip_index"));
                Object track=MixModel.track(tracks,group,i);
                var clips=asList(invoke(invoke(track,"clipTimeline"),"getEvents")).stream().filter(noteType::isInstance).toList();
                require(j<clips.size(),"Missing note clip");
                Object clip=clips.get(j);
                String title=text(row,"name");
                double length=doubleValue(invoke(clip,"getDuration"));
                double start=doubleValue(invoke(clip,"getTime"));
                require(title.equals(invoke(clip,"getTitle")) && close(start,number(row.get("start_beat"))),"Clip moved or renamed");
                require(!Boolean.TRUE.equals(invoke(clip,"isLoopEnabled")) && doubleValue(invoke(clip,"getPlayStartOffset"))==0,
                    "Unroll loops and consolidate trimmed clips first");
                Object timeline=invoke(invoke(clip,"getContent"),"getEventTimeline");
                var lane=new NativeTimeline(project,timeline);
                require(Integer.valueOf(1).equals(references.remove(lane.timeline)),"Duplicate or aliased clip");
                double from=number(row.getOrDefault("range_start_beat",0)),to=number(row.getOrDefault("range_end_beat",length));
                require(from>=0 && to>from && to<=length+1e-7,"Invalid local range");
                var events=List.copyOf(asList(invoke(timeline,"getEvents")));
                var original=new ArrayList<Note>();
                var edits=new ArrayList<ArrangementMidiEdit.Single>();
                var desired=MidiBatch.notes(row,length+1e-7);
                count+=events.size()+desired.size();
                require(count<=65536,"Too many input and output notes");
                for(int k=0;k<events.size();k++) {
                    Note n=read(events.get(k));
                    original.add(n);
                    if(n.beat()>=from && n.beat()<to) {
                        require(n.end()<=to+1e-7,"Note crosses end of replacement");
                        edits.add(new ArrangementMidiEdit.Delete(k));
                    } else require(n.end()<=from+1e-7 || n.beat()>=to,"Note crosses start of replacement");
                }
                int removed=edits.size();
                for(var n:desired) edits.add(new ArrangementMidiEdit.Add(new NotePatch(n.start(),n.duration(),n.key(),
                    n.channel(),n.velocity()/127.,n.releaseVelocity()/127.,false)));
                var changes=plan(new ArrangementMidiEdit.Batch(edits),events,lane);
                for(var change:changes) if(change.after()!=null)
                    require(change.after().beat()>=from && change.after().end()<=to+1e-7,"New note outside range");
                stamp.add(List.of(i,j,title,start,length,from,to,System.identityHashCode(lane.timeline),original,desired));
                work.add(new Rewrite(lane,changes,events,original));
                diffs.add(Map.of("track_index",i,"clip_index",j,"name",title,"removed",removed,"added",desired.size(),
                    "before_count",events.size(),"after_count",events.size()-removed+desired.size()));
            }
            String revision=UUID.nameUUIDFromBytes(stamp.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            if(!dry) {
                require(revision.equals(text(args,"expected_revision")),"Clip or request changed since preview");
                BitwigArrangementReader.modifyProject(project,()->{
                    require(!api.synthWriteBlocked(),"Stop playback, recording and automation writing");
                    applyRewrites(work);
                    return true;
                });
            }
            return Map.of("dry_run",dry,"clips",diffs,"revision",revision);
        });
    }

    static Map<String,Object> transposeSection(BitwigArrangementReader reader,BitwigApiFacade api,String name,
            List<Integer> indices,double start,double end,int semitones,boolean dry) {
        MixSession.require(start>=0 && end>start && semitones!=0,"Invalid range or semitones");
        return reader.readProject("arrangement_transpose",(project,noteType,group)->{
            var tracks=MixModel.tracks(project,group,name);
            var work=new java.util.LinkedHashMap<NativeTimeline,List<Change>>();
            var references=new java.util.IdentityHashMap<Object,Integer>();
            var edited=new ArrayList<Object>();
            for(int i=0;i<tracks.size();i++) {
                if(group.isInstance(tracks.get(i))) continue;
                Object track=MixModel.track(tracks,group,i);
                for(Object c:asList(invoke(invoke(track,"clipTimeline"),"getEvents"))) {
                    if(!noteType.isInstance(c)) continue;
                    Object timeline=invoke(invoke(c,"getContent"),"getEventTimeline");
                    Object identity=invoke(timeline,"getTarget");
                    references.merge(identity,1,Integer::sum);
                    if(!indices.contains(i)) continue;
                    double at=doubleValue(invoke(c,"getTime")),stop=at+doubleValue(invoke(c,"getDuration"));
                    if(at>=end || stop<=start) continue;
                    MixSession.require(!Boolean.TRUE.equals(invoke(c,"isLoopEnabled")),"Unroll loops before transposing");
                    double offset=doubleValue(invoke(c,"getPlayStartOffset"));
                    var range=new ArrangementMidiEdit.Range(Math.max(start,at)-at+offset,Math.min(end,stop)-at+offset);
                    var lane=new NativeTimeline(project,timeline);
                    var changes=plan(new ArrangementMidiEdit.Transpose(range,semitones),asList(invoke(timeline,"getEvents")),lane);
                    if(!changes.isEmpty()) {
                        work.put(lane,changes);
                        edited.add(identity);
                    }
                }
            }
            for(int i:indices) MixModel.track(tracks,group,i);
            for(Object id:edited) MixSession.require(references.get(id)==1,"Unlink shared clip content first");
            if(!dry && !work.isEmpty()) BitwigArrangementReader.modifyProject(project,()->{
                MixSession.require(!api.synthWriteBlocked(),"Stop playback and recording");
                for(var e:work.entrySet()) e.getKey().apply(e.getValue());
                return true;
            });
            return Map.of("dry_run",dry,"changed_clips",work.size(),"changed_notes",work.values().stream().mapToInt(List::size).sum());
        });
    }
    private record Note(double beat, double duration, int key, int channel,
                        double velocity, double releaseVelocity, boolean muted) {
        double end() { return beat + duration; }
        int lane() { return channel * 128 + key; }
    }

    private record Change(Object original, Note before, Note after, boolean duplicate) {}
    private record Span(Note note, boolean edited) {}
    private record Replacement(Object original, Object sourceLane, Object copy, Note after) {}

    static Map<String, Object> edit(BitwigArrangementReader reader, ArrangementMidiEdit request) {
        return reader.readProject(OPERATION, (project, noteClipClass, groupClass) -> {
            Map<String, Object> selection = Map.of();
            if (request.expectedRevision() != null) {
                selection = BitwigArrangementReader.editorSelection(project, noteClipClass, groupClass);
                selection = BitwigArrangementReader.editorTarget(selection, request.expectedRevision());
                requireRevision(request, selection);
            }
            List<Object> tracks = new ArrayList<>();
            collectArrangerTracks(invoke(project, "getTrackGroup"), groupClass, tracks);
            if (request.trackIndex() >= tracks.size()) {
                throw new BitwigApiException(ErrorCode.TRACK_NOT_FOUND, OPERATION, "Arranger track was not found");
            }
            Object track = invoke(tracks.get(request.trackIndex()), "asTrack");
            Object clipTimeline = invoke(track, "clipTimeline");
            List<?> clips = asList(invoke(clipTimeline, "getEvents")).stream().filter(noteClipClass::isInstance).toList();
            if (request.clipIndex() >= clips.size()) {
                throw new BitwigApiException(ErrorCode.CLIP_NOT_FOUND, OPERATION, "Arranger MIDI clip was not found");
            }
            Object clip = clips.get(request.clipIndex());
            Object timeline = invoke(invoke(clip, "getContent"), "getEventTimeline");
            List<?> events = List.copyOf(asList(invoke(timeline, "getEvents")));
            NativeTimeline nativeTimeline = new NativeTimeline(project, timeline);
            List<Change> changes = plan(request.action(), events, nativeTimeline);
            if (request.expectedRevision() != null) {
                double start = (double) selection.getOrDefault("edit_loop_start", 0.0);
                double length = (double) selection.getOrDefault("edit_loop_length", doubleValue(invoke(clip, "getDuration")));
                for (Change change : changes) {
                    if (change.after() != null && (change.after().beat() < start || change.after().end() > start + length + 1e-6))
                        throw invalid("ノートがクリップの範囲を超えています");
                }
            }
            if (!changes.isEmpty()) {
                BitwigArrangementReader.modifyProject(project, () -> {
                    nativeTimeline.apply(changes);
                    return null;
                });
            }
            return Map.of("track_index", request.trackIndex(), "clip_index", request.clipIndex(),
                "changed_notes", changes.size(), "note_count", asList(invoke(timeline, "getEvents")).size());
        });
    }

    static void requireRevision(ArrangementMidiEdit request, Map<String, Object> current) {
        if (!request.expectedRevision().equals(current.get("edit_revision"))
                || !Integer.valueOf(request.trackIndex()).equals(current.get("edit_track"))
                || !Integer.valueOf(request.clipIndex()).equals(current.get("edit_clip"))) {
            throw invalid("選択または内容が変わったため編集を中止しました");
        }
    }

    private static List<ArrangementMidiEdit.Single> singles(ArrangementMidiEdit.Action action) {
        if (action instanceof ArrangementMidiEdit.Batch batch) return batch.edits();
        return action instanceof ArrangementMidiEdit.Single single ? List.of(single) : List.of();
    }

    static Map<Integer, ArrangementMidiEdit.Action> indexedEdits(ArrangementMidiEdit.Action action, int count) {
        var indexed = new java.util.HashMap<Integer, ArrangementMidiEdit.Action>();
        for (var edit : singles(action)) {
            if (edit instanceof ArrangementMidiEdit.Add) continue;
            int index = switch (edit) {
                case ArrangementMidiEdit.Delete d -> d.noteIndex();
                case ArrangementMidiEdit.Update u -> u.noteIndex();
                case ArrangementMidiEdit.Copy c -> c.noteIndex();
                default -> throw invalid("Invalid indexed edit");
            };
            if (index < 0 || index >= count) throw invalid("note_index is outside the original clip");
            if (!(edit instanceof ArrangementMidiEdit.Copy) && indexed.putIfAbsent(index, edit) != null)
                throw invalid("A note can only be changed once in a batch");
        }
        return indexed;
    }

    private static List<Change> plan(ArrangementMidiEdit.Action action, List<?> events, NativeTimeline timeline)
            throws ReflectiveOperationException {
        var edits = indexedEdits(action, events.size());
        List<Change> changes = new ArrayList<>();
        List<Span> spans = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            Object event = events.get(i);
            Note before = read(event);
            Note after = switch (edits.getOrDefault(i, action instanceof ArrangementMidiEdit.Single ? null : action)) {
                case ArrangementMidiEdit.Delete ignored -> null;
                case ArrangementMidiEdit.Update update -> patched(before, update.note(), timeline);
                case ArrangementMidiEdit.Quantize quantize -> quantize.range().contains(before.beat())
                    ? patched(before, new NotePatch(Math.round(before.beat() / quantize.gridBeats())
                        * quantize.gridBeats(), null, null, null, null, null, null), timeline) : before;
                case ArrangementMidiEdit.Transpose transpose -> transpose.range().contains(before.beat())
                    ? patched(before, new NotePatch(null, null, before.key() + transpose.semitones(),
                        null, null, null, null), timeline) : before;
                case null, default -> before;
            };
            if (!before.equals(after)) {
                changes.add(new Change(event, before, after, false));
            }
            if (after != null) {
                spans.add(new Span(after, !sameGeometry(before, after)));
            }
        }
        for (var edit : singles(action)) {
            if (edit instanceof ArrangementMidiEdit.Add add) {
                Note added = patched(new Note(0, 1, 60, 0, 0.8, 0.5, false), add.note(), timeline);
                changes.add(new Change(null, null, added, false));
                spans.add(new Span(added, true));
            } else if (edit instanceof ArrangementMidiEdit.Copy copy) {
                Object event = events.get(copy.noteIndex());
                Note source = read(event);
                Note added = patched(source, copy.note(), timeline);
                changes.add(new Change(event, source, added, true));
                spans.add(new Span(added, true));
            }
        }
        if (action instanceof ArrangementMidiEdit.Batch && spans.size() > 20000)
            throw invalid("編集後のノート数が20000音を超えます");
        rejectCollisions(spans);
        return changes;
    }

    private static boolean sameGeometry(Note a, Note b) {
        return a.lane() == b.lane() && a.beat() == b.beat() && a.duration() == b.duration();
    }

    private static void rejectCollisions(List<Span> spans) {
        spans.sort(Comparator.comparingInt((Span span) -> span.note().lane())
            .thenComparingDouble(span -> span.note().beat()));
        int lane = -1;
        double latestEnd = Double.NEGATIVE_INFINITY;
        double latestEditedEnd = Double.NEGATIVE_INFINITY;
        for (Span span : spans) {
            Note note = span.note();
            if (note.lane() != lane) {
                lane = note.lane();
                latestEnd = Double.NEGATIVE_INFINITY;
                latestEditedEnd = Double.NEGATIVE_INFINITY;
            }
            if (note.beat() < (span.edited() ? latestEnd : latestEditedEnd)) {
                throw invalid("Edit would overlap notes with the same MIDI key and channel");
            }
            latestEnd = Math.max(latestEnd, note.end());
            if (span.edited()) {
                latestEditedEnd = Math.max(latestEditedEnd, note.end());
            }
        }
    }

    private static Note read(Object note) throws ReflectiveOperationException {
        return new Note(doubleValue(invoke(note, "getTime")), doubleValue(invoke(note, "getDuration")),
            ((Number) invoke(note, "getKey")).intValue(), ((Number) invoke(note, "getChannel")).intValue(),
            doubleValue(invoke(note, "getOnVelocity")), doubleValue(invoke(note, "getOffVelocity")),
            (boolean) invoke(note, "isMuted"));
    }

    private static Note patched(Note before, NotePatch patch, NativeTimeline timeline)
            throws ReflectiveOperationException {
        double beat = patch.beat() == null ? before.beat() : doubleValue(timeline.time.invoke(null, patch.beat()));
        double duration = patch.duration() == null ? before.duration()
            : doubleValue(timeline.duration.invoke(null, patch.duration()));
        int key = patch.key() == null ? before.key() : patch.key();
        if (key < 0 || key > 127) {
            throw invalid("The resulting MIDI key must be between 0 and 127");
        }
        if (!Double.isFinite(beat + duration) || duration <= 0 || beat + duration <= beat) {
            throw invalid("The note time or duration is outside Bitwig's supported beat resolution");
        }
        return new Note(beat, duration, key, patch.channel() == null ? before.channel() : patch.channel(),
            patch.velocity() == null ? before.velocity() : patch.velocity(),
            patch.releaseVelocity() == null ? before.releaseVelocity() : patch.releaseVelocity(),
            patch.muted() == null ? before.muted() : patch.muted());
    }

    private static final class NativeTimeline {
        private final Object timeline;
        private final Object factory;
        private final Method time;
        private final Method duration;
        private final Method findLane;
        private final Method insert;
        private final Method remove;
        private final Class<?> eventType;

        NativeTimeline(Object project, Object apiTimeline) throws ReflectiveOperationException {
            timeline = invoke(apiTimeline, "getTarget");
            factory = invoke(project, "getFactory");
            ClassLoader loader = project.getClass().getClassLoader();
            Class<?> beatMath = loader.loadClass("YO");
            Class<?> lane = loader.loadClass("T1P");
            time = beatMath.getMethod("DkT", double.class);
            duration = beatMath.getMethod("Daj", double.class);
            findLane = timeline.getClass().getMethod("fab", int.class, int.class, boolean.class);
            insert = lane.getMethod("DkT", loader.loadClass("yse"), loader.loadClass("AB1"));
            remove = lane.getMethod("EsT", loader.loadClass("yse"));
            eventType = loader.loadClass("com.bitwig.extension.api.project.timeline.Event");
            this.apiTimeline = apiTimeline;
        }

        private final Object apiTimeline;

        void apply(List<Change> changes) throws ReflectiveOperationException {
            List<Replacement> replacements = new ArrayList<>();
            for (Change change : changes) {
                if (change.original() != null && (change.duplicate() || change.after() == null || !sameGeometry(change.before(), change.after()))) {
                    Object original = invoke(change.original(), "getTarget");
                    Object lane = invoke(original, "G3y");
                    Object copy = change.after() == null ? null : invoke(original, "clone");
                    if (copy != null) {
                        // Native copies carry note expressions, chance and velocity spread into the new lane.
                        Note after = change.after();
                        setDouble(copy, "CX", after.beat());
                        setDouble(copy, "MFM", after.duration());
                    }
                    replacements.add(new Replacement(change.duplicate() ? null : original, lane, copy, change.after()));
                }
            }
            for (Replacement replacement : replacements) {
                if (replacement.original() != null) remove.invoke(replacement.sourceLane(), replacement.original());
            }
            for (Replacement replacement : replacements) {
                if (replacement.copy() != null) {
                    Note after = replacement.after();
                    Object lane = findLane.invoke(timeline, after.channel(), after.key(), true);
                    insert.invoke(lane, replacement.copy(), null);
                    applyValues(wrapCopy(replacement.copy(), apiTimeline.getClass().getClassLoader()), after);
                }
            }
            for (Change change : changes) {
                if (change.original() == null) {
                    add(change.after());
                } else if (!change.duplicate() && change.after() != null && sameGeometry(change.before(), change.after())) {
                    applyValues(change.original(), change.after());
                }
            }
        }

        private Object wrapCopy(Object copy, ClassLoader loader) throws ReflectiveOperationException {
            Class<?> wrapper = loader.loadClass("com.bitwig.flt.document.api.document.ApiInstrumentNoteEvent");
            return wrapper.getConstructor(loader.loadClass("agP")).newInstance(copy);
        }

        private void add(Note note) throws ReflectiveOperationException {
            Object event = invoke(factory, "createInstrumentNote",
                new Class<?>[]{int.class, int.class, double.class, double.class, double.class, double.class},
                note.channel(), note.key(), note.beat(), note.duration(), note.velocity(), note.releaseVelocity());
            if (note.muted()) {
                invoke(event, "setIsMuted", new Class<?>[]{boolean.class}, true);
            }
            invoke(apiTimeline, "addEvent", new Class<?>[]{eventType}, event);
        }

        private static void applyValues(Object api, Note after) throws ReflectiveOperationException {
            Note before = read(api);
            if (after.velocity() != before.velocity()) {
                setDouble(api, "setOnVelocity", after.velocity());
            }
            if (after.releaseVelocity() != before.releaseVelocity()) {
                setDouble(api, "setOffVelocity", after.releaseVelocity());
            }
            if (after.muted() != before.muted()) {
                invoke(api, "setIsMuted", new Class<?>[]{boolean.class}, after.muted());
            }
        }
    }

    private static void setDouble(Object target, String method, double value) throws ReflectiveOperationException {
        invoke(target, method, new Class<?>[]{double.class}, value);
    }

    private static BitwigApiException invalid(String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, OPERATION, message);
    }
}
