package zone.moddev.mc.lib.machine.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.mojang.serialization.Codec;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;

/**
 * Declare a feature's data maps together, retaining native typed keys for
 * holder lookups.
 */
public final class MachineDataMaps {
    public enum Sync {
        SERVER_ONLY, OPTIONAL, REQUIRED
    }
    private final List<DataMapType<?, ?>> maps = new ArrayList<>();

    public <R, V> DataMapType<R, V> define(ResourceLocation id,
        ResourceKey<Registry<R>> registry, Codec<V> codec, Sync sync) {
        var builder = DataMapType.builder(id, registry, codec);
        if (sync != Sync.SERVER_ONLY)
            builder.synced(codec, sync == Sync.REQUIRED);
        var map = builder.build();
        maps.add(map);
        return map;
    }

    public void register(RegisterDataMapTypesEvent event) {
        maps.forEach(event::register);
    }

    /**
     * Rebuild a derived lookup in one step after a matching registry reload or
     * sync.
     */
    public static final class Index<R, T> {
        private final ResourceKey<Registry<R>> registry;
        private final Function<Registry<R>, T> build;
        private volatile T value;

        public Index(ResourceKey<Registry<R>> registry, T initial,
            Function<Registry<R>, T> build) {
            this.registry = registry;
            this.value = initial;
            this.build = build;
        }

        public void reload(DataMapsUpdatedEvent event) {
            event.ifRegistry(registry, updated -> value = build.apply(updated));
        }

        public T get() {
            return value;
        }
    }
}
