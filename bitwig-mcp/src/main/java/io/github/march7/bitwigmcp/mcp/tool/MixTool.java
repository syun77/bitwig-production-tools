package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.MixSession;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import java.util.*;

public final class MixTool {
    private static final String TEXT="{\"type\":\"string\",\"minLength\":1}";
    private static final String INDEX="{\"type\":\"integer\",\"minimum\":0}";
    private static final String BOOL="{\"type\":\"boolean\"}";
    private static final String NUMBER="{\"type\":\"number\"}";

    public static SyncToolSpecification spec(String op,MixSession session,StructuredLogger logger) {
        String[] fields=switch(op) {
            case "synth_initialize" -> new String[]{"Plan exposed synth settings for init, bass_mono, bass_stereo, lead, chord, pluck, pad or arp. Use batch_apply then batch_revert. Reset groups default true. Check unavailable controls.",
                "project_name","track_index","?device_index","profile","?reset_pitch","?reset_pan","?reset_modulation","?reset_fx","?dry_run"};
            case "track_snapshot" -> new String[]{"Capture track controls, playhead and exposed main-chain parameters. Tracks are arranger indices.","project_name","tracks"};
            case "track_restore" -> new String[]{"Plan restoring a snapshot on the same tracks. Review changes before batch_apply.","snapshot_id"};
            case "batch_plan" -> new String[]{"Preview per-track values from track_snapshot (volume_db, pan, mute, solo, arm, device/index/path). Plan valid 5 minutes.","project_name","changes"};
            case "batch_apply" -> new String[]{"Apply a batch, balance or restore plan with readback and rollback on failure.","plan_id"};
            case "batch_revert" -> new String[]{"Revert a change, preserving conflicting edits.","change_id"};
            case "batch_ab" -> new String[]{"Render A.wav, temporarily apply the plan, render B.wav and restore. Use an existing absolute output directory.","plan_id","start_beat","end_beat","output_directory"};
            case "device_chain_save" -> new String[]{"Save ordered Bitwig device presets into a new directory.","project_name","track_index","directory"};
            case "device_chain_restore" -> new String[]{"Restore a trusted device_chain_save directory onto an empty track.","project_name","track_index","directory"};
            case "sidechain_configure" -> new String[]{"Route source_track_index to an existing native sidechain input. Pre-fader and dry_run default true. Use disconnect=true to clear.","project_name","track_index","device_index","?source_track_index","?disconnect","?pre_fader","?dry_run"};
            case "mix_analyze" -> new String[]{"Render each specified track over the same beats and identify potential spectral masking. allow_partial preserves verified measurements and lists retry_tracks.","project_name","tracks","start_beat","end_beat","?allow_partial"};
            case "mix_balance" -> new String[]{"Analyze and propose a fader plan toward target_lufs (default -20). Review before batch_apply.","project_name","tracks","start_beat","end_beat","?target_lufs"};
            case "spectrum_analyze" -> new String[]{"Measure band energy and estimate fundamental frequency of a steady pitched WAV.","wav_path"};
            case "stereo_analyze" -> new String[]{"Measure stereo side energy and phase correlation of a WAV.","wav_path"};
            default -> throw new IllegalArgumentException(op);
        };
        var properties=new StringJoiner(",");
        var required=new StringJoiner(",");
        var allowed=new HashSet<String>();
        for(int i=1;i<fields.length;i++) {
            String key=fields[i].replace("?","");
            allowed.add(key);
            if(!fields[i].startsWith("?")) required.add("\""+key+"\"");
            String schema=switch(key) {
                case "track_index","device_index","source_track_index" -> INDEX;
                case "reset_pitch","reset_pan","reset_modulation","reset_fx","pre_fader","disconnect","dry_run","allow_partial" -> BOOL;
                case "start_beat","end_beat","target_lufs" -> NUMBER;
                case "tracks" -> "{\"type\":\"array\",\"items\":"+INDEX+",\"uniqueItems\":true,\"minItems\":1,\"maxItems\":32}";
                case "changes" -> """
                    {"type":"array","minItems":1,"maxItems":32,"items":{"type":"object","additionalProperties":false,
                    "required":["track_index","values"],"properties":{"track_index":{"type":"integer","minimum":0},
                    "values":{"type":"object","minProperties":1,"additionalProperties":{"type":"number"}}}}}
                    """;
                default -> TEXT;
            };
            properties.add("\""+key+"\":"+schema);
        }
        return UtilityDeviceTool.tool(op,fields[0],"""
            {"type":"object","additionalProperties":false,"properties":{%s},"required":[%s]}
            """.formatted(properties,required),args->{
                if(!allowed.containsAll(args.keySet())) throw new IllegalArgumentException("Unknown argument");
                return session.run(op,args);
            },logger);
    }
}
