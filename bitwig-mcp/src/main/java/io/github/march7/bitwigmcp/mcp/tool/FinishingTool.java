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
        new Spec("arrangement_expand","project_name source sections ?destination_beat ?beats_per_bar ?create_cue_markers ?use_source ?alias ?dry_run",
            "Repeat complete MIDI/audio clips into empty sections. Source start_bar is 1-based, bars must divide section lengths. Default 4 beats/bar, append after source, preview only. use_source moves included tracks to their first occurrence."),
        new Spec("mix_analyze_sections","project_name ?ranges ?tracks ?background",
            "Measure master and optional individual tracks by named beat ranges or cue markers. Reports loudness deltas, peaks, spectrum and stereo warnings."),
        new Spec("music_preview","project_name start_beat end_beat output_dir ?tracks ?after_path ?background ?inline_audio",
            "Render master and optional isolated tracks to a new directory. Optional after_path is an equal-duration alternate WAV for level-matched A/B. inline_audio embeds a synchronous mix up to 6 MiB."),
        new Spec("master_finalize",RANGE+"output_path ?wav_path ?background ?max_iterations ?tolerance_lu ?apply_to_bitwig ?limiter_index"+LEVEL,
            "Measure and retry WAV mastering from the original. Explicit apply_to_bitwig=true adjusts the specified Peak Limiter (optional trailing Tool) instead. Check within_tolerance."),
        new Spec("master_chain_list","project_name","Read the actual master device order."),
        new Spec("master_chain_create","project_name ?devices ?dry_run","Append Bitwig master effects by name. Defaults to EQ+, Tool, Peak Limiter. Preview by default."),
        new Spec("master_device_parameters","project_name device_index ?values ?display ?dry_run","Read native master parameters. Supply numeric values or unit strings (94 ms, -3 dB) with dry_run=false to edit."),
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
            case "source" -> object("start_bar bars");
            case "sections" -> array(object("name bars tracks"));
            case "ranges" -> array(object("name start_beat end_beat"));
            case "start_bar","bars","max_iterations" -> Map.of("type","integer","minimum",1);
            case "limiter_index" -> Map.of("type","integer","minimum",0);
            case "beats_per_bar","tolerance_lu" -> Map.of("type","number","exclusiveMinimum",0);
            case "use_source","inline_audio","alias","create_cue_markers","apply_to_bitwig","background","request_host","dry_run","display","pre_fader" -> Map.of("type","boolean");
            case "tracks","refresh_tracks","transpose_tracks" -> array(Map.of("type","integer","minimum",0));
            case "devices","formats","samples","plugins" -> array(Map.of("type","string","minLength",1));
            case "targets" -> array(object("track_index ?device_index"));
            case "candidates" -> array(object("preset_id wav_path ?plugin ?rating ?gate_seconds"));
            case "values" -> Map.of("type","object","additionalProperties",Map.of("type",List.of("number","string")));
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
        return SPECS.stream().map(s->{
            var base=UtilityDeviceTool.tool(s.name,s.description,JsonMapper.shared().writeValueAsString(object(s.fields)),
                a->production.run(s.name,a),logger);
            if(!s.name.equals("music_preview")) return base;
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
