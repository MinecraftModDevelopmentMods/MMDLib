package zone.moddev.mc.lib.common.item;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import zone.moddev.mc.lib.machine.neoforge.BaseMachine;
import zone.moddev.mc.lib.machine.neoforge.BlockItemInteraction;
import zone.moddev.mc.lib.machine.neoforge.MachineItemInteractions;
import zone.moddev.mc.lib.machine.neoforge.WrenchActions;

public final class MMDWrenchItem extends Item implements BlockItemInteraction {
    private static final String MODE = "mmdlib:wrench_mode",
        CLIP = "mmdlib:wrench_settings";
    public enum Mode {
        PICKUP, ROTATE, COPY, PASTE;
        Component label() {
            return Component.translatable(
                "item.mmdlib.mmd_wrench." + name().toLowerCase(Locale.ROOT));
        }
    }
    public MMDWrenchItem() {
        super(new Item.Properties().stacksTo(1));
    }
    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
            .copyTag();
    }
    public static Mode mode(ItemStack stack) {
        String value = data(stack).getString(MODE);
        for (var mode : Mode.values())
            if (mode.name().equals(value))
                return mode;
        return Mode.PICKUP;
    }
    private static void select(ItemStack stack, ServerPlayer player, Mode mode,
        CompoundTag clip) {
        var tag = data(stack);
        tag.putString(MODE, mode.name());
        if (clip != null)
            tag.put(CLIP, clip);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        player.displayClientMessage(Component.translatable(clip == null
            ? "item.mmdlib.mmd_wrench.mode"
            : "item.mmdlib.mmd_wrench.copied", mode.label()), true);
    }
    private static void cycle(ItemStack stack, ServerPlayer player) {
        var modes = Mode.values();
        select(stack, player, modes[(mode(stack).ordinal() + 1) % modes.length],
            null);
    }
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player,
        InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown() || player.isSpectator())
            return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer server)
            cycle(stack, server);
        return InteractionResultHolder.sidedSuccess(stack,
            level.isClientSide());
    }
    @Override
    public boolean matches(UseOnContext context) {
        return context.isSecondaryUseActive()
            || MachineItemInteractions.owner(context) instanceof BaseMachine;
    }
    @Override
    public void perform(ServerPlayer player, UseOnContext context) {
        var stack = context.getItemInHand();
        if (context.isSecondaryUseActive()) {
            cycle(stack, player);
            return;
        }
        if (!(MachineItemInteractions
            .owner(context) instanceof BaseMachine machine)
            || !player.mayBuild() || machine.isRemoved()
            || !player.serverLevel().mayInteract(player, machine.getBlockPos()))
            return;
        String message = "unsupported";
        switch (mode(stack)) {
            case PICKUP -> {
                if (WrenchActions.pickup(machine, player, stack))
                    return;
            }
            case ROTATE -> {
                if (WrenchActions.rotate(machine, player))
                    return;
            }
            case COPY -> {
                var settings = WrenchActions.copy(machine);
                if (settings != null) {
                    select(stack, player, Mode.PASTE, settings);
                    return;
                }
            }
            case PASTE -> {
                var tag = data(stack);
                message = !tag.contains(CLIP)
                    ? "empty"
                    : WrenchActions.paste(machine, tag.getCompound(CLIP))
                        ? "pasted"
                        : "incompatible";
            }
        }
        player.displayClientMessage(
            Component.translatable("item.mmdlib.mmd_wrench." + message), true);
    }
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
        List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.mmdlib.mmd_wrench.mode",
            mode(stack).label()));
        lines.add(Component.translatable("item.mmdlib.mmd_wrench.cycle")
            .withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
