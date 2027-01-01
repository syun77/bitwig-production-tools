package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.Production;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import java.util.*;
import java.nio.file.*;
import io.modelcontextprotocol.spec.McpSchema;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import tools.jackson.databind.json.JsonMapper;

public final class FinishingTool {
    record Spec(String name,String fields,String description) {}
    static final String RANGE="project_name ?start_beat ?end_beat ";
    static final String TRACKS=RANGE+"tracks ?cache_key ?refresh_tracks ?background ";
    static final String LEVEL=" ?target_lufs ?true_peak ?lra ?highpass_hz ?width";
    static final List<Spec> SPECS=List.of(
        new Spec("production_template","genre","Return supported synth channels, suggested tempo, section lengths and mastering target."),
        new Spec("track_batch_create","project_name ?channels ?genre ?background ?dry_run","Append named instrument tracks with profile or Prism preset. Choose channels or a genre template. Preview by default."),
        new Spec("arrangement_compose_sections","project_name source parts ?beats_per_bar ?destination_beat ?seed ?dry_run","Copy exact MIDI phrase clips with per-section density, velocity, rests and transposition. Destination must be empty."),
        new Spec("drum_pad_mixer","project_name track_index ?device_index ?pads ?dry_run","Read pads or edit normalized volume, pan (center 0.5), solo and mute by note or kit role. Preview by default."),
        new Spec("eq_set","project_name ?track_index ?master device_index bands ?dry_run","Set EQ+ bands on one track or master. Frequency in Hz, physical Q, cuts in dB/oct. Preview by default."),
        new Spec("effect_set","project_name ?track_index ?master device_index device_name values ?dry_run","Set named native effect with short parameter keys and explicit units. Preview by default."),
        new Spec("reference_compare","wav_path reference_path ?background","Compare two local WAV files by loudness, peak, dynamics, phase, stereo and relative band levels."),
        new Spec("mix_analyze_masking","?project_name ?tracks ?ranges ?stems ?floor_dbfs ?gap_db ?background",
            "Compare simultaneous energy in six bands. Supply 2..12 aligned WAV stems or a stopped project and track indices with optional beat ranges."),
        new Spec("midi_generate_drums","bars lanes ?fill_every ?seed ?swing ?variation",
            "Generate editable notes for arrangement_batch_create. Each key has 16 steps per bar (. rest x hit X accent ? ghost), optional fill_steps. Swing 0..0.49, variation 0..1."),
        new Spec("synth_validate_sound","?project_name ?track_index ?test_note ?end_beat ?wav_path ?gate_seconds ?expected_pitch ?role ?tolerance_cents ?background","Check pitch, stereo balance, phase, envelope, silence and peaks. Supply an existing single-note track at beat zero or wav_path and expected_pitch (MIDI)."),
        new Spec("synth_bank_capture","project_name name tracks output_dir ?genre ?roles ?include_fx ?dry_run ?background","Save first synth of each track as a reusable bank with optional following FX. Preview by default."),
        new Spec("synth_bank_restore","project_name directory tracks ?dry_run ?background","Restore a trusted captured bank in order to distinct empty tracks. Preview by default."),
        new Spec("synth_bank_generate","patches name ?count","Interpolate two patches with the same base .bwpreset and continuous normalized parameters into 2..64 patches."),
        new Spec("synth_bank_morph","patches name ?amount","Blend two compatible patches by amount 0..1. Use continuous parameters only."),
        new Spec("synth_bank_save","project_name patches output_dir ?dry_run ?background","Load each base preset and save normalized edits as new .bwpreset files. Use a stopped single-track empty-chain scratch project. Preview by default."),
        new Spec("synth_bank_validate","project_name patches ?end_beat ?dry_run ?background","Reload saved patches, verify specified values and test sound on a single-note scratch project. Preview by default."),
        new Spec("synth_bank_audition","project_name patches output_dir ?end_beat ?dry_run ?background","Validate and render single-note scratch track previews to a new directory. Preview by default."),
        new Spec("synth_bank_normalize","previews output_dir ?target_lufs ?background","Gain match preview WAVs subject to true peak headroom. Writes new files."),
        new Spec("arrangement_map",RANGE+"?output_path ?beats_per_bar","Return MIDI and audio clip layout and section track counts, optionally write an interactive .html report."),
        new Spec("arrangement_batch_replace","project_name clips ?expected_revision ?dry_run",
            "Replace notes in existing independent clips. Preview first, resubmit identical clips with expected_revision and dry_run=false. Range and note starts are clip-local."),
        new Spec("midi_generate_polyrhythm","length_beats notes interval_beats ?origin_beat ?breaks",
            "Cycle a note palette on a continuous grid. Set origin_beat to the absolute clip start. Local breaks leave phase intact."),
        new Spec("midi_regularize_rhythm","length_beats notes interval_beats ?break_beats",
            "Space onsets evenly, preserving pitches, chords and gaps of at least break_beats."),
        new Spec("midi_repeat_motif","length_beats notes motif_beats","Repeat a motif up to the requested length."),
        new Spec("midi_generate_variation","length_beats notes scale ?keep_beats ?seed","Keep prefix and move later notes to adjacent scale pitch classes (0..11)."),
        new Spec("midi_analyze_rhythm","length_beats notes","Report intervals, accents and shortest repeated onset period."),
        new Spec("mix_snapshot","project_name project_path action ?name ?output_path ?dry_run",
            "List, save or restore named copies of the last saved .bwproject. Restore opens a fresh working copy; never overwrites."),
        new Spec("mix_compare_sections","wav_path after_path output_dir excerpts ?monitor ?background ?inline_audio",
            "Alternate loudness matched WAV pairs by named excerpts in seconds. Monitor stereo, mono, bass or high."),
        new Spec("arrangement_expand","project_name source sections ?destination_beat ?beats_per_bar ?create_cue_markers ?use_source ?alias ?dry_run",
            "Repeat complete MIDI/audio clips into empty sections. Source start_bar is 1-based, bars must divide section lengths. Default 4 beats/bar, append after source, preview only. use_source moves included tracks to their first occurrence."),
        new Spec("mix_analyze_sections","project_name ?ranges ?tracks ?background",
            "Measure master and optional individual tracks by named beat ranges or cue markers. Reports loudness deltas, peaks, spectrum and stereo warnings."),
        new Spec("music_preview","project_name start_beat end_beat output_dir ?tracks ?after_path ?background ?inline_audio",
            "Render master and optional isolated tracks to a new directory. Optional after_path is an equal-duration alternate WAV for level-matched A/B. inline_audio embeds a synchronous mix up to 6 MiB."),
        new Spec("master_finalize",RANGE+"output_path ?wav_path ?background ?max_iterations ?tolerance_lu ?apply_to_bitwig ?limiter_index ?peak_probe ?comparison_dir"+LEVEL,
            "Measure and retry WAV mastering from the original. Explicit apply_to_bitwig=true adjusts the specified Peak Limiter (optional trailing Tool) instead. peak_probe tests 16 beats before full retry. comparison_dir saves matched peak A/B. Check within_tolerance."),
        new Spec("master_chain_list","project_name","Read the actual master device order."),
        new Spec("master_chain_create","project_name ?devices ?dry_run","Append Bitwig master effects by name. Defaults to EQ+, Tool, Peak Limiter. Preview by default."),
        new Spec("master_device_parameters","project_name device_index ?values ?display ?dry_run","Read native master parameters. Supply numeric values or unit strings (94 ms, -3 dB) with dry_run=false to edit."),
        new Spec("master_analyze",RANGE+"?wav_path ?background","Measure LUFS, true peak, LRA, phase and frequency bands of a WAV or the active mix."),
        new Spec("master_loudness_target",RANGE+"output_path ?wav_path ?background"+LEVEL,"Two-pass loudness normalization to a new WAV, then measure. Defaults -14 LUFS, -1 dBTP."),
        new Spec("master_ab","project_name wav_path after_path output_dir ?background","Write level-matched A and B WAVs into a new folder using attenuation only."),
        new Spec("master_export",RANGE+"output_dir ?wav_path ?formats ?background"+LEVEL,"Export new WAV/MP3/FLAC files. Supply target_lufs to master first."),
        new Spec("render_batch",TRACKS+"?output_dir","Render selected tracks, optionally reusing a caller-versioned cache. Omit bounds to use arrangement extent."),
        new Spec("render_cache_clear","project_name","Invalidate in-memory render references and discard private temporary renders."),
        new Spec("sidechain_trigger","project_name source_track_index track_index ?note ?trigger_note ?duration_beats ?dry_run","Extract kick events (default 36) to a dedicated empty instrument track at -100 dB for pre-fader sidechaining."),
        new Spec("sidechain_auto_setup","project_name source_track_index targets ?pre_fader ?attack_ms ?release_ms ?threshold_db ?ratio ?dry_run","Connect a source to a set of compressors. Each target needs track_index and optional device_index. Omit device_index to append Dynamics. Preview by default."),
        new Spec("project_collect_samples","project_name project_path ?dry_run ?samples","Copy arranger audio and supplied sample paths to the saved project Samples folder with a manifest. Does not rewrite references."),
        new Spec("project_validate","project_name ?samples ?plugins","Check arranger audio, supplied sample paths and plug-in names, and report suspicious device names."),
        new Spec("project_save_version","project_name output_path ?dry_run","Save As a new .bwproject version and switch to it. Preview by default."),
        new Spec("plugin_rescan","project_name ?query ?request_host","Refresh local CLAP/VST inventory, optionally request the host rescan action if available."),
        new Spec("plugin_inspect","project_name query","Inspect installation paths, IDs and indexing for matching plug-ins."),
        new Spec("preset_recommend_audio","project_name candidates role ?reference_path ?background","Rank audition WAVs across synths by measured sound. Pass preset_id, wav_path and optional plugin, rating, gate_seconds per candidate."),
        new Spec("arrangement_structure","project_name ?action ?beat ?name ?new_beat ?new_name ?dry_run","List MIDI, audio and cue markers. Use add, update or delete for markers, preview by default."),
        new Spec("arrangement_duplicate_section","project_name tracks start_beat end_beat destination_beat ?semitones ?transpose_tracks ?dry_run","Copy complete simple MIDI clips into empty space. Optionally transpose selected parts. Preview by default."),
        new Spec("arrangement_transpose","project_name tracks start_beat end_beat semitones ?dry_run","Transpose MIDI notes in the absolute half-open beat range. Preview by default."),
        new Spec("arrangement_fit_view","project_name","Invoke Bitwig Zoom to Fit."),
        new Spec("project_quality_check",TRACKS,"Check rendered tracks for silence, clipping and stereo cancellation."),
        new Spec("project_export_bundle",RANGE+"project_path output_dir ?formats ?samples ?background","Package the last saved project, arranger MIDI, live mix and collected audio into a new directory."),
        new Spec("job_status","job_id","Read job status, completed work and result."),
        new Spec("job_cancel","job_id","Cancel between work units, allowing active host export to finish safely.")
    );
    static Object type(String key) {
        return switch(key) {
            case "channels" -> array(object("name instrument ?volume_db ?pan ?preset ?profile"));
            case "parts" -> array(object("name bars tracks ?density ?velocity_scale ?semitones ?rest_beats"));
            case "pads" -> array(object("?note ?role ?pan ?volume ?mute ?solo"));
            case "bands" -> array(object("type ?band ?frequency_hz ?slope ?q ?gain_db"));
            case "trigger_note","note","band","slope" -> Map.of("type","integer","minimum",0);
            case "master","mute","solo" -> Map.of("type","boolean");
            case "frequency_hz","q","gain_db","volume_db","pan","volume","density","velocity_scale","rest_beats","attack_ms","release_ms","threshold_db","ratio" -> Map.of("type","number");
            case "stems" -> array(object("name wav_path"));
            case "previews" -> array(object("wav_path"));
            case "patches" -> array(object("name synth preset_path values"));
            case "lanes" -> array(object("key steps ?fill_steps ?velocity"));
            case "test_note","expected_pitch" -> Map.of("type","integer","minimum",0,"maximum",127);
            case "count","fill_every" -> Map.of("type","integer","minimum",0);
            case "swing","variation","amount","floor_dbfs","gap_db" -> Map.of("type","number");
            case "include_fx","peak_probe" -> Map.of("type","boolean");
            case "clips" -> array(object("track_index clip_index name start_beat ?range_start_beat ?range_end_beat notes"));
            case "notes" -> Map.of("type","array","items",object("key start_beat duration_beats ?channel ?velocity ?release_velocity"),"minItems",1,"maxItems",16384);
            case "breaks" -> array(object("start_beat end_beat"));
            case "excerpts" -> Map.of("type","array","items",object("name start_seconds duration_seconds"),"minItems",1,"maxItems",16);
            case "scale" -> array(Map.of("type","integer","minimum",0,"maximum",11));
            case "key","channel","velocity","release_velocity","seed","clip_index" -> Map.of("type","integer","minimum",0);
            case "length_beats","range_start_beat","range_end_beat","duration_beats","origin_beat","interval_beats","motif_beats","keep_beats","break_beats","start_seconds","duration_seconds" -> Map.of("type","number","minimum",0);
            case "source" -> object("start_bar bars");
            case "sections" -> array(object("name bars tracks"));
            case "ranges" -> array(object("name start_beat end_beat"));
            case "start_bar","bars","max_iterations" -> Map.of("type","integer","minimum",1);
            case "limiter_index" -> Map.of("type","integer","minimum",0);
            case "beats_per_bar","tolerance_lu" -> Map.of("type","number","exclusiveMinimum",0);
            case "use_source","inline_audio","alias","create_cue_markers","apply_to_bitwig","background","request_host","dry_run","display","pre_fader" -> Map.of("type","boolean");
            case "tracks","refresh_tracks","transpose_tracks" -> array(Map.of("type","integer","minimum",0));
            case "roles","devices","formats","samples","plugins" -> array(Map.of("type","string","minLength",1));
            case "targets" -> array(object("track_index ?device_index"));
            case "candidates" -> array(object("preset_id wav_path ?plugin ?rating ?gate_seconds"));
            case "values" -> Map.of("type","object","additionalProperties",Map.of("type",List.of("number","string")));
            case "device_index","source_track_index","track_index","semitones" -> Map.of("type","integer");
            case "tolerance_cents","beat","new_beat","start_beat","end_beat","destination_beat","target_lufs","true_peak","lra","highpass_hz","width","rating","gate_seconds" -> Map.of("type","number");
            default -> Map.of("type","string","minLength",1);
        };
    }
    static Object array(Object item) {
        return Map.of("type","array","items",item,"minItems",1,"maxItems",128);
    }
    static Object object(String fields) {
        var required=new ArrayList<String>();
        var props=new LinkedHashMap<String,Object>();
        for(String field:fields.split(" +")) {
            String key=field.replace("?","");
            if(!field.startsWith("?")) required.add(key);
            props.put(key,type(key));
        }
        return Map.of("type","object","properties",props,"required",required,"additionalProperties",false);
    }
    public static List<SyncToolSpecification> all(Production production,StructuredLogger logger) {
        return SPECS.stream().map(s->{
            var base=UtilityDeviceTool.tool(s.name,s.description,JsonMapper.shared().writeValueAsString(object(s.fields)),
                a->production.run(s.name,a),logger);
            if(!s.name.equals("music_preview") && !s.name.equals("mix_compare_sections")) return base;
            return SyncToolSpecification.builder().tool(base.tool()).callHandler((exchange,request)->{
                var audio=new ArrayList<McpSchema.Content>();
                var result=McpErrorHandler.executeWithErrorHandling(s.name,logger,()->{
                    var args=request.arguments()==null?Map.<String,Object>of():request.arguments();
                    boolean inline=Boolean.TRUE.equals(args.get("inline_audio"));
                    if(inline && Boolean.TRUE.equals(args.get("background")))
                        throw new IllegalArgumentException("inline_audio requires synchronous preview");
                    var data=production.run(s.name,args);
                    if(inline) {
                        Path path=Path.of(java.net.URI.create((String)data.get("audio_uri")));
                        if(Files.size(path)<=6*1024*1024)
                            audio.add(McpSchema.AudioContent.builder(Base64.getEncoder().encodeToString(Files.readAllBytes(path)),
                                "audio/wav").build());
                        data.put("embedded",!audio.isEmpty());
                    }
                    return data;
                });
                if(audio.isEmpty() || Boolean.TRUE.equals(result.isError())) return result;
                audio.addAll(0,result.content());
                return new McpSchema.CallToolResult(audio,false,result.structuredContent(),result.meta());
            }).build();
        }).toList();
    }
}
