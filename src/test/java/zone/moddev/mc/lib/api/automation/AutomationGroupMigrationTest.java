package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import org.junit.jupiter.api.Test;
class AutomationGroupMigrationTest {
    private static CompoundTag fullGroup() {
        var group = new CompoundTag();
        var contents = new ListTag();
        for (int i = 0; i < 2 * AutomationInventory.COLUMNS; i++) {
            var entry = new CompoundTag();
            entry.putString("id", "example:module");
            contents.add(entry);
        }
        group.put("contents", contents);
        group.put("sides", new CompoundTag());
        return group;
    }

    private static CompoundTag escrow() {
        var state = new CompoundTag();
        state.putString("resource", "mmdlib:items");
        var item = new CompoundTag();
        item.putString("id", "minecraft:diamond");
        state.put("item", item);
        return state;
    }

    @Test
    void cursorOnlyRecordsLeaveRoomForModulesAndEscrow() {
        var root = new CompoundTag();
        var automation = new CompoundTag();
        var groups = new CompoundTag();
        var transfers = new CompoundTag();
        root.put("automation", automation);
        automation.put("groups", groups);
        automation.put("transfers", transfers);
        var target = fullGroup();
        var source = fullGroup();
        groups.put("new", target);
        groups.put("old", source);
        var to = target.getList("contents", net.minecraft.nbt.Tag.TAG_COMPOUND);
        var from = source.getList("contents",
            net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < AutomationInventory.SLOTS_PER_GROUP; i++) {
            if (i % AutomationInventory.COLUMNS != 3)
                to.set(i, new CompoundTag());
            if (i % AutomationInventory.COLUMNS != 1)
                from.set(i, new CompoundTag());
        }
        var idle = new CompoundTag();
        idle.putInt("cursor", 4);
        transfers.put("old/0", idle.copy());
        idle.putString("resource", "mmdlib:items");
        transfers.put("new/0", idle);
        transfers.put("new/1", escrow());
        transfers.put("old/2", escrow());
        var saved = AutomationGroupMigration.merge(root, "new", "old")
            .getCompound("automation");
        var merged = saved.getCompound("groups");
        var contents = merged.getCompound("new").getList("contents",
            net.minecraft.nbt.Tag.TAG_COMPOUND);
        assertEquals(false, merged.contains("old"));
        assertEquals(from.getCompound(1), contents.getCompound(0));
        assertEquals(from.getCompound(1 + AutomationInventory.COLUMNS),
            contents.getCompound(AutomationInventory.COLUMNS));
        assertEquals(java.util.Set.of("new/1", "new/2"),
            saved.getCompound("transfers").getAllKeys());
        assertEquals(escrow(),
            saved.getCompound("transfers").getCompound("new/2"));
    }

    @Test
    void overflowNeverReappliesSettingsOrReinstallsModules() {
        var root = new CompoundTag();
        var automation = new CompoundTag();
        var groups = new CompoundTag();
        var transfers = new CompoundTag();
        root.put("automation", automation);
        automation.put("groups", groups);
        automation.put("transfers", transfers);
        var old = fullGroup();
        old.getCompound("sides").putString("front", "input");
        groups.put("old", old);
        groups.put("new", fullGroup());
        transfers.put("old/0", escrow());
        var migrated = AutomationGroupMigration.merge(root, "new", "old");
        var saved = migrated.getCompound("automation");
        var target = saved.getCompound("groups").getCompound("new");
        assertEquals("input", target.getCompound("sides").getString("front"));
        target.getCompound("sides").putString("front", "disabled");
        var slots = target.getList("contents",
            net.minecraft.nbt.Tag.TAG_COMPOUND);
        slots.set(0, new CompoundTag());
        slots.set(AutomationInventory.COLUMNS, new CompoundTag());
        assertEquals(old.get("contents"),
            saved.getCompound("groups").getCompound("old").get("contents"));
        assertEquals(transfers, saved.getCompound("transfers"));
        assertEquals(migrated.copy(),
            AutomationGroupMigration.merge(migrated, "new", "old"));
    }

    @Test
    void retiredIdCanBecomeAMigrationTargetWithoutReactivatingOverflow() {
        var root = new CompoundTag();
        var automation = new CompoundTag();
        var groups = new CompoundTag();
        var transfers = new CompoundTag();
        root.put("automation", automation);
        automation.put("groups", groups);
        automation.put("transfers", transfers);
        groups.put("old", fullGroup());
        groups.put("full", fullGroup());
        var replacement = fullGroup();
        replacement.getCompound("sides").putString("front", "output");
        groups.put("replacement", replacement);
        transfers.put("old/0", escrow());
        var first = AutomationGroupMigration.merge(root, "full", "old");
        var second = AutomationGroupMigration.merge(first, "old", "replacement")
            .getCompound("automation");
        var moved = second.getCompound("groups");
        assertEquals(replacement, moved.getCompound("old"));
        assertEquals(false, moved.contains("replacement"));
        var retired = moved.getAllKeys().stream()
            .filter(id -> !id.equals("full") && !id.equals("old")).findFirst()
            .orElseThrow();
        assertEquals(first.getCompound("automation").getCompound("groups")
            .getCompound("old"), moved.getCompound(retired));
        var pending = second.getCompound("transfers");
        assertEquals(java.util.Set.of(retired + "/0"), pending.getAllKeys());
        assertEquals(escrow(), pending.getCompound(retired + "/0"));
    }

    @Test
    void renamePreservesMislabeledFluidAndOpaqueCustomCargo() {
        var root = new CompoundTag();
        var automation = new CompoundTag();
        var groups = new CompoundTag();
        var transfers = new CompoundTag();
        root.put("automation", automation);
        automation.put("groups", groups);
        automation.put("transfers", transfers);
        groups.put("old", fullGroup());
        var water = new CompoundTag();
        water.putString("id", "minecraft:water");
        water.putInt("amount", 750);
        var stale = new CompoundTag();
        stale.putString("resource", "mmdlib:items");
        stale.put("fluid", water);
        transfers.put("old/0", stale);
        var custom = stale.copy();
        custom.putString("resource", "example:custom");
        transfers.put("old/1", custom);

        var moved = AutomationGroupMigration.merge(root, "new", "old")
            .getCompound("automation").getCompound("transfers");
        assertEquals(water, moved.getCompound("new/0").get("fluid"));
        assertEquals("mmdlib:fluids",
            AutomationTransfers.savedType(moved.getCompound("new/0")));
        assertEquals(custom, moved.getCompound("new/1"));
        assertEquals("example:custom", AutomationTransfers.savedType(custom));
    }

    @Test
    void renameMovesPendingTransfersOnce() {
        var root = new CompoundTag();
        var automation = new CompoundTag();
        var groups = new CompoundTag();
        var transfers = new CompoundTag();
        root.put("automation", automation);
        automation.put("groups", groups);
        automation.put("transfers", transfers);
        groups.put("old", new CompoundTag());
        transfers.put("old/2", escrow());
        var moved = AutomationGroupMigration.merge(root, "new", "old");
        assertEquals(true, moved.getCompound("automation")
            .getCompound("transfers").contains("new/2"));
        assertEquals(true, groups.contains("old"));
        assertEquals(moved,
            AutomationGroupMigration.merge(moved, "new", "old"));
    }
}
