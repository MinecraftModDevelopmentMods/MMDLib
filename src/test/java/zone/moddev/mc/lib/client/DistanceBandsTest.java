package zone.moddev.mc.lib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

class DistanceBandsTest {
    @Test
    void thresholdsDependOnPreviousLevelAndRespectTheCap() {
        var bands = new DistanceBands<>(List.of("near", "far", "hidden"), .5, 8,
            64);
        assertEquals("far", bands.select(64, null));
        assertEquals("near", bands.select(64, "near"));
        assertEquals("far", bands.select(64, "far"));
        assertEquals("hidden", bands.select(64 * 64, "near"));
        assertEquals("hidden", bands.select(63 * 63, "hidden"));
        assertEquals("near", bands.select(0, "hidden"));
        assertThrows(IllegalArgumentException.class,
            () -> new DistanceBands<>(List.of(1, 2, 3), 1, 8, 9));
    }
}
