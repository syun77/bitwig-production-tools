package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.bitwig.BitwigApiFacade;
import io.github.march7.bitwigmcp.bitwig.DeviceInventory;
import io.github.march7.bitwigmcp.bitwig.Polymer;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.github.march7.bitwigmcp.mcp.McpErrorHandler;
import io.github.march7.bitwigmcp.features.ArrangementController;
import io.github.march7.bitwigmcp.mcp.McpJson;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import io.github.march7.bitwigmcp.common.data.RemotePageMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static io.github.march7.bitwigmcp.common.validation.ParameterValidator.validateRequiredString;

public final class UtilityDeviceTool {
    private static final Map<String, UUID> MODULATORS = Map.of(
        "macro", UUID.fromString("fe2f9584-cc26-4aef-bb4c-c52299b5b77e"),
        "random", UUID.fromString("bf29a7b0-91dc-4851-8a94-c63f358f3cda"),
        "adsr", UUID.fromString("fad02a39-b88e-48da-9c54-8413ae396264"),
        "expressions", UUID.fromString("dcacb71b-0f1a-4493-8916-bd460eee71d5"),
        "audio_rate", UUID.fromString("8c3b21c1-8e3b-4b5a-89ca-d9c781bdb368"),
        "classic_lfo", UUID.fromString("39f4b136-2946-4ac5-b34c-e5fde1e58fd8"),
        "lfo", UUID.fromString("ad947004-f1d3-40a1-bd15-3ec721ee7c65"),
        "segments", UUID.fromString("f892ec59-fe4f-4e32-8951-ee1fa3e941ad"));

