package zone.moddev.mc.lib.api.automation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public final class AutomationGroupMigration {
    private static final String RECOVERY_ONLY = "mmdlib_recovery_only";

    private AutomationGroupMigration() {
    }

    /**
     * Merge configured faces and keep each automation add-on with its filter
     * and pending transfer.
     */
    public static CompoundTag merge(CompoundTag data, String target,
        String... sources) {
        var groups = data.getCompound("automation").getCompound("groups");

        CompoundTag result = data;
        for (String source : sources) {
            if (source.equals(target)
                || !groups.contains(source, Tag.TAG_COMPOUND)
                || groups.getCompound(source).getBoolean(RECOVERY_ONLY))
                continue;
            if (result == data) {
                result = data.copy();
                groups = result.getCompound("automation").getCompound("groups");
            }
            var transfers = result.getCompound("automation")
                .getCompound("transfers");
            isolateRecovery(groups, transfers, target);
            discardIdle(transfers, target);
            discardIdle(transfers, source);
            if (!groups.contains(target)) {
                if (hasTransfers(transfers, target))
                    throw new IllegalArgumentException(
                        "Destination has orphan transfers");
                rename(groups, transfers, source, target);
            } else {
                mergeGroup(groups, transfers, source, target);
            }
        }
        return result;
    }

    // A retired ID may become a live group or a migration destination again.
    // '@' is outside ResourceGroup's ID alphabet. Keep the overflow and its
    // escrow together for dropAll, even across repeated reuse of the same ID.
    static void isolateRecovery(CompoundTag groups, CompoundTag transfers,
        String id) {
        if (!groups.getCompound(id).getBoolean(RECOVERY_ONLY))
            return;
        int next = 0;
        String retired;
        do {
            retired = "@recovery_" + next++;
        } while (groups.contains(retired) || hasTransfers(transfers, retired));
        rename(groups, transfers, id, retired);
    }

    private static boolean hasTransfers(CompoundTag transfers, String id) {
        for (int i = 0; i < AutomationInventory.COLUMNS; i++)
            if (transfers.contains(id + "/" + i))
                return true;
        return false;
    }

    private static void rename(CompoundTag groups, CompoundTag transfers,
        String source, String target) {
        groups.put(target, groups.getCompound(source));
        groups.remove(source);
        for (int i = 0; i < AutomationInventory.COLUMNS; i++)
            moveTransfer(transfers, source + "/" + i, target + "/" + i);
    }

    // A transfer record outlives the module. Only actual escrow needs a column.
    private static void discardIdle(CompoundTag transfers, String group) {
        for (int i = 0; i < AutomationInventory.COLUMNS; i++) {
            String key = group + "/" + i;
            if (!transfers.contains(key, Tag.TAG_COMPOUND))
                continue;
            var state = transfers.getCompound(key);
            String type = AutomationTransfers.savedType(state);
            if (type.isEmpty()) {
                // Older saves lack a type. Preserve any unfamiliar payload.
                if (java.util.Set.of("cursor", "face", "batch", "cost", "input")
                    .containsAll(state.getAllKeys()))
                    transfers.remove(key);
            } else if (AutomationTransfers.recovery(type, state).isEmpty()) {
                transfers.remove(key);
            }
        }
    }

    private static void mergeGroup(CompoundTag groups, CompoundTag transfers,
        String source, String target) {
        var previous = groups.getCompound(source);
        var merged = groups.getCompound(target);
        var sides = previous.getCompound("sides");
        if (!merged.contains("sides"))
            merged.put("sides", new CompoundTag());
        for (String face : sides.getAllKeys()) {
            String mode = sides.getString(face);
            var result = merged.getCompound("sides");
            String old = result.getString(face);
            if (mode.equals("disabled") || mode.isEmpty())
                continue;
            result.putString(face,
                old.isEmpty() || old.equals("disabled") || old.equals(mode)
                    ? mode
                    : "both");
        }
        // If any contents remain, preserve them for drops without applying the
        // old modes or reinstalling modules on subsequent loads.
        previous.remove("sides");
        previous.putBoolean(RECOVERY_ONLY, true);
        int columns = AutomationInventory.COLUMNS;
        var from = previous.getList("contents", Tag.TAG_COMPOUND);
        var to = merged.getList("contents", Tag.TAG_COMPOUND);
        if (from.size() != 2 * columns || to.size() != 2 * columns)
            return;
        int dest = 0;
        for (int i = 0; i < columns; i++) {
            String key = source + "/" + i;
            if (from.getCompound(i).isEmpty()
                && from.getCompound(i + columns).isEmpty()
                && !transfers.contains(key))
                continue;
            while (dest < columns && (!to.getCompound(dest).isEmpty()
                || !to.getCompound(dest + columns).isEmpty()
                || transfers.contains(target + "/" + dest)))
                dest++;
            // The library preserves any remaining old-group contents and
            // transfers for recovery on break.
            if (dest == columns)
                return;
            to.set(dest, from.set(i, new CompoundTag()));
            to.set(dest + columns, from.set(i + columns, new CompoundTag()));
            moveTransfer(transfers, key, target + "/" + dest);
            dest++;
        }
        groups.remove(source);
    }

    private static void moveTransfer(CompoundTag transfers, String from,
        String to) {
        if (transfers.contains(from)) {
            transfers.put(to, transfers.getCompound(from));
            transfers.remove(from);
        }
    }
}
