package zone.moddev.mc.lib.machine.neoforge;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;

import zone.moddev.mc.lib.api.util.ChangeSignal;
import zone.moddev.mc.lib.machine.definition.MachineExtension;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity.ExtensionStatus;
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
    private final Set<String> retracted = new HashSet<>();
    private final DefinedMachineEntity owner;
    // Captured item placements and unpacking own their complete footprint.
    boolean plannedFootprint;
    private VisualVariables variables;
    private final Map<String, ExtensionStatus> reported = new HashMap<>();
    final ChangeSignal changes = new ChangeSignal();

    String status(MachineExtension spec) {
        return reported.getOrDefault(spec.id(),
            spec.when() == null
                ? ExtensionStatus.MISSING
                : ExtensionStatus.INACTIVE)
            .name();
    }

    void publish() {
        boolean changed = false;
        for (var spec : owner.definition.behavior().extensions()) {
            var status = owner.extensionStatus(spec);
            changed |= reported.put(spec.id(), status) != status;
            // A remote chunk can unload without a block or input change.
            // Reuse the deferred retry so an idle owner also republishes
            // status and invalidates dependent ports without loading chunks.
            if (status != ExtensionStatus.INACTIVE
                && spec.crossesChunk(owner.getBlockPos(), owner.facing()))
                retryLater();
        }
        if (changed) {
            changes.changed();
            FeatureSync.send(owner);
        }
    }

    void writeClient(CompoundTag tag) {
        if (reported.isEmpty())
            return;
        var states = new CompoundTag();
        reported.forEach((id, status) -> states.putString(id, status.name()));
        tag.put("extension_status", states);
    }

    void readClient(CompoundTag tag) {
        var states = tag.getCompound("extension_status");
        boolean changed = false;
        for (var spec : owner.definition.behavior().extensions()) {
            if (!states.contains(spec.id()))
                continue;
            ExtensionStatus status;
            try {
                status = ExtensionStatus.valueOf(states.getString(spec.id()));
            } catch (IllegalArgumentException unknown) {
                // Keep the last known status and apply the rest of the update.
                continue;
            }
            changed |= reported.put(spec.id(), status) != status;
        }
        if (changed)
            changes.changed();
    }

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
        if (owner.getLevel() != null && owner.getLevel().isClientSide)
            return reported.getOrDefault(spec.id(),
                ExtensionStatus.INACTIVE) != ExtensionStatus.INACTIVE;
        return requested.computeIfAbsent(spec.id(), key -> {
            var condition = conditions.get(key);
            return condition.test(variables.snapshot(condition.variables()));
        });
    }

    // A blocked first activation must still be tried when auto-repair is
    // disabled.
    boolean shouldInstall(MachineExtension spec) {
        return spec.autoRepair() || retracted.contains(spec.id())
            || spec.when() != null && !installed.contains(spec.id());
    }

    // Intact parts withdrawn for a move or an atomic group can return.
    void retract(MachineExtension spec) {
        if (!spec.autoRepair() && retracted.add(spec.id()))
            owner.setChanged();
    }

    void mark(MachineExtension spec, boolean present) {
        if (retracted.remove(spec.id()))
            owner.setChanged();
        if (spec.when() != null && !spec.autoRepair()
            && (present
                ? installed.add(spec.id())
                : installed.remove(spec.id())))
            owner.setChanged();
    }

    void save(CompoundTag metadata) {
        if (!retracted.isEmpty()) {
            var pending = new CompoundTag();
            retracted.forEach(id -> pending.putBoolean(id, true));
            metadata.put("retracted_extensions", pending);
        }
        if (installed.isEmpty())
            return;
        var tag = new CompoundTag();
        installed.forEach(id -> tag.putBoolean(id, true));
        metadata.put("installed_extensions", tag);
    }

    void load(CompoundTag metadata) {
        requested.clear();
        installed.clear();
        retracted.clear();
        var pending = metadata.getCompound("retracted_extensions");
        for (var spec : owner.definition.behavior().extensions())
            if (!spec.autoRepair() && pending.getBoolean(spec.id()))
                retracted.add(spec.id());
        var tag = metadata.getCompound("installed_extensions");
        for (var id : conditions.keySet())
            if (tag.getBoolean(id))
                installed.add(id);
        schedule();
    }
}
