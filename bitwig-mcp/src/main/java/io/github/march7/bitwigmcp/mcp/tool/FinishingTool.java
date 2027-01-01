package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.Production;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import java.util.*;
import tools.jackson.databind.json.JsonMapper;

public final class FinishingTool {
    record Spec(String name,String fields,String description) {}
    static final String RANGE="project_name ?start_beat ?end_beat ";
    static final String TRACKS=RANGE+"tracks ?cache_key ?refresh_tracks ?background ";
    static final String LEVEL=" ?target_lufs ?true_peak ?lra ?highpass_hz ?width";
    static final List<Spec> SPECS=List.of(
        new Spec("master_chain_list","project_name","Read the actual master device order."),
        new Spec("master_chain_create","project_name ?devices ?dry_run","Append Bitwig master effects by name. Defaults to EQ+, Tool, Peak Limiter. Preview by default."),
        new Spec("master_device_parameters","project_name device_index ?values ?display ?dry_run","Read native master parameters. Supply path-to-number values with dry_run=false to edit."),
        new Spec("master_analyze",RANGE+"?wav_path ?background","Measure LUFS, true peak, LRA, phase and frequency bands of a WAV or the active mix."),
        new Spec("master_loudness_target",RANGE+"output_path ?wav_path ?background"+LEVEL,"Two-pass loudness normalization to a new WAV, then measure. Defaults -14 LUFS, -1 dBTP."),
        new Spec("master_ab","project_name wav_path after_path output_dir ?background","Write level-matched A and B WAVs into a new folder using attenuation only."),
        new Spec("master_export",RANGE+"output_dir ?wav_path ?formats ?background"+LEVEL,"Export new WAV/MP3/FLAC files. Supply target_lufs to master first."),
        new Spec("render_batch",TRACKS+"?output_dir","Render selected tracks, optionally reusing a caller-versioned cache. Omit bounds to use arrangement extent."),
        new Spec("render_cache_clear","project_name","Invalidate in-memory render references and discard private temporary renders."),
        new Spec("sidechain_auto_setup","project_name source_track_index targets ?pre_fader ?dry_run","Connect a source to a set of compressors. Each target needs track_index and optional device_index. Omit device_index to append Dynamics. Preview by default."),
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
            case "background","request_host","dry_run","display","pre_fader" -> Map.of("type","boolean");
            case "tracks","refresh_tracks","transpose_tracks" -> array(Map.of("type","integer","minimum",0));
            case "devices","formats","samples","plugins" -> array(Map.of("type","string","minLength",1));
            case "targets" -> array(object("track_index ?device_index"));
            case "candidates" -> array(object("preset_id wav_path ?plugin ?rating ?gate_seconds"));
            case "values" -> Map.of("type","object","additionalProperties",Map.of("type","number"));
            case "device_index","source_track_index","track_index","semitones" -> Map.of("type","integer");
            case "beat","new_beat","start_beat","end_beat","destination_beat","target_lufs","true_peak","lra","highpass_hz","width","rating","gate_seconds" -> Map.of("type","number");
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
        return SPECS.stream().map(s->UtilityDeviceTool.tool(s.name,s.description,
            JsonMapper.shared().writeValueAsString(object(s.fields)),a->production.run(s.name,a),logger)).toList();
    }
}
