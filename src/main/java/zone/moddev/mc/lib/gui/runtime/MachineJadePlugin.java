package zone.moddev.mc.lib.gui.runtime;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import zone.moddev.mc.lib.machine.neoforge.DefinedMachineBlock;
import zone.moddev.mc.lib.machine.neoforge.DefinedMachineEntity;

/**
 * Discovered by Jade only. Ordinary machine classes have no Jade dependency.
 */
@WailaPlugin
public final class MachineJadePlugin implements IWailaPlugin {
    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(Provider.INSTANCE,
            DefinedMachineEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Provider.INSTANCE,
            DefinedMachineBlock.class);
    }

    public static void writeStats(ScreenHost machine, ServerLevel level,
        CompoundTag node) {
        var details = new net.minecraft.nbt.ListTag();
        ScreenStats.forHost(machine).read(machine, level.getGameTime()).stream()
            .findFirst().ifPresent(page -> page.lines().stream().limit(8)
                .forEach(line -> Provider.add(details, line, level)));
        node.put("details", details);
    }
    public static void appendStats(ITooltip tooltip, BlockAccessor accessor,
        CompoundTag node) {
        if (accessor.showDetails())
            Provider.append(tooltip, accessor, node, "details");
    }
    private enum Provider
        implements
            IBlockComponentProvider,
            IServerDataProvider<BlockAccessor> {
        INSTANCE;

        private static final ResourceLocation ID = ResourceLocation
            .parse("mmdlib:machine");

        @Override
        public ResourceLocation getUid() {
            return ID;
        }

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {

            if (!(accessor.getLevel() instanceof ServerLevel level)
                || !(accessor
                    .getBlockEntity() instanceof DefinedMachineEntity machine))
                return;
            var node = new CompoundTag();
            var lines = new net.minecraft.nbt.ListTag();
            var energy = machine.screenEnergy();
            if (energy != null)
                add(lines, Component.translatable("jade.mmdlib.energy",
                    energy.stored(), energy.capacity()), level);
            var processors = machine.features.allProcessors();
            for (int i = 0; i < processors.size() && lines.size() < 8; i++) {
                var processor = processors.get(i);
                var state = Component
                    .translatable("jade.mmdlib." + processor.executionStatus()
                        .name().toLowerCase(java.util.Locale.ROOT));
                var label = processor.displayName().copy().append(" — ")
                    .append(state);
                add(lines,
                    machine.getTime(i) > 0
                        ? Component.translatable("jade.mmdlib.progress", label,
                            machine.getProgress(i), machine.getTime(i))
                        : label,
                    level);
            }
            var tanks = machine.screenFluids();
            if (tanks != null)
                for (int i = 0; i < tanks.getTanks()
                    && lines.size() < 12; i++) {
                    var fluid = tanks.getFluidInTank(i);
                    if (!fluid.isEmpty())
                        add(lines,
                            Component.translatable("jade.mmdlib.fluid",
                                fluid.getHoverName(), fluid.getAmount()),
                            level);
                }
            node.put("summary", lines);
            if (machine.screenStatsDrawer())
                writeStats(machine, level, node);
            data.put(ID.toString(), node);
        }
        private static void add(net.minecraft.nbt.ListTag lines, Component line,
            ServerLevel level) {
            String json = Component.Serializer.toJson(line,
                level.registryAccess());
            if (json.length() <= 2048)
                lines.add(net.minecraft.nbt.StringTag.valueOf(json));
        }
        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor,
            IPluginConfig config) {
            var node = accessor.getServerData().getCompound(ID.toString());
            append(tooltip, accessor, node, "summary");
            if (accessor.showDetails())
                append(tooltip, accessor, node, "details");
        }
        private static void append(ITooltip tooltip, BlockAccessor accessor,
            CompoundTag node, String name) {
            var values = node.getList(name, net.minecraft.nbt.Tag.TAG_STRING);
            for (int i = 0; i < values.size(); i++) {
                var line = Component.Serializer.fromJson(values.getString(i),
                    accessor.getLevel().registryAccess());
                if (line != null)
                    tooltip.add(line);
            }
        }
    }
}
