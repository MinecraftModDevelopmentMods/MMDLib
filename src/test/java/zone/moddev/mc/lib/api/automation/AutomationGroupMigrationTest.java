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
        transfers.put("old/0", new CompoundTag());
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
    void renameMovesPendingTransfersOnce() {
        var root = new CompoundTag();
        var automation = new CompoundTag();
        var groups = new CompoundTag();
        var transfers = new CompoundTag();
        root.put("automation", automation);
        automation.put("groups", groups);
        automation.put("transfers", transfers);
        groups.put("old", new CompoundTag());
        transfers.put("old/2", new CompoundTag());
        var moved = AutomationGroupMigration.merge(root, "new", "old");
        assertEquals(true, moved.getCompound("automation")
            .getCompound("transfers").contains("new/2"));
        assertEquals(true, groups.contains("old"));
        assertEquals(moved,
            AutomationGroupMigration.merge(moved, "new", "old"));
    }
}