    public static McpServerFeatures.SyncToolSpecification modulators(BitwigApiFacade api, StructuredLogger logger) {
        String operation = "device_modulators";
        return tool(operation, "List live modulation sources on a device, or insert a Bitwig modulator on the device.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list_sources","insert"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "modulator":{"type":"string","description":"macro, random, lfo, classic_lfo, audio_rate, segments, expressions, adsr, or a Bitwig modulator UUID"}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                String action = validateRequiredString(args, "action", operation);
                return switch (action) {
                    case "list_sources" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield api.readModulationSources(track, device, operation);
                    }
                    case "insert" -> {
                        fields(args, operation, "action", "track_index", "device_index", "project_name", "modulator");
                        String name = validateRequiredString(args, "project_name", operation);
                        String modulator = validateRequiredString(args, "modulator", operation);
                        UUID id = MODULATORS.get(modulator);
                        if (id == null) {
                            try {
                                id = UUID.fromString(modulator);
                            } catch (IllegalArgumentException error) {
                                throw invalid(operation, "modulator must be macro, random, lfo, classic_lfo, audio_rate, segments, expressions, adsr, or a Bitwig modulator UUID");
                            }
                            if (!id.toString().equalsIgnoreCase(modulator)) {
                                throw invalid(operation, "Use a complete Bitwig modulator UUID");
                            }
                        }
                        yield api.insertModulator(name, track, device, id, operation);
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification instances(ArrangementController arranger, StructuredLogger logger) {
        String operation = "arrangement_device_modulators";
        return tool(operation, "List or remove individual modulator instances. The arranger track and modulator indices match mseg_curve.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list","delete"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "modulator_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                return switch (validateRequiredString(args, "action", operation)) {
                    case "list" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield arranger.deviceModulators(track, device, null, null);
                    }
                    case "delete" -> {
                        fields(args, operation, "action", "track_index", "device_index", "modulator_index", "project_name");
                        yield arranger.deviceModulators(track, device, index(args, "modulator_index", operation),
                            validateRequiredString(args, "project_name", operation));
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification nativePresetSearch(ArrangementController arranger,
            StructuredLogger logger) {
        String op="native_preset_search";
        return tool(op,"Search installed and user Bitwig .bwpreset files by partial name or native device UUID. "
            + "Use the returned device_uuid and preset key with device_nested_insert. Read only.", """
            {"type":"object","additionalProperties":false,"properties":{
                "query":{"type":"string","minLength":1},"device_uuid":{"type":"string","format":"uuid"},
                "offset":{"type":"integer","minimum":0},"limit":{"type":"integer","minimum":1,"maximum":100}
            },"anyOf":[{"required":["query"]},{"required":["device_uuid"]}]}
            """,args->{
                String query=args.containsKey("query") ? validateRequiredString(args,"query",op) : "";
                UUID device=null;
                if (args.containsKey("device_uuid")) {
                    try { device=UUID.fromString(validateRequiredString(args,"device_uuid",op)); }
                    catch (IllegalArgumentException e) { throw invalid(op,"Invalid device UUID"); }
                }
                if (query.isBlank() && device==null) throw invalid(op,"Supply query or device_uuid");
                int offset=args.containsKey("offset") ? index(args,"offset",op) : 0;
                int limit=args.containsKey("limit") ? index(args,"limit",op) : 20;
                if (limit<1 || limit>100) throw invalid(op,"Use limit 1 to 100");
                return arranger.nativePresetSearch(query,device,offset,limit);
            },logger);
    }

    public static McpServerFeatures.SyncToolSpecification nestedInsert(ArrangementController arranger,
            StructuredLogger logger) {
        String operation = "device_nested_insert";
        return tool(operation, "Insert a native device by UUID into an explicitly named single device chain and verify the result. Optional preset selects a native preset by name or native_preset_search key for the matching UUID.", """
            {"type":"object","additionalProperties":false,"properties":{
              "project_name":{"type":"string","minLength":1},
              "track_index":{"type":"integer","minimum":0},
              "parent_device_index":{"type":"integer","minimum":0},
              "component":{"type":"string","minLength":1,"description":"Chain component from device_chain_list"},
              "device_uuid":{"type":"string","format":"uuid"},
              "preset":{"type":"string","minLength":1,"description":"Exact preset name or unique preset key from native_preset_search"},
              "position":{"type":"string","enum":["start","end"]}
            },"required":["project_name","track_index","parent_device_index","component","device_uuid","position"]}
            """, args -> {
                UUID uuid;
                try {
                    uuid = UUID.fromString(validateRequiredString(args, "device_uuid", operation));
                } catch (IllegalArgumentException e) {
                    throw invalid(operation, "device_uuid must be a UUID");
                }
                String position = validateRequiredString(args, "position", operation);
                if (!Set.of("start", "end").contains(position)) throw invalid(operation, "Choose start or end");
                return arranger.insertNestedDevice(validateRequiredString(args, "project_name", operation),
                    index(args, "track_index", operation), index(args, "parent_device_index", operation),
                    validateRequiredString(args, "component", operation), uuid, position.equals("start"),
                    args.containsKey("preset") ? validateRequiredString(args,"preset",operation) : null);
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification nestedParameters(ArrangementController arranger,
            StructuredLogger logger) {
        String operation = "device_nested_parameters";
        return tool(operation, "List or set the stored base parameters of a native device in an explicitly named single chain.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list","set"]},
              "project_name":{"type":"string","minLength":1},
              "track_index":{"type":"integer","minimum":0},
              "parent_device_index":{"type":"integer","minimum":0},
              "component":{"type":"string","minLength":1},
              "device_index":{"type":"integer","minimum":0,"description":"Index within the nested chain"},
              "values":{"type":"object","minProperties":1,"maxProperties":64,"additionalProperties":{"type":"number"}}
            },"required":["action","track_index","parent_device_index","component","device_index"],
            "if":{"properties":{"action":{"const":"set"}}},"then":{"required":["project_name","values"]},
            "else":{"not":{"anyOf":[{"required":["project_name"]},{"required":["values"]}]}}}
            """, args -> {
                String action = validateRequiredString(args, "action", operation);
                boolean set = action.equals("set");
                if (!set && !action.equals("list")) throw invalid(operation, "Choose list or set");
                String project = set ? validateRequiredString(args, "project_name", operation) : null;
                Map<String, Double> values = new LinkedHashMap<>();
                if (set) {
                    if (!(args.get("values") instanceof Map<?, ?> entries) || entries.isEmpty() || entries.size() > 64) {
                        throw invalid(operation, "Supply 1–64 parameter values");
                    }
                    for (var entry : entries.entrySet()) {
                        if (!(entry.getKey() instanceof String path) || !(entry.getValue() instanceof Number value)
                                || !Double.isFinite(value.doubleValue())) {
                            throw invalid(operation, "Every parameter path must have a finite numeric value");
                        }
                        values.put(path, value.doubleValue());
                    }
                }
                return arranger.nestedDeviceParameters(project, index(args, "track_index", operation),
                    index(args, "parent_device_index", operation), validateRequiredString(args, "component", operation),
                    index(args, "device_index", operation), values);
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification devicePresetPages(ArrangementController arranger,
            StructuredLogger logger) {
        String operation = "device_preset_page_list";
        return tool(operation, "List preset and factory remote-control pages, slots, and resolved parameter targets.", """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0}
            },"required":["track_index","device_index"]}
            """, args -> {
                fields(args, operation, "track_index", "device_index");
                return arranger.listDevicePresetPages(index(args, "track_index", operation),
                    index(args, "device_index", operation));
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification devicePresetPage(ArrangementController arranger,
            StructuredLogger logger, boolean edit) {
        String operation = edit ? "device_preset_page_edit" : "device_preset_page_create";
        String description = edit
            ? "Replace or fill only the specified slots on an existing preset-saved remote control page."
            : "Create a named, preset-saved remote control page with mappings to a native device or its native descendants.";
        return tool(operation, description, """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "page_name":{"type":"string","minLength":1,"maxLength":64},
              "mappings":{"type":"array","minItems":1,"maxItems":8,"items":{
                "type":"object","additionalProperties":false,"properties":{
                  "slot":{"type":"integer","minimum":0,"maximum":7},
                  "label":{"type":"string","minLength":1,"maxLength":32},
                  "parameter":{"type":"string","minLength":1},
                  "target_device_uuid":{"type":"string","description":"Optional UUID of a unique native descendant"}
                },"required":["slot","label","parameter"]
              }}
            },"required":["track_index","device_index","project_name","page_name","mappings"]}
            """, args -> {
                if (!(args.get("mappings") instanceof List<?> rows) || rows.isEmpty() || rows.size() > 8) {
                    throw invalid(operation, "Supply one to eight mappings");
                }
                List<RemotePageMapping> mappings = new ArrayList<>();
                var used = new java.util.HashSet<Integer>();
                for (Object row : rows) {
                    if (!(row instanceof Map<?, ?> fields) || !(fields.get("slot") instanceof Number slot)
                            || !(fields.get("label") instanceof String label) || label.isBlank() || label.length() > 32
                            || !(fields.get("parameter") instanceof String parameter) || parameter.isBlank()) {
                        throw invalid(operation, "Invalid remote-control mapping");
                    }
                    int i = slot.intValue();
                    if (slot.doubleValue() != i || i < 0 || i > 7 || !used.add(i)) {
                        throw invalid(operation, "Remote-control slots must be unique integers from 0 to 7");
                    }
                    UUID uuid = null;
                    if (fields.containsKey("target_device_uuid")) {
                        try {
                            uuid = UUID.fromString(String.valueOf(fields.get("target_device_uuid")));
                        } catch (IllegalArgumentException e) {
                            throw invalid(operation, "Invalid target_device_uuid");
                        }
                    }
                    mappings.add(new RemotePageMapping(i, label, parameter, uuid));
                }
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                String project = validateRequiredString(args, "project_name", operation);
                String page = validateRequiredString(args, "page_name", operation);
                if (page.length() > 64) throw invalid(operation, "page_name must be at most 64 characters");
                return edit ? arranger.editDevicePresetPage(track, device, project, page, mappings)
                    : arranger.createDevicePresetPage(track, device, project, page, mappings);
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification inventory(PresetIndex presets, StructuredLogger logger) {
        String op = "plugin_inventory";
        return tool(op, "List local macOS factory devices and plug-ins, Bitwig index evidence, IDs and preset search support. No browser or plug-in loading.", """
            {"type":"object","additionalProperties":false,"properties":{
              "query":{"type":"string","maxLength":256},
              "format":{"type":"string","enum":["bitwig","vst3","clap","vst2"]},
              "offset":{"type":"integer","minimum":0},
              "limit":{"type":"integer","minimum":1,"maximum":256}
            }}
            """, args -> {
                int limit = args.containsKey("limit") ? index(args, "limit", op) : 64;
                if (limit < 1 || limit > 256) throw invalid(op, "limit must be 1–256");
                return DeviceInventory.local().search((String) args.getOrDefault("query", ""),
                    (String) args.get("format"), args.containsKey("offset") ? index(args, "offset", op) : 0, limit, presets);
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification selectTrack(BitwigApiFacade api, StructuredLogger logger) {
        String op = "track_select";
        return tool(op, "Select a list_tracks index in the editor and confirm its channel ID.", """
            {"type":"object","additionalProperties":false,"properties":{
              "project_name":{"type":"string","minLength":1},"track_index":{"type":"integer","minimum":0}
            },"required":["track_index","project_name"]}
            """, args -> api.selectTrack(validateRequiredString(args, "project_name", op), index(args, "track_index", op)), logger);
    }

    public static McpServerFeatures.SyncToolSpecification nativeParameters(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        return parameterTool(api, arranger, logger, false);
    }

    public static McpServerFeatures.SyncToolSpecification polymerParameters(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        return parameterTool(api, arranger, logger, true);
    }

    private static McpServerFeatures.SyncToolSpecification parameterTool(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger, boolean polymer) {
        String op = polymer ? "polymer_parameters" : "native_device_parameters";
        return tool(op, polymer
            ? "List or set Polymer main-chain, Grid, modulator and internal FX controls. Indexed values accept unique labels or choice IDs. List returns modules with choices and control paths, sources and routes for polymer_patch. List first, then use exact returned paths and project_name while stopped. Numeric native values or explicit units. One verified undo step."
            : "List Bitwig native main-chain parameters or edit base values in one verified undo step. Explicit strings such as 94 ms, 1.2 kHz and -3 dB override unit. Automated parameters are protected.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list","set"]},
              "project_name":{"type":"string","minLength":1},
              "track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
              "unit":{"type":"string","enum":["native","display"]},
              "verify":{"type":"boolean","const":true},
              "values":{"type":"object","minProperties":1,"maxProperties":64,"additionalProperties":{"type":["number","string"]}}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", op);
                int device = index(args, "device_index", op);
                if ("list".equals(args.get("action"))) {
                    fields(args, op, "action", "track_index", "device_index");
                    return polymer ? arranger.polymerParameters(null, track, device, Map.of(), false)
                        : arranger.nativeParameters(null, track, device, Map.of(), false);
                }
                String project = validateRequiredString(args, "project_name", op);
                if (!"set".equals(args.get("action")) || !(args.get("values") instanceof Map<?,?> raw)
                        || raw.isEmpty() || raw.size() > 64 || !Set.of("native","display").contains(args.getOrDefault("unit","native"))
                        || !Boolean.TRUE.equals(args.getOrDefault("verify",true))) throw invalid(op, "Invalid native edit");
                Map<String,Object> values = new LinkedHashMap<>();
                for (var entry : raw.entrySet()) {
                    if (!(entry.getKey() instanceof String key) || key.isBlank() || !(entry.getValue() instanceof String || entry.getValue() instanceof Number n && Double.isFinite(n.doubleValue()))) throw invalid(op, "Supply finite values by path");
                    values.put(key, entry.getValue());
                }
                if (api.synthWriteBlocked()) throw invalid(op, "Stop transport, recording and automation write before editing");
                boolean display = "display".equals(args.get("unit"));
                return polymer ? arranger.polymerParameters(project, track, device, values, display)
                    : arranger.nativeParameters(project, track, device, values, display);
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification mixerInspect(BitwigApiFacade api, StructuredLogger logger) {
        String op = "mixer_inspect";
        return tool(op, "Read mixer values in one controller task using list_tracks indices. No launcher or parameter scans.", """
            {"type":"object","additionalProperties":false,"required":["project_name"],"properties":{
              "project_name":{"type":"string","minLength":1},
              "tracks":{"oneOf":[{"const":"all"},{"type":"array","minItems":1,"uniqueItems":true,"items":{"type":"integer","minimum":0}}]},
              "include_devices":{"type":"boolean","default":true},"include_sends":{"type":"boolean","default":false}
            }}
            """, args -> {
                String project = validateRequiredString(args,"project_name",op);
                var indices = new ArrayList<Integer>();
                Object tracks = args.getOrDefault("tracks","all");
                if (!"all".equals(tracks)) {
                    if (!(tracks instanceof List<?> list) || list.isEmpty()) throw invalid(op,"Supply all or track indices");
                    for (Object item : list) {
                        if (!(item instanceof Integer i) || i < 0 || indices.contains(i))
                            throw invalid(op,"Expected unique nonnegative indices");
                        indices.add(i);
                    }
                }
                if (!(args.getOrDefault("include_devices",true) instanceof Boolean devices)
                        || !(args.getOrDefault("include_sends",false) instanceof Boolean sends))
                    throw invalid(op,"Expected boolean options");
                return api.mixerInspect(project,indices,devices,sends);
            },logger);
    }

    private record Insert(String format, String id, String name) {}

    private static Insert resolveInsert(Map<?,?> args, DeviceInventory inventory) {
        String op = "device_insert";
        String format = args.get("format") instanceof String f ? f : null;
        if (args.containsKey("name")) {
            if (args.containsKey("id") || args.containsKey("expected_name") || !(args.get("name") instanceof String name))
                throw invalid(op, "Use name or format/id/expected_name, not both");
            var device = inventory.resolve(name, format);
            return new Insert(device.format(), device.id(), device.name());
        }
        if (format == null || !(args.get("expected_name") instanceof String name) || name.isBlank()
                || args.get("id") == null) throw invalid(op, "Supply name or format/id/expected_name");
        String id = args.get("id").toString();
        boolean valid = switch (format) {
            case "bitwig" -> id.matches("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
            case "vst3" -> id.matches("(?i)[0-9a-f]{32}");
            case "clap" -> id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,254}");
            case "vst2" -> id.matches("-?[0-9]{1,10}") && Long.parseLong(id) >= Integer.MIN_VALUE
                && Long.parseLong(id) <= Integer.MAX_VALUE;
            default -> false;
        };
        if (!valid) throw invalid(op, "The ID does not match the chosen device format");
        return new Insert(format, id, name);
    }

    public static McpServerFeatures.SyncToolSpecification deviceInsert(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String op = "device_insert";
        String spec = """
            "format":{"type":"string","enum":["bitwig","vst3","clap","vst2"]},
            "name":{"type":"string","minLength":1},
            "id":{"type":["string","integer"]},"expected_name":{"type":"string","minLength":1}
            """;
        return tool(op, "Insert by exact name or format/id/expected_name on an arranger track without selecting it. Optional devices array preserves order. wait_ready checks external mappings after insertion. If ready=false inspect again, do not reinsert.", """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0},"project_name":{"type":"string","minLength":1},
              "position":{"type":"string","enum":["start","end"]},%s,
              "wait_ready":{"type":"boolean","default":false},
              "timeout_ms":{"type":"integer","minimum":1,"maximum":60000,"default":15000},
              "devices":{"type":"array","minItems":1,"maxItems":16,"items":{
                "type":"object","additionalProperties":false,"properties":{%s}}}
            },"required":["track_index","project_name"]}
            """.formatted(spec, spec), args -> {
                String project = validateRequiredString(args, "project_name", op);
                int track = index(args, "track_index", op);
                Object position = args.getOrDefault("position","end");
                if (!Set.of("start","end").contains(position)) throw invalid(op,"Choose start or end");
                boolean start = position.equals("start");
                boolean batch = args.containsKey("devices");
                if (!(args.getOrDefault("wait_ready", false) instanceof Boolean wait))
                    throw invalid(op, "Expected boolean wait_ready");
                int timeout = args.containsKey("timeout_ms") ? index(args,"timeout_ms",op) : 15000;
                if (timeout < 1 || timeout > 60000 || (!wait && args.containsKey("timeout_ms")))
                    throw invalid(op, "timeout_ms requires wait_ready=true and 1–60000 ms");
                if (batch && !Set.of("project_name","track_index","position","devices","wait_ready","timeout_ms").containsAll(args.keySet()))
                    throw invalid(op, "Cannot combine devices with single-device fields");
                if (!(args.getOrDefault("devices",List.of(args)) instanceof List<?> list) || list.isEmpty() || list.size() > 16)
                    throw invalid(op, "Supply 1–16 devices");
                List<Insert> plan = new ArrayList<>();
                DeviceInventory inventory = null;
                for (Object item : list) {
                    if (!(item instanceof Map<?,?> row)) throw invalid(op, "Expected a device object");
                    if (row.containsKey("name") && inventory == null) inventory = DeviceInventory.local();
                    plan.add(resolveInsert(row, inventory));
                }
                List<String> completed = new ArrayList<>();
                Map<String,Object> last = Map.of();
                synchronized (api) {
                    for (var entry : start ? plan.reversed() : plan) {
                        try {
                            last = api.insertAtCursor(project, track, entry.format(), entry.id(), entry.name(),
                                start, false, arranger::deviceChains, op);
                            if (start) completed.addFirst(entry.name());
                            else completed.add(entry.name());
                        } catch (BitwigApiException failure) {
                            if (!batch) throw failure;
                            throw new BitwigApiException(failure.getErrorCode(), op,
                                "Verified " + completed + ". Inspect device_chain_list before retrying " + entry.name()
                                    + ": " + failure.getMessage());
                        }
                    }
                    Map<String,Object> result = batch ? Map.of("track_index",track,"verified",true,
                        "inserted",completed,"chain",last.get("chain")) : last;
                    if (!wait) return result;
                    long begin = System.nanoTime();
                    long deadline = begin + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeout);
                    int first = start ? 0 : (int)last.get("device_index") + 1 - plan.size();
                    var checks = new ArrayList<Map<String,Object>>();
                    for (var entry : plan) {
                        int device = first + checks.size();
                        checks.add(entry.format().equals("bitwig") ? Map.of("device_index",device,"ready",true)
                            : arranger.awaitPlugin(project,track,device,entry.format()+":"+entry.id(),deadline));
                    }
                    var response = new LinkedHashMap<>(result);
                    response.put("ready",checks.stream().allMatch(row -> Boolean.TRUE.equals(row.get("ready"))));
                    response.put("readiness",checks);
                    response.put("wait_ms",(System.nanoTime()-begin)/1_000_000);
                    return response;
                }
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification polymerCurve(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String op="polymer_curve";
        return tool(op,"List Scrawl nodes or replace the waveform. Supply a listed Scrawl module path, "
            + "optional Instrument Layer index, and for set, project_name and ordered [phase,amplitude] pairs "
            + "starting at phase 0, up to 1, amplitude -1 to 1. Optional third entry is bend [-1,1], default 0. Repeat an interior phase for a vertical edge.", """
            {"type":"object","additionalProperties":false,"required":["track_index","device_index","action","module"],
             "properties":{"track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
             "layer_index":{"type":"integer","minimum":0},"project_name":{"type":"string","minLength":1},
             "action":{"type":"string","enum":["list","set"]},"module":{"type":"string"},
             "points":{"type":"array","minItems":2,"maxItems":256,"items":{"type":"array","minItems":2,"maxItems":3,
             "items":{"type":"number","minimum":-1,"maximum":1}}}}}
            """,args->{
                int track=index(args,"track_index",op), device=index(args,"device_index",op);
                Integer layer=args.containsKey("layer_index") ? index(args,"layer_index",op) : null;
                String path=validateRequiredString(args,"module",op);
                int required=layer==null ? 4 : 5;
                if ("list".equals(args.get("action")) && args.size()==required)
                    return arranger.polymerCurve(null,track,device,layer,path,null);
                if (!"set".equals(args.get("action")) || args.size()!=required+2 ||
                        !(args.get("points") instanceof List<?> points) || api.synthWriteBlocked())
                    throw invalid(op,"Stop transport and supply points and project_name for set");
                return arranger.polymerCurve(validateRequiredString(args,"project_name",op),track,device,layer,path,points);
            },logger);
    }

    public static McpServerFeatures.SyncToolSpecification polymerLayer(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String op="polymer_layer";
        return tool(op, "Edit the first Polymer device in a specified Instrument Layer slot (zero-based). "
            + "List paths first. Set native values, units or labels. Modulator appends source adsr or lfo. "
            + "Other actions use polymer_patch paths and depths within this layer. Writes require project_name and stopped transport.", """
            {"type":"object","additionalProperties":false,"required":["track_index","device_index","layer_index","action"],
             "properties":{"track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
             "layer_index":{"type":"integer","minimum":0},"project_name":{"type":"string","minLength":1},
             "action":{"enum":["list","set","modulator","swap","route","wavetable","unison_model","phase_mode"]},
             "values":{"type":"object","minProperties":1,"maxProperties":64,"additionalProperties":{"type":["number","string"]}},
             "source":{"type":"string"},"target":{"type":"string"},"amount":{"type":"number","minimum":-1,"maximum":1}}}
            """, args -> {
                int track=index(args,"track_index",op), device=index(args,"device_index",op), layer=index(args,"layer_index",op);
                String action=validateRequiredString(args,"action",op);
                if ("list".equals(action)) {
                    fields(args,op,"track_index","device_index","layer_index","action");
                    return arranger.polymerLayer(null,track,device,layer,action,Map.of(),null,null,0);
                }
                String project=validateRequiredString(args,"project_name",op);
                if (api.synthWriteBlocked()) throw invalid(op,"Stop transport, recording and automation write");
                Map<String,Object> values=new LinkedHashMap<>();
                String source=null,target=null;
                double amount=0;
                if ("set".equals(action)) {
                    if (args.size()!=6 || !(args.get("values") instanceof Map<?,?> raw) || raw.isEmpty() || raw.size()>64)
                        throw invalid(op,"Supply 1 to 64 values");
                    for (var entry:raw.entrySet()) {
                        if (!(entry.getKey() instanceof String key) || key.isBlank() ||
                            !(entry.getValue() instanceof String || entry.getValue() instanceof Number n && Double.isFinite(n.doubleValue())))
                            throw invalid(op,"Supply finite values by path");
                        values.put(key,entry.getValue());
                    }
                } else {
                    source=validateRequiredString(args,"source",op);
                    if ("modulator".equals(action)) {
                        if (args.size()!=6 || !Set.of("adsr","lfo").contains(source)) throw invalid(op,"Use adsr or lfo");
                    } else {
                        target=validateRequiredString(args,"target",op);
                        if ("route".equals(action)) {
                            if (args.size()!=8 || !(args.get("amount") instanceof Number n)
                                || !Double.isFinite(n.doubleValue()) || Math.abs(n.doubleValue())>1) throw invalid(op,"Supply depth in [-1,1]");
                            amount=n.doubleValue();
                        } else if (args.size()!=7 || !Set.of("swap","wavetable","unison_model","phase_mode").contains(action))
                            throw invalid(op,"Invalid layer action");
                    }
                }
                return arranger.polymerLayer(project,track,device,layer,action,values,source,target,amount);
            },logger);
    }

    public static McpServerFeatures.SyncToolSpecification polymerPatch(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String op = "polymer_patch";
        return tool(op, "Use polymer_parameters list first. Swap an oscillator/filter (source=module path, target=choice; re-list afterwards) or route modulation (source=source path, target=decimal parameter path, amount=signed depth, 0 removes). wavetable loads an absolute .wt or .wav target on the listed Wavetable module. unison_model and phase_mode take a Wavetable module and a listed choice. convert_to_grid requires confirm=true and replaces Polymer. After conversion, grid_add_oscillator takes the original filter module path as source and Sawtooth as target to mix in a new oscillator.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["swap","route","wavetable","unison_model","phase_mode","grid_add_oscillator","convert_to_grid"]},"confirm":{"type":"boolean","const":true},"project_name":{"type":"string","minLength":1},
              "track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
              "source":{"type":"string","minLength":1},"target":{"type":"string","minLength":1},
              "amount":{"type":"number","minimum":-1,"maximum":1}
            },"required":["action","project_name","track_index","device_index"],
              "oneOf":[{"properties":{"action":{"const":"convert_to_grid"}},"required":["confirm"]},
                       {"properties":{"action":{"enum":["swap","wavetable","unison_model","phase_mode","grid_add_oscillator"]}},"required":["source","target"]},
                       {"properties":{"action":{"const":"route"}},"required":["source","target","amount"]}]}
            """, args -> {
                String action = validateRequiredString(args,"action",op);
                String project = validateRequiredString(args,"project_name",op);
                boolean convert = "convert_to_grid".equals(action);
                String source = convert ? null : validateRequiredString(args,"source",op);
                String target = convert ? null : validateRequiredString(args,"target",op);
                int track = index(args,"track_index",op);
                int device = index(args,"device_index",op);
                double amount = 0;
                if ("route".equals(action)) {
                    if (args.size()!=7 || !(args.get("amount") instanceof Number n)
                            || !Double.isFinite(n.doubleValue()) || Math.abs(n.doubleValue())>1)
                        throw invalid(op,"Supply amount in [-1,1]");
                    amount = n.doubleValue();
                } else if (convert) {
                    if (args.size()!=5 || !Boolean.TRUE.equals(args.get("confirm"))) throw invalid(op,"Confirm conversion with confirm=true");
                } else if (!Set.of("swap","wavetable","unison_model","phase_mode","grid_add_oscillator").contains(action) || args.size()!=6) throw invalid(op,"Invalid patch action");
                if (api.synthWriteBlocked()) throw invalid(op,"Stop transport, recording and automation write");
                return arranger.polymerPatch(project,track,device,action,source,target,amount);
            },logger);
    }

    public static McpServerFeatures.SyncToolSpecification polymerInsert(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String operation = "polymer_insert";
        return tool(operation, "Insert native Polymer at the start of the selected empty instrument track and verify its arranger chain.", """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0,"description":"Arranger index of the selected empty instrument track"},
              "project_name":{"type":"string","minLength":1}
            },"required":["track_index","project_name"]}
            """, args -> api.insertAtCursor(validateRequiredString(args, "project_name", operation),
                index(args, "track_index", operation), "bitwig", Polymer.ID, "Polymer", true, true,
                arranger::deviceChains, operation), logger);
    }

    public static McpServerFeatures.SyncToolSpecification phase4Insert(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String operation = "phase4_insert";
        return tool(operation, "Insert native Phase-4 at the start of the selected empty instrument track and verify its arranger chain.", """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0,"description":"Arranger index of the selected empty instrument track"},
              "project_name":{"type":"string","minLength":1}
            },"required":["track_index","project_name"]}
            """, args -> api.insertAtCursor(validateRequiredString(args, "project_name", operation),
                index(args, "track_index", operation), "bitwig", "252723bf-68a6-4ee6-81f8-95ba4d0fb467", "Phase-4", true, true,
                arranger::deviceChains, operation), logger);
    }

    public static McpServerFeatures.SyncToolSpecification fm4Patch(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        return phasePatch(api,arranger,logger,"fm4_patch");
    }

    @FunctionalInterface
    private interface PatchCall {
        Map<String,Object> run(String project,int track,int device,String action,Map<String,?> values,
                String source,String target,double amount);
    }

    public static McpServerFeatures.SyncToolSpecification phasePatch(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger, String op) {
        boolean fm = op.equals("fm4_patch");
        boolean basic = fm || op.equals("polysynth_patch");
        PatchCall edit = fm ? arranger::fm4Patch : (project,t,d,action,values,source,target,amount) ->
            arranger.phasePatch(op,project,t,d,action,values,source,target,amount);
        boolean grid = op.equals("grid_patch");
        String extra = basic ? "" : grid ? ",\"layer\",\"add\",\"connect\",\"wavetable\",\"modulator\"" : ",\"audio_rate\",\"modulator\"";
        String label = fm ? "FM-4" : basic ? "Polysynth" : op.equals("grid_patch") ? "Poly Grid" : "Phase-4";
        return tool(op, "List "+label+" voices, modulator controls, native FX, sources and routes. "
            + "Use listed paths for set (native values or units), route (signed depth ±1, Phase-4 FILTER_FREQ and Polysynth F1FREQ ±96 semitones, PITCH_MOD_n ±48, NUMERATOR_n ±99, PHASE_1..4 ±360 degrees, OP ratio up to its span, zero removes), "
            + "stack (voices 1..16), polyphony (voices 1..64), or mode (module path as source, polyphonic boolean). Writes require project_name and stopped transport." + (basic ? "" : " Modulator: source=stack_spread, adsr, random, macro or audio_rate, target=append." + (grid ? " Layer: append using target=next zero-based layer number. Grid add: source=module type, target=x,y. Connect listed output to input. Wavetable: source=module, target=absolute file." : " Audio_rate: source=Poly Grid, target=Audio Rate module in sibling Phase-4.")), """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"enum":["list","set","route","stack","polyphony","mode"%s],"type":"string"},
              "track_index":{"type":"integer","minimum":0},"device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "values":{"type":"object","minProperties":1,"maxProperties":64,"additionalProperties":{"type":["number","string"]}},
              "voices":{"type":"integer","minimum":1,"maximum":64},"polyphonic":{"type":"boolean"},
              "source":{"type":"string"},"target":{"type":"string"},
              "amount":{"type":"number","minimum":-360,"maximum":360}
            },"required":["action","track_index","device_index"]}
            """.formatted(extra), args -> {
                int t = index(args,"track_index",op), d = index(args,"device_index",op);
                String action = validateRequiredString(args,"action",op);
                if ("list".equals(action)) {
                    fields(args,op,"action","track_index","device_index");
                    return edit.run(null,t,d,action,Map.of(),null,null,0);
                }
                String project = validateRequiredString(args,"project_name",op);
                if (api.synthWriteBlocked()) throw invalid(op,"Stop transport, recording and automation write");
                if (grid && "layer".equals(action)) {
                    fields(args,op,"action","track_index","device_index","project_name","target");
                    return edit.run(project,t,d,action,Map.of(),null,validateRequiredString(args,"target",op),0);
                }
                if (!basic && ("modulator".equals(action) || (grid ? Set.of("add","connect","wavetable").contains(action) : "audio_rate".equals(action)))) {
                    fields(args,op,"action","track_index","device_index","project_name","source","target");
                    return edit.run(project,t,d,action,Map.of(),validateRequiredString(args,"source",op),
                        validateRequiredString(args,"target",op),0);
                }
                return switch (action) {
                    case "mode" -> {
                        fields(args,op,"action","track_index","device_index","project_name","source","polyphonic");
                        if (!(args.get("polyphonic") instanceof Boolean poly)) throw invalid(op,"Use true or false");
                        yield edit.run(project,t,d,action,Map.of(),validateRequiredString(args,"source",op),
                            null,poly ? 1 : 0);
                    }
                    case "stack", "polyphony" -> {
                        fields(args,op,"action","track_index","device_index","project_name","voices");
                        int voices = index(args,"voices",op);
                        if (voices<1 || voices>("stack".equals(action) ? 16 : 64)) throw invalid(op,"Voice count out of range");
                        yield edit.run(project,t,d,action,Map.of(),null,null,voices);
                    }
                    case "route" -> {
                        fields(args,op,"action","track_index","device_index","project_name","source","target","amount");
                        if (!(args.get("amount") instanceof Number n) || !Double.isFinite(n.doubleValue())
                                || Math.abs(n.doubleValue()) > ("phase4_patch".equals(op) ? Math.max(1,
                                    io.github.march7.bitwigmcp.bitwig.PhaseStack.limit(String.valueOf(args.get("target")))) :
                                    "polysynth_patch".equals(op) && "CONTENTS/F1FREQ".equals(args.get("target")) ? 96 :
                                    String.valueOf(args.get("target")).matches(
                                    fm ? "CONTENTS/OP[1-4]_RATIO" : "CONTENTS/PHASE_[1-4]") ? 360 : 1)) throw invalid(op,"Invalid depth");
                        yield edit.run(project,t,d,action,Map.of(),validateRequiredString(args,"source",op),
                            validateRequiredString(args,"target",op),n.doubleValue());
                    }
                    case "set" -> {
                        fields(args,op,"action","track_index","device_index","project_name","values");
                        if (!(args.get("values") instanceof Map<?,?> raw) || raw.isEmpty() || raw.size()>64)
                            throw invalid(op,"Supply 1 to 64 values");
                        var values = new LinkedHashMap<String,Object>();
                        for (var entry : raw.entrySet()) {
                            if (!(entry.getKey() instanceof String key) || key.isBlank()
                                    || !(entry.getValue() instanceof String || entry.getValue() instanceof Number n
                                    && Double.isFinite(n.doubleValue()))) throw invalid(op,"Invalid value");
                            values.put(key,entry.getValue());
                        }
                        yield edit.run(project,t,d,action,values,null,null,0);
                    }
                    default -> throw invalid(op,"Unknown action");
                };
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification fm4Insert(BitwigApiFacade api,
            ArrangementController arranger, StructuredLogger logger) {
        String operation = "fm4_insert";
        return tool(operation, "Insert native FM-4 at the start of the selected empty instrument track and verify its arranger chain.", """
            {"type":"object","additionalProperties":false,"properties":{
              "track_index":{"type":"integer","minimum":0,"description":"Arranger index of the selected empty instrument track"},
              "project_name":{"type":"string","minLength":1}
            },"required":["track_index","project_name"]}
            """, args -> api.insertFm4AtCursorStart(validateRequiredString(args, "project_name", operation),
                index(args, "track_index", operation), arranger::deviceChains, operation), logger);
    }

    public static McpServerFeatures.SyncToolSpecification fm4Modulation(ArrangementController arranger,
            StructuredLogger logger, boolean adsr) {
        String operation = adsr ? "fm4_adsr" : "fm4_velocity";
        String source = adsr ? "ADSR" : "Expressions Velocity";
        String schema = """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":[%s]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "modulator_index":{"type":"integer","minimum":0,"description":"Specify the instance when several are present"},
              "operator":{"type":"integer","minimum":1,"maximum":4},
              "amount":{"type":"number","minimum":-1,"maximum":1,"description":"Signed modulation depth. Zero removes the route."},
              "project_name":{"type":"string","minLength":1}%s
            },"required":["action","track_index","device_index"]}
            """.formatted(adsr ? "\"list\",\"set\",\"configure\"" : "\"list\",\"set\"",
                adsr ? ",\"values\":{\"type\":\"object\",\"minProperties\":1,\"maxProperties\":5,\"additionalProperties\":{\"type\":\"number\"}}" : "");
        return tool(operation, "List " + source + " routes, or set or remove a route to FM-4 operator Mod."
                + (adsr ? " Configure ADSR using the native values reported by list." : ""), schema, args -> {
            int track = index(args, "track_index", operation);
            int device = index(args, "device_index", operation);
            Integer modulator = args.containsKey("modulator_index") ? index(args, "modulator_index", operation) : null;
            int baseFields = modulator == null ? 3 : 4;
            return switch (validateRequiredString(args, "action", operation)) {
                case "list" -> {
                    if (args.size() != baseFields) throw invalid(operation, "list accepts only device and optional modulator indices");
                    yield adsr ? arranger.fm4Adsr(track, device, modulator, null, null, Map.of(), null)
                        : arranger.fm4Velocity(track, device, modulator, null, null, null);
                }
                case "set" -> {
                    int operator = index(args, "operator", operation);
                    if (args.size() != baseFields + 3 || operator < 1 || operator > 4
                            || !(args.get("amount") instanceof Number amount)
                            || !Double.isFinite(amount.doubleValue()) || Math.abs(amount.doubleValue()) > 1) {
                        throw invalid(operation, "Supply operator 1–4 and a finite amount from -1 to 1");
                    }
                    String project = validateRequiredString(args, "project_name", operation);
                    yield adsr ? arranger.fm4Adsr(track, device, modulator, operator, amount.doubleValue(), Map.of(), project)
                        : arranger.fm4Velocity(track, device, modulator, operator, amount.doubleValue(), project);
                }
                case "configure" -> {
                    if (!adsr || args.size() != baseFields + 2 || !(args.get("values") instanceof Map<?, ?> entries)
                            || entries.isEmpty() || entries.size() > 5) {
                        throw invalid(operation, "Supply one to five ADSR values");
                    }
                    Map<String, Double> values = new LinkedHashMap<>();
                    for (var entry : entries.entrySet()) {
                        if (!(entry.getKey() instanceof String key) || !(entry.getValue() instanceof Number value)
                                || !Double.isFinite(value.doubleValue())) {
                            throw invalid(operation, "Every envelope parameter must have a finite numeric value");
                        }
                        values.put(key, value.doubleValue());
                    }
                    yield arranger.fm4Adsr(track, device, modulator, null, null, values,
                        validateRequiredString(args, "project_name", operation));
                }
                default -> throw invalid(operation, "Unknown action");
            };
        }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification fm4Parameters(ArrangementController arranger, StructuredLogger logger) {
        String operation = "fm4_parameters";
        return tool(operation, "List FM-4 base parameters or set several by path in one undoable edit. Values use native units.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list","set"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "values":{"type":"object","minProperties":1,"maxProperties":64,"additionalProperties":{"type":"number"},
                "description":"Map of parameter paths to values in the native units returned by list"},
              "project_name":{"type":"string","minLength":1}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                return switch (validateRequiredString(args, "action", operation)) {
                    case "list" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield arranger.fm4Parameters(track, device, Map.of(), null);
                    }
                    case "set" -> {
                        fields(args, operation, "action", "track_index", "device_index", "values", "project_name");
                        if (!(args.get("values") instanceof Map<?, ?> entries) || entries.isEmpty() || entries.size() > 64) {
                            throw invalid(operation, "Supply 1–64 parameter values");
                        }
                        Map<String, Double> values = new LinkedHashMap<>();
                        for (var entry : entries.entrySet()) {
                            if (!(entry.getKey() instanceof String path) || !(entry.getValue() instanceof Number value)
                                    || !Double.isFinite(value.doubleValue())) {
                                throw invalid(operation, "Every parameter path must have a finite numeric value");
                            }
                            values.put(path, value.doubleValue());
                        }
                        yield arranger.fm4Parameters(track, device, values,
                            validateRequiredString(args, "project_name", operation));
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification fm4Matrix(ArrangementController arranger, StructuredLogger logger) {
        String operation = "fm4_matrix";
        return tool(operation, "Read FM-4 matrix amounts or set one source-to-destination cell on an arranger track.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["list","get","set"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "source":{"type":"string","enum":["OP1","OP2","OP3","OP4","noise"]},
              "destination":{"type":"integer","minimum":1,"maximum":4,"description":"Destination operator number"},
              "amount":{"type":"number","minimum":0,"maximum":1,"description":"Normalized matrix amount"},
              "project_name":{"type":"string","minLength":1}
            },"required":["action","track_index","device_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                int device = index(args, "device_index", operation);
                String action = validateRequiredString(args, "action", operation);
                if (action.equals("list")) {
                    fields(args, operation, "action", "track_index", "device_index");
                    return arranger.fm4Matrix(track, device, null, null, null, null);
                }
                switch (action) {
                    case "get" -> fields(args, operation, "action", "track_index", "device_index", "source", "destination");
                    case "set" -> fields(args, operation, "action", "track_index", "device_index", "source", "destination",
                        "amount", "project_name");
                    default -> throw invalid(operation, "Unknown action");
                }
                String source = validateRequiredString(args, "source", operation);
                int destination = index(args, "destination", operation);
                if (!Set.of("OP1", "OP2", "OP3", "OP4", "noise").contains(source) || destination < 1 || destination > 4) {
                    throw invalid(operation, "Choose a valid source and destination operator 1–4");
                }
                if (action.equals("get")) {
                    return arranger.fm4Matrix(track, device, source, destination, null, null);
                }
                if (!(args.get("amount") instanceof Number amount)
                        || !Double.isFinite(amount.doubleValue()) || amount.doubleValue() < 0 || amount.doubleValue() > 1) {
                    throw invalid(operation, "amount must be a normalized number from 0 to 1");
                }
                return arranger.fm4Matrix(track, device, source, destination, amount.floatValue(),
                    validateRequiredString(args, "project_name", operation));
            }, logger);
    }

    public static McpServerFeatures.SyncToolSpecification utility(BitwigApiFacade api, StructuredLogger logger) {
        String operation = "utility_device";
        return tool(operation, "Insert Bitwig Tool, Tuner, or Sampler at the end of a track's device chain, or read a Tuner's live pitch.", """
            {"type":"object","additionalProperties":false,"properties":{
              "action":{"type":"string","enum":["insert","read_tuner"]},
              "track_index":{"type":"integer","minimum":0},
              "device_index":{"type":"integer","minimum":0},
              "project_name":{"type":"string","minLength":1},
              "utility":{"type":"string","enum":["tool","tuner","sampler"]}
            },"required":["action","track_index"]}
            """, args -> {
                int track = index(args, "track_index", operation);
                String action = validateRequiredString(args, "action", operation);
                return switch (action) {
                    case "insert" -> {
                        fields(args, operation, "action", "track_index", "project_name", "utility");
                        String name = validateRequiredString(args, "project_name", operation);
                        String utility = validateRequiredString(args, "utility", operation);
                        if (!Set.of("tool", "tuner", "sampler").contains(utility)) throw invalid(operation, "Choose tool, tuner, or sampler");
                        yield api.insertUtility(name, track, utility, operation);
                    }
                    case "read_tuner" -> {
                        fields(args, operation, "action", "track_index", "device_index");
                        yield api.readTuner(track, index(args, "device_index", operation), operation);
                    }
                    default -> throw invalid(operation, "Unknown action");
                };
            }, logger);
    }

    static McpServerFeatures.SyncToolSpecification tool(String operation, String description, String schema,
            Function<Map<String, Object>, Map<String, Object>> handler, StructuredLogger logger) {
        var tool = McpSchema.Tool.builder().name(operation).description(description)
            .inputSchema(McpJson.MAPPER, schema).build();
        return McpServerFeatures.SyncToolSpecification.builder().tool(tool)
            .callHandler((exchange, request) -> McpErrorHandler.executeWithErrorHandling(operation, logger,
                () -> handler.apply(request.arguments() == null ? Map.of() : request.arguments()))).build();
    }

    static int index(Map<String, Object> args, String field, String operation) {
        if (args.get(field) instanceof Number number) {
            double value = number.doubleValue();
            if (value == Math.rint(value) && value >= 0 && value <= Integer.MAX_VALUE) return (int) value;
        }
        throw invalid(operation, field + " must be a non-negative integer");
    }

    private static void fields(Map<String, Object> args, String operation, String... expected) {
        if (!args.keySet().equals(Set.of(expected))) throw invalid(operation, "Supply the fields for the chosen action");
    }

    static BitwigApiException invalid(String operation, String message) {
        return new BitwigApiException(ErrorCode.INVALID_PARAMETER, operation, message);
    }
}
