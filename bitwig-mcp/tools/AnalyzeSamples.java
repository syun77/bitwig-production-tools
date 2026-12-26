import io.github.march7.bitwigmcp.features.samples.SampleIndex;
import java.nio.file.Path;

/** Offline batch runner for an already registered root. */
class AnalyzeSamples {
    public static void main(String[] args) throws Exception {
        if (args.length > 2) throw new IllegalArgumentException("Usage: AnalyzeSamples.java [root [database]]");
        var index = args.length == 2 ? new SampleIndex(Path.of(args[1])) : SampleIndex.local();
        Path root = args.length == 0 ? null : Path.of(args[0]);
        while (true) {
            var result = index.analyze(root, 64);
            System.out.println(result);
            if (result.get("remaining").equals(0)) break;
        }
    }
}
