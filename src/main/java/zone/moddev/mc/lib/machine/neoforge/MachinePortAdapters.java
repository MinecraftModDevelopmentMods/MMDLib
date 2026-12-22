package zone.moddev.mc.lib.machine.neoforge;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.core.Direction;

import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;

import zone.moddev.mc.lib.api.automation.ResourceGroup;
import zone.moddev.mc.lib.api.automation.ResourceType;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.machine.definition.AutomationPorts;
import zone.moddev.mc.lib.machine.definition.MachineDefinition;

/**
 * Register custom sided handlers on both logical sides before loading machine
 * XML.
 */
public final class MachinePortAdapters {
    private MachinePortAdapters() {
    }
    private static final Map<ResourceType<?>, Adapter<?>> ADAPTERS = new IdentityHashMap<>();

    public interface Adapter<T> {
        ResourceType<T> type();
        BlockCapability<T, Direction> capability();

        /**
         * Deterministic descriptors only. Return an empty list for unrelated
         * machines.
         */
        List<ResourceGroup<T>> groups(MachineDefinition definition);

        /**
         * Wrap controller storage for group.sourceId(). Check mode for every
         * operation, including simulation. DISABLED means the view has expired.
         * Check accepts for both directions. The side is null for unsided
         * queries and internal transfer recovery.
         */
        T view(DefinedMachineEntity owner, ResourceGroup<T> group,
            Direction side, Supplier<IoMode> mode, Predicate<Object> accepts);

        /**
         * Combine restricted views in declaration order. Keep addresses stable
         * if one closes.
         */
        T combine(List<T> views);
    }

    public static synchronized <T> void register(Adapter<T> adapter) {
        var type = Objects.requireNonNull(adapter.type());
        var capability = Objects.requireNonNull(adapter.capability());
        if (capability.equals(Capabilities.ItemHandler.BLOCK)
            || capability.equals(Capabilities.FluidHandler.BLOCK)
            || capability.equals(Capabilities.EnergyStorage.BLOCK) || ADAPTERS
                .values().stream().anyMatch(a -> a.capability() == capability))
            throw new IllegalArgumentException(
                "Duplicate machine capability for " + type.id());
        AutomationPorts.registerGroups(type, adapter::groups);
        ADAPTERS.put(type, adapter);
    }

    @SuppressWarnings("unchecked")
    static <T> Adapter<T> require(ResourceType<T> type) {
        var adapter = ADAPTERS.get(type);
        if (adapter == null)
            throw new IllegalStateException(
                "No machine port adapter for " + type.id());
        return (Adapter<T>) adapter;
    }
}
