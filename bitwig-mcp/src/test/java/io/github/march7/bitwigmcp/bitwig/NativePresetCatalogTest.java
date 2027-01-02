package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class NativePresetCatalogTest {
    @TempDir Path root;
    final UUID synth=UUID.randomUUID(), effect=UUID.randomUUID();

    Path file(String relative) throws IOException {
        Path path=root.resolve(relative);
        Files.createDirectories(path.getParent());
        return Files.createFile(path);
    }

    NativePresetCatalog catalog() {
        return new NativePresetCatalog(Map.of("packages",root.resolve("pack"),"library",root.resolve("user")),file->{
            if (file.getFileName().toString().startsWith("Broken")) throw new IOException();
            return file.getParent().endsWith("FX") ? effect : synth;
        });
    }

    @Test void matchesFullNamesAndNativeIds() throws IOException {
        var pad=file("pack/5.0/Keys/Café Pad.bwpreset");
        var fx=file("pack/FX/Café Pad.bwpreset");
        var catalog=catalog();
        assertEquals(pad,catalog.resolve("CAFÉ PAD",synth).file());
        assertEquals(fx,catalog.resolve("Café Pad.bwpreset",effect).file());
        assertThrows(BitwigApiException.class,()->catalog.resolve("Pad",synth));
        assertThrows(BitwigApiException.class,()->catalog.resolve("Café Pad",UUID.randomUUID()));
        assertThrows(BitwigApiException.class,()->catalog.resolve("../Café Pad",synth));
        assertThrows(BitwigApiException.class,()->catalog.resolve(pad.toString(),synth));
    }

    @Test void duplicateNamesNeedAKeyAndLinksAreExcluded() throws IOException {
        var pack=file("pack/Keys/Sunrise.bwpreset");
        var user=file("user/Pads/Sunrise.bwpreset");
        Files.createSymbolicLink(root.resolve("user/Link.bwpreset"),pack);
        file("user/Pads/Sunrise.wav");
        file("user/Broken.bwpreset");
        var catalog=catalog();
        assertThrows(BitwigApiException.class,()->catalog.resolve("Sunrise",synth));
        assertEquals(user,catalog.resolve("library/Pads/Sunrise.bwpreset",synth).file());
        assertEquals(pack,catalog.resolve("packages/Keys/Sunrise.bwpreset",synth).file());
        var page=catalog.search("",synth,1,1);
        assertEquals(2,page.get("total"));
        assertEquals(1,((List<?>)page.get("presets")).size());
        assertEquals(2,catalog.search("rise",null,0,20).get("total"));
        assertEquals(0,catalog.search("rise",effect,0,20).get("total"));
    }
}
