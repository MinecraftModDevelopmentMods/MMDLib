package zone.moddev.mc.lib.machine.neoforge;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import net.neoforged.neoforge.common.CommonHooks;

import zone.moddev.mc.lib.api.automation.AutomationInventory;
import zone.moddev.mc.lib.api.capabilities.IoMode;
import zone.moddev.mc.lib.api.capabilities.RelativeFace;

/**
 * Server operations used by the MMD wrench. The interaction router checks build
 * permissions.
 */
public final class WrenchActions {
    private WrenchActions() {
    }
    private static AutomationInventory automation(BaseMachine machine) {
        if (machine instanceof DefinedMachineEntity defined
            && defined.definition.behavior().automation().declared())
            return defined.resources.automation();
        return machine.screenAutomation();
    }
    public static boolean pickup(BaseMachine machine, ServerPlayer player,
        ItemStack tool) {
        var level = player.serverLevel();
        var pos = machine.getBlockPos();
        var state = machine.getBlockState();
        if (machine.multiblock() != null || level.getBlockEntity(pos) != machine
            || !player.mayBuild() || !level.mayInteract(player, pos))
            return false;
        if (CommonHooks
            .fireBlockBreak(level, player.gameMode.getGameModeForPlayer(),
                player, pos, state)
            .isCanceled() || level.getBlockEntity(pos) != machine
            || level.getBlockState(pos) != state)
            return false;
        if (!MachineExtensions.editable(level, state, pos, player))
            return false;
        var packed = MachinePackageItem.pack(machine, level.registryAccess());
        if (packed.isEmpty() || !machine.removeForPackaging())
            return false;
        player.getInventory().placeItemBackInInventory(packed);
        return true;
    }
    public static boolean rotate(BaseMachine machine) {
        return rotate(machine, null);
    }
    public static boolean rotate(BaseMachine machine, ServerPlayer player) {
        var level = machine.getLevel();
        var pos = machine.getBlockPos();
        if (level == null || level.isClientSide()
            || machine.multiblock() != null
            || level.getBlockEntity(pos) != machine)
            return false;
        var state = machine.getBlockState();
        var next = state.rotate(Rotation.CLOCKWISE_90);
        if (machine instanceof DefinedMachineEntity defined
            && state.getBlock() instanceof DefinedMachineBlock block) {
            var allowed = defined.definition.behavior().facing().directions();
            var order = java.util.List.of(Direction.NORTH, Direction.EAST,
                Direction.SOUTH, Direction.WEST, Direction.UP, Direction.DOWN);
            var current = state.getValue(block.facingProperty());
            for (int i = 1; i < order.size(); i++) {
                var candidate = order
                    .get((order.indexOf(current) + i) % order.size());
                if (allowed.contains(candidate)) {
                    next = state.setValue(block.facingProperty(), candidate);
                    break;
                }
            }
        }
        if (next == state
            || !MachineExtensions.rotate(level, pos, state, next, player))
            return false;
        level.invalidateCapabilities(pos);
        machine.setChanged();
        return true;
    }
    private static String type(BaseMachine machine) {
        return BuiltInRegistries.BLOCK
            .getKey(machine.getBlockState().getBlock()).toString();
    }
    /**
     * Explicit settings only. Never serialize the block entity, inventories or
     * installed modules.
     */
    public static CompoundTag copy(BaseMachine machine) {
        var inventory = automation(machine);
        var redstone = machine.screenRedstone();
        if (inventory == null && redstone == null)
            return null;
        var tag = new CompoundTag();
        tag.putString("block", type(machine));
        var groups = new CompoundTag();
        if (inventory != null)
            for (var group : inventory.groups()) {
                int[] sides = new int[6];
                for (var face : RelativeFace.values())
                    sides[face.ordinal()] = group.sides().get(face).ordinal();
                groups.putIntArray(group.definitionKey(), sides);
            }
        tag.put("groups", groups);
        if (redstone != null)
            tag.put("redstone",
                redstone.save(machine.getLevel().registryAccess()).copy());
        return tag;
    }
    public static boolean paste(BaseMachine machine, CompoundTag tag) {
        var level = machine.getLevel();
        if (level == null || level.isClientSide()
            || !type(machine).equals(tag.getString("block"))
            || !tag.contains("groups", Tag.TAG_COMPOUND))
            return false;
        var inventory = automation(machine);
        var redstone = machine.screenRedstone();
        var groups = tag.getCompound("groups");
        if (groups.size() != (inventory == null ? 0 : inventory.groups().size())
            || (redstone != null) != tag.contains("redstone", Tag.TAG_COMPOUND))
            return false;
        var modes = IoMode.values();
        if (inventory != null)
            for (var group : inventory.groups()) {
                var sides = groups.getIntArray(group.definitionKey());
                if (sides.length != 6)
                    return false;
                for (var face : RelativeFace.values()) {
                    int index = sides[face.ordinal()];
                    if (index < 0 || index >= modes.length
                        || !group.supports(face, modes[index]))
                        return false;
                }
            }
        if (inventory != null)
            for (var group : inventory.groups()) {
                var sides = groups.getIntArray(group.definitionKey());
                for (var face : RelativeFace.values())
                    group.sides().set(face, modes[sides[face.ordinal()]]);
            }
        if (redstone != null) {
            redstone.load(tag.getCompound("redstone"), level.registryAccess());
            redstone.readInputs();
            redstone.updateOutputs();
        }
        machine.setChanged();
        level.invalidateCapabilities(machine.getBlockPos());
        level.sendBlockUpdated(machine.getBlockPos(), machine.getBlockState(),
            machine.getBlockState(), Block.UPDATE_ALL);
        return true;
    }
}
