package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static io.github.march7.bitwigmcp.bitwig.SynthEdits.*;

/** Poll between document reads, never inside the controller task. */
public final class DeviceReadiness {
    private static final String OP = "device_insert";
    record Probe(Identity identity, Set<String> paths, boolean mapped) {}

    static boolean mapped(Address address, SynthParameters scan) {
        for (var product : SynthPlugin.values()) {
            if (product.identify(scan.pluginId()) == null) continue;
            return switch (product) {
                case DENS8 -> BitwigDens8.snapshot(address, scan).complete();
                case PRISM -> PrismSession.state(address, scan).complete();
                case MORPH -> BitwigMorph.snapshot(address, scan).complete();
                case PHAZ6 -> Phaz6Model.PARAMETERS.values().stream().allMatch(spec -> {
                    String path = scan.uniquePath(spec.label());
                    if (path == null) return false;
                    double x = scan.raw().get(path).value();
                    return x >= 0 && x <= 1 && Math.abs(spec.normalized(spec.decode(x)) - x) < 1e-5;
                });
            };
        }
        return true;
    }

    static boolean ready(Probe previous, Probe current) {
        return previous != null && current.mapped && !current.paths.isEmpty() && previous.paths.equals(current.paths);
    }

    public static Map<String,Object> await(BitwigArrangementReader reader, String project, int track,
            int device, String id, long deadline) {
        var address = new Address(project, track, device);
        Probe previous = null;
        while (true) {
            Probe last = previous;
            var current = reader.readProject(OP, (doc, note, group) -> {
                var scan = SynthParameters.readExternal(doc, group, project, track, device, OP, null);
                String actual = scan.pluginId();
                if (id.startsWith("vst3:")) actual = actual.toLowerCase(Locale.ROOT);
                String expected = id.startsWith("vst3:") ? id.toLowerCase(Locale.ROOT) : id;
                require(OP, actual.equals(expected) || actual.startsWith(expected + ":"), "Inserted plug-in ID changed");
                if (last != null) last.identity.check(scan.project(), scan.track(), scan.device(), OP);
                return new Probe(new Identity(scan.project(), scan.track(), scan.device()),
                    Set.copyOf(scan.raw().keySet()), mapped(address, scan));
            });
            boolean complete = ready(previous, current);
            long remaining = deadline - System.nanoTime();
            if (complete || remaining <= 0) return Map.of("device_index", device,
                "ready", complete, "parameter_count", current.paths.size());
            previous = current;
            try {
                TimeUnit.NANOSECONDS.sleep(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(100)));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new BitwigApiException(ErrorCode.OPERATION_FAILED, OP,
                    "Interrupted after insertion. Check device_chain_list before retrying.", ex);
            }
        }
    }
}
