package zone.moddev.mc.lib.machine.neoforge;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Persistent deadlines keyed by position within one dimension. Use a unique
 * file per purpose.
 */
public final class PositionCooldowns extends SavedData {
    private final Map<Long, Long> deadlines = new HashMap<>();
    private long lastPruned;

    private final String key;

    private PositionCooldowns(String key) {
        this.key = key;
    }

    public static PositionCooldowns in(ServerLevel level, String file,
        String key) {
        if (!file.matches("[a-z0-9_-]+") || key.isBlank())
            throw new IllegalArgumentException("Invalid cooldown store");
        var data = level.getDataStorage()
            .computeIfAbsent(new Factory<>(() -> new PositionCooldowns(key),
                (tag, registries) -> load(tag, key)), file);
        if (!data.key.equals(key))
            throw new IllegalArgumentException(
                "Different keys for cooldown file " + file);
        return data;
    }

    public boolean ready(BlockPos pos, long time) {
        if (time - lastPruned >= 1200) {
            if (deadlines.values().removeIf(end -> end <= time))
                setDirty();
            lastPruned = time;
        }
        return deadlines.getOrDefault(pos.asLong(), 0L) <= time;
    }

    public void setUntil(BlockPos pos, long until) {
        deadlines.put(pos.asLong(), until);
        setDirty();
    }

    static PositionCooldowns load(CompoundTag tag, String key) {
        var data = new PositionCooldowns(key);
        var entries = tag.getLongArray(key);
        for (int i = 1; i < entries.length; i += 2)
            data.deadlines.put(entries[i - 1], entries[i]);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var entries = new long[deadlines.size() * 2];
        int index = 0;
        for (var entry : deadlines.entrySet()) {
            entries[index++] = entry.getKey();
            entries[index++] = entry.getValue();
        }
        tag.putLongArray(key, entries);
        return tag;
    }
}
