package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.nbt.CompoundTag;

import org.junit.jupiter.api.Test;
class AutomationGroupMigrationTest {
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
