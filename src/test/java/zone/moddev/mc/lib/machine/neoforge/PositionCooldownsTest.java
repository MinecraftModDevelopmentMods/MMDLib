package zone.moddev.mc.lib.machine.neoforge;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import org.junit.jupiter.api.Test;

class PositionCooldownsTest {
    @Test
    void existingDeadlinesSurviveReloadAndExpireOnTheExactTick() {
        var tag = new CompoundTag();
        var pos = new BlockPos(-8, 42, 12);
        tag.putLongArray("taps", new long[]{pos.asLong(), 5000});
        var first = PositionCooldowns.load(tag, "taps");
        first.setUntil(pos.above(), 6000);
        var second = PositionCooldowns.load(first.save(new CompoundTag(), null),
            "taps");
        assertFalse(second.ready(pos, 4999));
        assertTrue(second.ready(pos, 5000));
        assertFalse(second.ready(pos.above(), 5000));
    }
}
