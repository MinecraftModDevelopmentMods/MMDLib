package zone.moddev.mc.lib.machine.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;

import net.neoforged.neoforge.client.model.data.ModelData;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.machine.presentation.VisualVariables;

class ExtensionVisualsTest {
    @Test
    void onlyChangedAppearanceRulesRequireSectionUpdates() {
        var variables = new VisualVariables.Builder()
            .add("energy", 0.0, () -> 0.0).build();
        var low = "$energy > 0";
        var high = "$energy >= 50";
        var visuals = new MachineVisualState(variables,
            List.of(low, high, low));
        var data = new CompoundTag();
        data.putDouble("energy", 1);
        assertEquals(Set.of(low), visuals.applyChanges(data));
        data.putDouble("energy", 20);
        assertTrue(visuals.applyChanges(data).isEmpty());
        assertEquals(20.0, visuals.modelData().get(MachineVisualState.VARIABLES)
            .get("energy"));
        data.putDouble("energy", 50);
        assertEquals(Set.of(high), visuals.applyChanges(data));
        assertTrue(visuals.applyChanges(data).isEmpty());
    }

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
