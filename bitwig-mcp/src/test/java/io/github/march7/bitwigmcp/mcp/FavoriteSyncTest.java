package io.github.march7.bitwigmcp.mcp;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FavoriteSyncTest {
    @Test void optionalCollectionFlagsRemainCompatibleWithAllSyncRequests() {
        var json = tools.jackson.databind.json.JsonMapper.shared();
        for (var body : new String[]{"{\"token\":\"test\"}", "{\"list\":true}", "{\"hashes\":{},\"local\":[],\"base\":[]}",
                "{\"collection\":\"Pad\",\"create\":true}"})
            assertNotNull(json.readValue(body, FavoriteSync.Input.class));
    }

    @Test void additionsUnionAndRemovalsPropagateOnlyAfterSharedFavorite() {
        for (boolean local : new boolean[]{false,true}) {
            for (boolean remote : new boolean[]{false,true}) {
                assertEquals(local || remote, FavoriteSync.merge(local,remote,false));
                assertEquals(local && remote, FavoriteSync.merge(local,remote,true));
            }
        }
    }
}
