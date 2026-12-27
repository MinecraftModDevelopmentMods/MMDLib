package zone.moddev.mc.lib.machine.neoforge;

import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;

import zone.moddev.mc.lib.machine.definition.MachineDefinition;
import zone.moddev.mc.lib.machine.feature.PortableProcessor;

/** Generic item lifecycle delegates only to explicitly portable processors. */
public final class DefinedMachineItem extends BlockItem {
    private final PortableProcessor behavior;

    public DefinedMachineItem(DefinedMachineBlock block,
        MachineDefinition definition) {
        super(block,
            new Properties().stacksTo(definition.behavior().stackSize()));
        behavior = definition.behavior().portable()
            ? (PortableProcessor) definition.behavior().processor()
                .create(definition.processor(), null)
            : null;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!context.getLevel().hasChunkAt(context.getClickedPos()))
            return InteractionResult.FAIL;
        var exchange = MachineItemInteractions.interact(context);
        if (exchange != InteractionResult.PASS)
            return exchange;
        if (behavior != null) {
            var result = behavior.useItem(context);
            if (result != InteractionResult.PASS)
                return result;
        }
        return super.useOn(context);
    }

    @Override
    protected boolean canPlace(BlockPlaceContext context, BlockState state) {
        // The footprint preview checks dynamic collision with the carried
        // contents. Vanilla sees a full cube until the host exists.
        if (state.getBlock().hasDynamicShape())
            return !mustSurvive() || state.canSurvive(context.getLevel(),
                context.getClickedPos());
        return super.canPlace(context, state);
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var footprint = MachineExtensions.placement(context, state);
        if (footprint == null
            || !MachineNeighbours.placeController(level, pos, state))
            return false;
        // Include all children in NeoForge's captured placement so a veto
        // restores the entire footprint.
        if (MachineExtensions.install(level, pos, state, footprint))
            return true;
        if (level.getBlockState(pos) == state && level
            .getBlockEntity(pos) instanceof DefinedMachineEntity machine)
            machine.removeForPackaging();
        return false;
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (!MachineNeighbours.placementLoaded(context,
            context.getLevel().captureBlockSnapshots))
            return InteractionResult.FAIL;
        var payload = context.getItemInHand().copy();
        var result = super.place(context);
        if (behavior != null && result.consumesAction()
            && !context.getLevel().isClientSide()
            && context.getLevel().getBlockEntity(
                context.getClickedPos()) instanceof DefinedMachineEntity host
            && host.portable() != null) {
            host.portable().placed(payload);
            if (context.getPlayer() != null && context.getPlayer().isCreative()
                && behavior.hasContent(payload)) {
                // The outer creative interaction restores the original stack's
                // count. Replace the hand to keep transferred content consumed.
                host.afterPlacement(() -> {
                    var remainder = context.getItemInHand().copy();
                    remainder.shrink(1);
                    context.getPlayer().setItemInHand(context.getHand(),
                        remainder);
                });
            }
        }
        if (result.consumesAction() && !context.getLevel().isClientSide()
            && context.getLevel().getBlockEntity(
                context.getClickedPos()) instanceof DefinedMachineEntity host)
            host.afterPlacement(
                () -> host.notifyPlacement(context.getPlayer(), payload));
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
        List<Component> tooltip, TooltipFlag flags) {
        super.appendHoverText(stack, context, tooltip, flags);
        if (behavior != null)
            behavior.tooltip(stack, tooltip);
    }
}
