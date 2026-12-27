package zone.moddev.mc.lib.machine.neoforge.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

class MachineEntityDisplaysTest {
    @Test
    void visibilityFollowsTheDisplayAcrossSections() {
        var base = new BlockPos(-1, 15, 0);
        assertFalse(MachineEntityDisplays.outsideSection(base, base.west()));
        assertTrue(MachineEntityDisplays.outsideSection(base, base.east()));
        assertTrue(MachineEntityDisplays.outsideSection(base, base.above()));
        var display = base.east(80);
        var camera = Vec3.atCenterOf(display.south());
        assertFalse(MachineEntityDisplays.inRange(base, camera, 64));
        assertTrue(MachineEntityDisplays.inRange(display, camera, 64));
    }
}
