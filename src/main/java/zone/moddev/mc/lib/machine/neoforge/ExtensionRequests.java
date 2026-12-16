package zone.moddev.mc.lib.machine.neoforge;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;

import zone.moddev.mc.lib.machine.definition.MachineExtension;
import zone.moddev.mc.lib.machine.presentation.VisualCondition;
import zone.moddev.mc.lib.machine.presentation.VisualVariables;

/**
 * Sample changed inputs on the owner thread. Never mutate the world in a
 * storage callback.
 */
final class ExtensionRequests {
    private final Map<String, VisualCondition> conditions = new HashMap<>();
    private final Map<String, Boolean> requested = new HashMap<>();
    private final Set<String> installed = new HashSet<>();
    private final DefinedMachineEntity owner;
    private VisualVariables variables;
    private long retryAt = Long.MAX_VALUE;

    // Block tick deduplication would let a long retry hide a new input change.
    void retryLater() {
        retryAt = Math.min(retryAt, owner.getLevel().getGameTime() + 20);
    }

    void retryIfDue(long now) {
        if (now >= retryAt) {
            retryAt = Long.MAX_VALUE;
            schedule();
        }
    }

    ExtensionRequests(DefinedMachineEntity owner) {
        this.owner = owner;
    }

    void bind(List<MachineExtension> specs, VisualVariables variables) {
        this.variables = variables;
        var defaults = variables.defaults();
        for (var spec : specs) {
            if (spec.when() == null)
                continue;
            var condition = spec.activation(defaults);
            conditions.put(spec.id(), condition);
            variables.subscribe(condition.variables(), key -> {
                requested.remove(spec.id());
                schedule();
            });
        }
    }

    void schedule() {
        var level = owner.getLevel();
        if (level != null && !level.isClientSide && !owner.isRemoved())
            level.scheduleTick(owner.getBlockPos(),
                owner.getBlockState().getBlock(), 1);
    }

    boolean active(MachineExtension spec) {
        if (spec.when() == null)
            return true;
        return requested.computeIfAbsent(spec.id(), key -> {
            var condition = conditions.get(key);
            return condition.test(variables.snapshot(condition.variables()));
        });
    }

    // A blocked first activation must still be tried when auto-repair is
    // disabled.
    boolean shouldInstall(MachineExtension spec) {
        return spec.autoRepair()
            || spec.when() != null && !installed.contains(spec.id());
    }

    void mark(MachineExtension spec, boolean present) {
        if (spec.when() != null && !spec.autoRepair()
            && (present
                ? installed.add(spec.id())
                : installed.remove(spec.id())))
            owner.setChanged();
    }

    void save(CompoundTag metadata) {
        if (installed.isEmpty())
            return;
        var tag = new CompoundTag();
        installed.forEach(id -> tag.putBoolean(id, true));
        metadata.put("installed_extensions", tag);
    }

    void load(CompoundTag metadata) {
        requested.clear();
        installed.clear();
        var tag = metadata.getCompound("installed_extensions");
        for (var id : conditions.keySet())
            if (tag.getBoolean(id))
                installed.add(id);
        schedule();
    }
}
