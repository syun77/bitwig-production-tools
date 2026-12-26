import io.github.march7.bitwigmcp.bitwig.PresetWavMeasurements;
import io.github.march7.bitwigmcp.bitwig.PresetTone;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.json.JsonMapper;

/** Offline, read-only pass. Emit JSON lines only after every file succeeds. */
class Reanalyze {
    public static void main(String[] args) throws Exception {
        var json=JsonMapper.shared();
        var rows=json.readTree(Files.readString(Path.of(args[0])));
        var complete=new AtomicInteger();
        var results=new ArrayList<Future<String>>();
        try (var pool=Executors.newFixedThreadPool(4)) {
            for (var row:rows) results.add(pool.submit(()->{
                Path file=Path.of(row.get("wav").asString());
                var digest=MessageDigest.getInstance("SHA-256");
                try (var in=new java.security.DigestInputStream(Files.newInputStream(file),digest)) {
                    in.transferTo(java.io.OutputStream.nullOutputStream());
                }
                String sha=HexFormat.of().formatHex(digest.digest());
                if (!sha.equals(row.get("wavSha256").asString())) throw new java.io.IOException("WAV changed: "+file);
                var measurements=PresetWavMeasurements.read(file,row.get("noteOffSeconds").asDouble());
                int count=complete.incrementAndGet();
                if (count%100==0 || count==rows.size()) System.err.println(count+"/"+rows.size());
                return json.writeValueAsString(Map.of("id",row.get("id").asString(),"sha",sha,"measurements",measurements,"tone",PresetTone.from(measurements)));
            }));
        }
        for (var result:results) result.get();
        for (var result:results) System.out.println(result.get());
    }
}
