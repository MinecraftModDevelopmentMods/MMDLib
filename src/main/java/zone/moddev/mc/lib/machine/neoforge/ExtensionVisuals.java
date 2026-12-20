package zone.moddev.mc.lib.machine.neoforge;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.google.common.collect.MapMaker;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LevelLightEngine;

import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * One index per distant extension block. A render region snapshots model data
 * only within one section of the section being built. Its light engine is the
 * owning level's instance, used solely as a weak identity key. Render workers
 * read immutable model data without reaching into live chunks.
 */
final class ExtensionVisuals {
    private final ConcurrentMap<LevelLightEngine, ConcurrentMap<BlockPos, ModelData>> levels = new MapMaker()
        .weakKeys().makeMap();

    static boolean needsSnapshot(BlockPos offset) {
        return offset.getX() < -16 || offset.getX() > 16 || offset.getY() < -16
            || offset.getY() > 16 || offset.getZ() < -16 || offset.getZ() > 16;
    }

    void publish(LevelLightEngine level, BlockPos controller, ModelData data) {
        levels.computeIfAbsent(level, key -> new ConcurrentHashMap<>())
            .put(controller.immutable(), data);
    }

    void remove(LevelLightEngine level, BlockPos controller, ModelData data) {
        var entries = levels.get(level);
        if (entries != null)
            entries.remove(controller, data);
    }

    ModelData get(LevelLightEngine level, BlockPos controller) {
        var entries = levels.get(level);
        return entries == null
            ? ModelData.EMPTY
            : entries.getOrDefault(controller, ModelData.EMPTY);
    }
}
