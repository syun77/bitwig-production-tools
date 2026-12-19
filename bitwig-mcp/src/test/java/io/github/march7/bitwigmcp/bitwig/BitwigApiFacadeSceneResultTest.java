package io.github.march7.bitwigmcp.bitwig;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BitwigApiFacadeSceneResultTest {
    @Test
    void createdSceneResultExposesTheIndexAtBothContractLocations() {
        SceneBankFacade.SceneState scene = new SceneBankFacade.SceneState(
            8,
            "Regression Scene",
            "rgb(1,2,3)",
            0
        );

        Map<String, Object> result = BitwigApiFacade.buildSceneCreatedResult(scene);

        assertEquals(8, result.get("scene_index"));
        assertEquals(8, ((Map<?, ?>) result.get("scene")).get("index"));
        assertEquals("scene_created", result.get("action"));
    }
}
