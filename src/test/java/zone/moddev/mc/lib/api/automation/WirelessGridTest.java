package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;
class WirelessGridTest {
    @Test
    void receiverCapacityBoundsExtraction() {
        var a = new EnergyBuffer(100, 100, 100);
        var b = new EnergyBuffer(3, 3, 3);
        a.insert(50, false);
        assertEquals(3, WirelessGrid.transfer(a, b, 10));
        assertEquals(47, a.stored());
        assertEquals(3, b.stored());
    }
}
