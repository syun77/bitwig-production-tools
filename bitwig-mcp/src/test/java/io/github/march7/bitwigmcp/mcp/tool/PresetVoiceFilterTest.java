package io.github.march7.bitwigmcp.mcp.tool;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PresetVoiceFilterTest {
    @Test void filtersBeforePaginationAndExcludesUnknownLimits(@TempDir Path root) throws Exception {
        var file = root.resolve("db");
        var index = new PresetIndex(root,file);
        Path dir = Files.createDirectories(root.resolve("Spire"));
        for (String name : List.of("Alpha","Bravo","Charlie","Delta"))
            Files.writeString(dir.resolve(name+".bwpreset"),"data");
        index.refresh();
        var all = PresetLibraryTool.parse(Map.of(),"preset_search");
        var strict = PresetLibraryTool.parse(Map.of("min_voices",5,"glide",false,"limit",1),"preset_search");
        assertEquals(0,index.search(strict).get("total"));
        var hits = (List<?>) index.search(all).get("presets");
        assertEquals(4,hits.size());
        try (var db = new org.sqlite.JDBC().connect("jdbc:sqlite:"+file,new Properties());
             var stmt = db.createStatement()) {
            stmt.execute("CREATE TABLE preset_voicings(preset_id TEXT PRIMARY KEY,plugin,path,stamp,mode,voices,glide,analyzer_version)");
            try (var insert = db.prepareStatement("INSERT INTO preset_voicings VALUES(?,'Spire',?,?,?,?,?,1)")) {
                for (var hit : hits) {
                    var item = (Map<?,?>) hit;
                    String name = item.get("name").toString();
                    Path path = Path.of(item.get("preset_path").toString());
                    insert.setObject(1,item.get("id"));
                    insert.setString(2,path.toString());
                    insert.setString(3,Files.size(path)+"/"+Files.getLastModifiedTime(path).to(TimeUnit.NANOSECONDS));
                    insert.setString(4,name.equals("Alpha")?"mono":"poly");
                    insert.setObject(5,name.equals("Bravo")?null:Integer.valueOf(8));
                    insert.setObject(6,name.equals("Charlie")?null:Integer.valueOf(0));
                    insert.executeUpdate();
                }
            }
            var result = index.search(strict);
            assertEquals(1,result.get("total"));
            var row = (Map<?,?>)((List<?>)result.get("presets")).getFirst();
            assertEquals("Delta",row.get("name"));
            assertEquals(false,row.get("glide"));
            assertEquals(8,row.get("voices"));
            var poly = PresetLibraryTool.parse(Map.of("voice_mode","poly"),"preset_search");
            assertEquals(3,index.search(poly).get("total"));
            Files.writeString(dir.resolve("Delta.bwpreset"),"changed");
            assertEquals(0,index.search(strict).get("total"));
            stmt.execute("UPDATE preset_voicings SET analyzer_version=0");
            assertEquals(0,index.search(poly).get("total"));
        }
    }

    @Test void rejectsInvalidOptions() {
        assertThrows(BitwigApiException.class,()->PresetLibraryTool.parse(Map.of("min_voices",1),"preset_search"));
        assertThrows(BitwigApiException.class,()->PresetLibraryTool.parse(Map.of("voice_mode","bad"),"preset_search"));
        assertThrows(BitwigApiException.class,()->PresetLibraryTool.parse(Map.of("glide","false"),"preset_search"));
    }
}
