package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EnergyDistributionTest {
    @Test
    void remainderRotatesOnlyAcrossUncappedPeers() {
        for (int[] limits : new int[][]{{1, 100, 100}, {0, 0, 1, 100, 100}}) {
            var got = new int[limits.length];
            var endpoints = java.util.stream.IntStream.range(0, limits.length)
                .mapToObj(
                    i -> new EnergyDistribution.Endpoint(1, limits[i], n -> {
                        got[i] += n;
                        return n;
                    }))
                .toList();
            for (int tick = 0; tick < 6; tick++)
                assertEquals(6,
                    EnergyDistribution.distribute(endpoints, 6, tick));
            assertEquals(6, got[limits.length - 3]);
            assertEquals(15, got[limits.length - 2]);
            assertEquals(15, got[limits.length - 1]);
        }
    }

    @Test
    void priorityAndRoundRobin() {
        var got = new int[3];
        var endpoints = java.util.stream.IntStream.range(0, 3).mapToObj(
            i -> new EnergyDistribution.Endpoint(i == 2 ? 0 : 1, 2, n -> {
                got[i] += n;
                return n;
            })).toList();
        for (int tick = 0; tick < 2; tick++)
            assertEquals(1, EnergyDistribution.distribute(endpoints, 1, tick));
        assertEquals(1, got[0]);
        assertEquals(1, got[1]);
        assertEquals(0, got[2]);
        assertEquals(5, EnergyDistribution.distribute(endpoints, 5, 2));
        assertEquals(1, got[2]);
    }
}
