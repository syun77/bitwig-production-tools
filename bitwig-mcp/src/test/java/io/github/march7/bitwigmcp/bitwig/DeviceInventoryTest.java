package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeviceInventoryTest {
    @TempDir Path temp;

    @Test void resolvesClapSynthsAndVerifiesTheirDocumentIds() throws Exception {
        for (String name : List.of("PHAZ6", "DENS8", "MORPH", "Prism XT", "Other"))
            Files.createDirectories(temp.resolve("CLAP/" + name + ".clap"));
        var inventory = new DeviceInventory(temp, temp, List.of(temp));
        for (var synth : SynthPlugin.values()) {
            String id = switch (synth) {
                case PHAZ6 -> "audio.phaz6.synth";
                case DENS8 -> "audio.phaz6.dens8";
                case MORPH -> "audio.phaz6.morph";
                case PRISM -> "local.bitwigproductiontools.prismxt";
            };
            assertEquals(id, inventory.resolve(synth == SynthPlugin.PRISM ? "Prism XT" : synth.name(), "clap").id());
            String documentId = "clap:" + id;
            assertEquals(documentId, synth.identify(documentId));
            assertEquals(documentId, synth.identify(documentId + ":1.1.2.733"));
            for (var other : SynthPlugin.values())
                if (other != synth) assertNull(other.identify(documentId + ":0.9.14"));
            for (String invalid : List.of(id, documentId + ".other", documentId.toUpperCase(Locale.ROOT),
                    "vst3:" + id))
                assertNull(synth.identify(invalid));
            if (synth.vst3 != null) assertNull(synth.identify("clap:" + synth.vst3.substring(5)));
        }
        assertThrows(BitwigApiException.class, () -> inventory.resolve("Other", "clap"));
    }

    @Test void checksNativeRecordAgainstUuidTableAndBounds() {
        var id = UUID.randomUUID();
        var data = ByteBuffer.allocate(99).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x62776476).putInt(25).position(10);
        data.putInt(1).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
        data.position(37);
        data.putInt(0x0300003a).putInt(0).putShort((short)11).put("FX.bwdevice".getBytes());
        data.position(80);
        data.putLong(id.getLeastSignificantBits()).putLong(id.getMostSignificantBits());
        assertEquals(id.toString(),DeviceInventory.nativeIds(data.array()).get("FX.bwdevice"));
        for (int i=0; i<99; i++) assertTrue(DeviceInventory.nativeIds(Arrays.copyOf(data.array(),i)).isEmpty());
        data.putLong(14, 0);
        assertTrue(DeviceInventory.nativeIds(data.array()).isEmpty());
    }

    @Test void resolvesOnlyInstalledAudioClassesAndRejectsAmbiguity() throws Exception {
        var index = Files.createDirectory(temp.resolve("index"));
        var root = Files.createDirectory(temp.resolve("plugins"));
        var bundle = Files.createDirectories(root.resolve("VST3/Demo.vst3/Contents/Resources"));
        Files.writeString(bundle.resolve("moduleinfo.json"), """
            {"Classes":[{"Category":"Component Controller Class","Name":"Demo","CID":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            {"Category":"Audio Module Class","Name":"Demo","CID":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",},]}
            """);
        Files.writeString(index.resolve("x-vst3-arm64.index"),"\t\0Demo.vst3");
        var inventory = new DeviceInventory(temp,index,List.of(root));
        var entry = inventory.resolve("demo","vst3");
        assertEquals("b".repeat(32),entry.id());
        assertTrue(entry.indexed());
        var presets = mock(PresetIndex.class);
        when(presets.status()).thenReturn(Map.of("by_plugin",Map.of()));
        assertEquals(1, inventory.search("DEM",null,0,1,presets).get("total"));
        assertEquals(List.of(),inventory.search("",null,1,1,presets).get("devices"));
        assertThrows(BitwigApiException.class, () -> inventory.resolve("Demo","bitwig"));
        var duplicate = new DeviceInventory(temp,index,List.of(root,root));
        assertThrows(BitwigApiException.class, () -> duplicate.resolve("Demo",null));
    }

    @Test void missingOrMalformedMetadataIsNotAnInsertableDevice() throws Exception {
        var info = Files.createDirectories(temp.resolve("VST3/Test.vst3/Contents/Resources"));
        Files.writeString(info.resolve("moduleinfo.json"),"{bad");
        var inventory = new DeviceInventory(temp,temp,List.of(temp));
        assertThrows(BitwigApiException.class, () -> inventory.resolve("Test",null));
    }
}
