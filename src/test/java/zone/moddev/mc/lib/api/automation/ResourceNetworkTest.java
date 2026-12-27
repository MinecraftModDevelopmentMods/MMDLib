package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;
class ResourceNetworkTest {
    @Test
    void unloadSplitsAndReloadJoins() {
        var loaded = new java.util.HashSet<>(List.of(1, 2, 3));
        var graph = new ResourceNetwork<Integer>(loaded::contains,
            n -> List.of(n - 1, n + 1));
        assertEquals(List.of(1, 2, 3), graph.path(1, 3));
        assertEquals(3, graph.component(1).size());
        loaded.remove(2);
        assertEquals(List.of(), graph.path(1, 3));
        assertEquals(1, graph.component(1).size());
        loaded.add(2);
        graph.invalidate();
        assertEquals(3, graph.component(3).size());
    }
}
