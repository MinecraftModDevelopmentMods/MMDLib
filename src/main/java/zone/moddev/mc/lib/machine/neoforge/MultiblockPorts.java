package zone.moddev.mc.lib.machine.neoforge;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import zone.moddev.mc.lib.machine.multiblock.MemberLink;
import zone.moddev.mc.lib.machine.multiblock.MultiblockInstance;
import zone.moddev.mc.lib.machine.multiblock.StructurePort;

/**
 * Formation-bound capability adapters. Retained wrappers become inert after
 * unlink/reformation.
 */
public final class MultiblockPorts {
    private MultiblockPorts() {
    }
    public static void register(RegisterCapabilitiesEvent event,
        BlockEntityType<?>... types) {
        for (var type : types) {
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type,
                MultiblockPorts::items);
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, type,
                MultiblockPorts::fluids);
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type,
                MultiblockPorts::energy);
        }
    }
    private record Binding(MultiblockInstance instance, MemberLink link,
        BlockPos position, Direction side, StructurePort port, UUID formation,
        long revision) {
        MultiblockResources resources() {
            var level = instance.owner().getLevel();
            if (level == null || level.isClientSide
                || !level.hasChunkAt(instance.owner().getBlockPos())
                || level.getBlockEntity(
                    instance.owner().getBlockPos()) != instance.owner()
                || !formation.equals(instance.formation())
                || revision != instance.revision()
                || !instance.owns(position, link) || !instance.ready())
                return null;
            return instance.owner() instanceof MultiblockResources resources
                ? resources
                : null;
        }
        IItemHandler items() {
            var r = resources();
            return r == null ? null : r.multiblockItems(port.resource(), side);
        }
        IFluidHandler fluids() {
            var r = resources();
            return r == null ? null : r.multiblockFluids(port.resource(), side);
        }
        IEnergyStorage energy() {
            var r = resources();
            return r == null ? null : r.multiblockEnergy(port.resource(), side);
        }
    }
    private static Binding binding(BlockEntity entity, Direction side,
        StructurePort.Kind kind) {
        var level = entity.getLevel();
        if (level == null || level.isClientSide)
            return null;
        var instance = MultiblockMembers.resolve(level, entity.getBlockPos());
        if (instance == null || !instance.ready())
            return null;
        var link = MultiblockMembers.INSTANCE.link(level, entity.getBlockPos());
        for (var port : instance.definition().ports())
            if (port.kind() == kind && port.member().equals(link.member())
                && port.exposes(
                    side == null ? null : instance.transform().local(side)))
                return new Binding(instance, link, entity.getBlockPos(), side,
                    port, instance.formation(), instance.revision());
        return null;
    }
    public static IItemHandler items(BlockEntity entity, Direction side) {
        var binding = binding(entity, side, StructurePort.Kind.ITEMS);
        if (binding == null || binding.items() == null)
            return null;
        return PortViews.items(binding::items, binding.port.input(),
            binding.port.output(), null, stack -> true);
    }
    public static IFluidHandler fluids(BlockEntity entity, Direction side) {
        var binding = binding(entity, side, StructurePort.Kind.FLUIDS);
        if (binding == null || binding.fluids() == null)
            return null;
        return PortViews.fluids(binding::fluids, binding.port.input(),
            binding.port.output(), null);
    }
    public static IEnergyStorage energy(BlockEntity entity, Direction side) {
        var binding = binding(entity, side, StructurePort.Kind.ENERGY);
        if (binding == null || binding.energy() == null)
            return null;
        return PortViews.energy(binding::energy, binding.port.input(),
            binding.port.output());
    }
}
