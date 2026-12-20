package zone.moddev.mc.lib.machine.neoforge;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;

import net.neoforged.neoforge.client.model.data.ModelData;

import org.junit.jupiter.api.Test;

class ExtensionVisualsTest {
    private static LevelLightEngine levelKey() {
        return new LevelLightEngine(new LightChunkGetter() {
            public LightChunk getChunkForLighting(int x, int z) {
                throw new AssertionError("Unexpected chunk access");
            }
            public BlockGetter getLevel() {
                return null;
            }
        }, false, false);
    }

    @Test
    void distantSnapshotsFollowUpdatesReplacementAndUnload() {
        assertFalse(ExtensionVisuals.needsSnapshot(new BlockPos(16, -16, 16)));
        assertTrue(ExtensionVisuals.needsSnapshot(new BlockPos(32, 0, 0)));
        assertTrue(ExtensionVisuals.needsSnapshot(new BlockPos(0, -17, 0)));
        var index = new ExtensionVisuals();
        var world = levelKey();
        var base = new BlockPos(-32, 64, 0);
        var off = ModelData.builder().with(MachineVisualState.VARIABLES,
            Map.<String, Object>of("active", false)).build();
        var on = ModelData.builder().with(MachineVisualState.VARIABLES,
            Map.<String, Object>of("active", true)).build();
        index.publish(world, base, off);
        assertSame(off, index.get(world, base));
        assertSame(ModelData.EMPTY, index.get(levelKey(), base));
        assertSame(ModelData.EMPTY, index.get(world, base.above()));
        index.publish(world, base, on);
        index.remove(world, base, off);
        assertSame(on, index.get(world, base));
        index.remove(world, base, on);
        assertSame(ModelData.EMPTY, index.get(world, base));
    }
}
