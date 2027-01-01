package io.github.march7.bitwigmcp.bitwig;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class PhaseStackTest {
    private final Map<String,String> controls=Map.of("DISTRIBUTION_TYPE","type",
        "VOICE_STACK_MAP_1","a","VOICE_STACK_MAP_2","b","VOICE_STACK_MAP_3","c");
    private final Map<String,Number> param=Map.of("value",2,"minimum",0,"maximum",99);

    @Test void convertsOffsetsToBipolarDepth() {
        var p=PhaseStack.plan(controls,"CONTENTS/NUMERATOR_2", List.of(-1,0,4),param);
        assertEquals(4,p.depth());
        assertEquals(Map.of("type","Manual","a",-.25,"b",0.0,"c",1.0),p.controls());
        var zero=PhaseStack.plan(controls,"CONTENTS/FILTER_FREQ",List.of(0,0),param);
        assertEquals(0,zero.depth());
        assertEquals(0.0,zero.controls().get("a"));
    }

    @Test void rejectsInvalidOffsetsBeforeWrites() {
        for (var offsets:List.of(List.of(1),List.of(0,.5),List.of(0,98),List.of(-3,0),List.of(0,Double.NaN)))
            assertThrows(BitwigApiException.class,()->PhaseStack.plan(controls,"CONTENTS/NUMERATOR_1",offsets,param));
        assertThrows(BitwigApiException.class,()->PhaseStack.plan(controls,"CONTENTS/OUTPUT",List.of(0,1),param));
        assertThrows(BitwigApiException.class,()->PhaseStack.plan(controls,"CONTENTS/PITCH_MOD_1",List.of(0,49),param));
    }
}
