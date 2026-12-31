package io.github.march7.bitwigmcp.bitwig;

import java.util.*;
import java.util.concurrent.TimeUnit;
import static io.github.march7.bitwigmcp.bitwig.BitwigArrangementReader.*;
import static io.github.march7.bitwigmcp.bitwig.SynthEdits.*;

public final class PluginGuard {
    private static final String STATUS = "plugin_status", SET = "plugin_set_checked";
    private final BitwigArrangementReader reader;
    private final BitwigApiFacade facade;
    private final Map<String, Ticket> tickets = Collections.synchronizedMap(history());

    public PluginGuard(BitwigArrangementReader reader, BitwigApiFacade facade) {
        this.reader = reader;
        this.facade = facade;
    }

    record Ticket(Address address, Identity identity, String path, SynthParameters.Raw before, long created) {
        void check(SynthParameters scan, double expected, long now) {
            require(SET, now - created < TimeUnit.MINUTES.toNanos(5), "Expired target. Read plugin_status again.");
            identity.check(scan.project(), scan.track(), scan.device(), SET);
            require(SET, before.equals(scan.raw().get(path)) && before.value() == expected,
                "Parameter changed. Read plugin_status again.");
        }
    }

    private static SynthParameters scan(Object project, Class<?> group, Address address, String op)
            throws ReflectiveOperationException {
        return SynthParameters.readExternal(project, group, address.project(), address.track(),
            address.device(), op, null, null);
    }

    public Map<String,Object> status(String projectName, int track, int device, String path) {
        var address = new Address(projectName, track, device);
        return reader.readProject(STATUS, (project, note, group) -> {
            var current = scan(project, group, address, STATUS);
            var result = new LinkedHashMap<String,Object>();
            result.put("project_name", projectName);
            result.put("track_index", track);
            result.put("device_index", device);
            result.put("plugin_id", Objects.toString(invoke(current.device(), "OBw"), ""));
            result.put("audio_engine_active", facade.isAudioEngineActive());
            result.put("transport_blocks_write", facade.synthWriteBlocked());
            result.put("parameter_count", current.raw().size());
            result.put("editor_visible", "unknown");
            result.put("gui_accessible", "unknown");
            result.put("mcp_connected", true);
            result.put("parameters_available", !current.raw().isEmpty());
            if (SynthParameters.matchesPlugin(BitwigDens8.PLUGIN_ID, (String)result.get("plugin_id")))
                result.putAll(Dens8Bridge.view(current).describe());
            if (SynthParameters.matchesPlugin(Phaz6Model.PLUGIN_ID, (String)result.get("plugin_id"))) {
                String modePath = current.uniquePath(Phaz6Session.VIEW);
                double mode = modePath == null ? -1 : current.raw().get(modePath).value();
                boolean available = mode == 0 || mode == 1;
                result.put("view_available", available);
                if (available) result.put("view", mode == 1 ? "expert" : "fm_lab");
            }
            if (path != null) {
                var raw = current.raw().get(path);
                require(STATUS, raw != null && raw.value() >= 0 && raw.value() <= 1, "Missing or invalid parameter");
                require(STATUS, !Dens8Bridge.reserved(raw.name()), "Use the dedicated DENS8 view or route tools");
                String token = id();
                tickets.put(token, new Ticket(address, new Identity(current.project(), current.track(), current.device()),
                    path, raw, System.nanoTime()));
                result.put("target_id", token);
                result.put("parameter", path);
                result.put("name", raw.name());
                result.put("value", raw.value());
            }
            return result;
        });
    }

    public Map<String,Object> set(String token, double expected, double value) {
        require(SET, expected >= 0 && expected <= 1 && value >= 0 && value <= 1 && expected != value,
            "Supply different normalized from and to values");
        Ticket ticket = tickets.remove(token);
        require(SET, ticket != null, "Unknown or used target. Read plugin_status again.");
        return reader.readProject(SET, (project, note, group) -> modifyProject(project, () -> {
            var current = scan(project, group, ticket.address(), SET);
            ticket.check(current, expected, System.nanoTime());
            require(SET, facade.isAudioEngineActive(), "Activate the audio engine first");
            String path = ticket.path();
            current.write(SET, facade, List.of(path), Map.of(path, value), new ArrayList<>(), key -> key);
            double actual = ((Number)invoke(current.parameters().get(path), "getValue")).doubleValue();
            return Map.<String,Object>of("parameter", path, "from", expected, "to", value, "value", actual,
                "status", Math.abs(actual - value) <= 1e-6 ? "verified" : "readback_mismatch");
        }));
    }
}
