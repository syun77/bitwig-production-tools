package io.github.march7.bitwigmcp.bitwig;

import org.junit.jupiter.api.Test;
import java.io.File;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ExecutionException;
import static org.junit.jupiter.api.Assertions.*;
import io.github.march7.bitwigmcp.bitwig.BitwigPresetCollections.Selection;

class BitwigPresetCollectionsTest {
    @Test void rejectsReservedAndUnsafeNames() {
        for (String name : new String[]{"", ".", "..", "a/b", "a\\b", "a:b", "x\ny", "Favorites", "FAVORITES", " A"})
            assertThrows(IllegalArgumentException.class, () -> new Selection(name,true));
        assertEquals("浮遊感 01", new Selection("浮遊感 01",true).name());
    }

    // Stand-ins for Bitwig's event thread, manager, user collection and file reference.
    public record Reference(File file) {}
    public record LocalFile(Path VbI) {}
    public static class Group {
        Path path;
        public LocalFile VbI() { return new LocalFile(path); }
        private final String name;
        private final Set<Reference> items = new HashSet<>();
        Group(String name) { this.name = name; }
        public boolean Daj() { return false; }
        public String gfE() { return name; }
        public boolean DkT(Reference item) { return items.contains(item); }
        public void EsT(Reference item) { items.add(item); }
        public void pjD(Reference item) { items.remove(item); }
    }

    public static class Manager {
        static final Manager INSTANCE = new Manager();
        private final Map<String,Group> groups = new HashMap<>();
        public static boolean gDu() { return true; }
        public static Manager Daj() { return INSTANCE; }
        public List<Group> eKB() { return List.copyOf(groups.values()); }
        public Group gfE(String name) { return groups.get(name); }
        public Group DkT(String name, int color) {
            assertFalse(groups.containsKey(name));
            var group = new Group(name);
            groups.put(name, group);
            return group;
        }
    }

    private ClassLoader loader() {
        return new ClassLoader() {
            @Override public Class<?> loadClass(String name) throws ClassNotFoundException {
                return switch (name) {
                    case "mw", "nf" -> Manager.class;
                    case "oh" -> Group.class;
                    case "com.bitwig.base.io.rkz" -> Reference.class;
                    default -> super.loadClass(name);
                };
            }
        };
    }

    @Test void rejectsStaleAndAmbiguousLifecycleChanges(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        var loader = loader();
        var manager = Manager.INSTANCE;
        manager.groups.clear();
        Group group = manager.DkT("Pad",7);
        group.path = java.nio.file.Files.writeString(dir.resolve("Pad.collection"),"a");
        var state = BitwigPresetCollections.inventory(loader).get("Pad");
        var guarded = new Selection("Pad",false,state.revision());
        BitwigPresetCollections.edit(loader,guarded,List.of(),null,null);
        var deletion = new BitwigPresetCollections.Change("delete","Pad",null,state.revision());
        var rename = new BitwigPresetCollections.Change("rename","Pad","Cloud",state.revision());
        assertEquals(state.identity(),BitwigPresetCollections.change(loader,deletion,false));
        assertEquals(state.identity(),BitwigPresetCollections.change(loader,rename,false));
        manager.DkT("Cloud",7);
        assertThrows(ExecutionException.class,()->BitwigPresetCollections.change(loader,rename,true));
        java.nio.file.Files.writeString(group.path,"b");
        assertThrows(ExecutionException.class,()->BitwigPresetCollections.change(loader,deletion,true));
        assertThrows(ExecutionException.class,()->BitwigPresetCollections.edit(loader,guarded,List.of(),Map.of(),Map.of()));
        var missing = new BitwigPresetCollections.Change("forget","Pad",null,null);
        assertThrows(ExecutionException.class,()->BitwigPresetCollections.change(loader,missing,true));
        assertSame(group,manager.gfE("Pad"));
        manager.groups.clear();
        assertEquals("",BitwigPresetCollections.change(loader,missing,true));
    }

    @Test void creationIsExplicitAndCannotOverwriteAnotherCollection() throws Exception {
        var loader = loader();
        Manager.INSTANCE.groups.clear();
        var file = Path.of("A.bwpreset");
        var paths = List.of(file);
        var yes = Map.of(file,true);
        var no = Map.of(file,false);
        var create = new Selection("夜",true);
        var existing = new Selection("夜",false);
        assertEquals("ready", BitwigPresetCollections.edit(loader,create,paths,null,null).get(file));
        assertTrue(BitwigPresetCollections.names(loader).isEmpty());
        BitwigPresetCollections.edit(loader,create,paths,no,yes);
        assertEquals(List.of("夜"), BitwigPresetCollections.names(loader));
        assertThrows(ExecutionException.class, () -> BitwigPresetCollections.edit(loader,create,paths,no,yes));
        assertThrows(ExecutionException.class, () -> BitwigPresetCollections.edit(loader,existing,paths,no,no));
        BitwigPresetCollections.edit(loader,new Selection("Pad",true),paths,no,yes);
        BitwigPresetCollections.edit(loader,existing,paths,yes,no);
        assertEquals("ready", BitwigPresetCollections.edit(loader,existing,paths,null,null).get(file));
        assertEquals("already_favorite", BitwigPresetCollections.edit(loader,new Selection("Pad",false),paths,null,null).get(file));
    }
}
