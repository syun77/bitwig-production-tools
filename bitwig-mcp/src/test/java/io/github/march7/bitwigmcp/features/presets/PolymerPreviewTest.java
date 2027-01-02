package io.github.march7.bitwigmcp.features.presets;

import io.github.march7.bitwigmcp.bitwig.NativePresetCatalog;
import io.github.march7.bitwigmcp.bitwig.Polymer;
import io.github.march7.bitwigmcp.bitwig.PresetMetadata;
import java.io.ByteArrayInputStream;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.sound.sampled.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PolymerPreviewTest {
    @TempDir Path root;

    private static final PresetMetadata PAD = new PresetMetadata("Pad","soft","",Polymer.ID,"");

    @Test void packageAndUserIdsAreDistinctAndConfined() {
        String path="Bank/A.bwpreset";
        var packaged=new PresetIndex.Entry("Polymer","Polymer/packages/"+path,"1",PAD);
        var user=new PresetIndex.Entry("Polymer","Polymer/library/"+path,"1",PAD);
        assertNotEquals(user.id(),packaged.id());
        assertEquals(root.resolve(path),user.file(root));
        assertEquals(NativePresetCatalog.packages().resolve(path),packaged.file(root));
        assertThrows(IllegalArgumentException.class,()->
            new PresetIndex.Entry("Polymer","Polymer/packages/../escape.bwpreset","1",PAD).file(root));
    }

    @Test void searchPreviewBatchAndReloadUseTheSameSource() throws Exception {
        Path library=Files.createDirectory(root.resolve("Presets"));
        Path file=Files.writeString(library.resolve("Cloud.bwpreset"),"synthetic");
        var index=new PresetIndex(library,root.resolve("index.db"),null,
            ()->Map.of("library/Cloud.bwpreset",PAD));
        index.refresh();
        var query=new PresetSearch("Cloud","",List.of("Polymer"),"","all","all",List.of(),false,10,0,null,"",List.of());
        var row=(Map<?,?>)((List<?>)index.search(query).get("presets")).getFirst();
        String id=(String)row.get("id");
        assertEquals(file.toString(),row.get("preset_path"));
        assertEquals(file,index.loadFile(id).path());
        var audio=ByteBuffer.allocate(44100*4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i=0;i<44100;i++) {
            short sample=(short)(7000*Math.sin(2*Math.PI*220*i/44100));
            audio.putShort(sample).putShort(sample);
        }
        Path wav=root.resolve("preview.wav");
        try (var stream=new AudioInputStream(new ByteArrayInputStream(audio.array()),
                new AudioFormat(44100,16,2,true,false),44100)) {
            AudioSystem.write(stream,AudioFileFormat.Type.WAVE,wav.toFile());
        }
        new PresetPreviews(index,null).analyze(id,wav,"test",.5);
        index.refresh();
        var batch=PresetAuditionBatch.create(index,null,List.of(id),null,0,-20);
        var segment=(Map<?,?>)((List<?>)batch.get("segments")).getFirst();
        assertEquals("Polymer",segment.get("plugin"));
        assertEquals("Cloud",segment.get("name"));
        assertEquals(id,segment.get("id"));
        assertEquals("test",segment.get("revision"));
        assertTrue(Files.isRegularFile(Path.of((String)batch.get("manifest_path"))));
        Files.writeString(file,"new version");
        assertEquals(0,index.status().get("preview_count"));
    }

    @Test void japaneseAndEnglishPluginFilters() {
        assertEquals("Polymer",PresetSearch.plugin("ポリマー"));
        assertEquals("Polymer",PresetSearch.plugin("POLYMER"));
        for (var query : List.of("Polymerの明るいパッド","ポリマーの明るいパッド"))
            assertEquals(List.of("Polymer"),new PresetLanguage(query,"auto").plugins);
    }
}
