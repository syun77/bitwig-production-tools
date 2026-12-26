import io.github.march7.bitwigmcp.mcp.tool.PresetLibraryTool;

import io.github.march7.bitwigmcp.features.presets.PresetIndex;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import java.util.Map;

/** Run preset_search on a local index without opening a Bitwig project. */
class SearchPresets {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass one JSON preset_search request");
        var json = JsonMapper.shared();
        Map<String,Object> options = json.readValue(args[0], new TypeReference<>() {});
        var query = PresetLibraryTool.parse(options, "preset_search");
        System.out.println(json.writeValueAsString(PresetIndex.local().search(query)));
    }
}
