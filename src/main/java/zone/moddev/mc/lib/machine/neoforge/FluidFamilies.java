package zone.moddev.mc.lib.machine.neoforge;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluid;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Deferred source, flowing fluid, liquid block and bucket registrations under
 * the owning mod's namespace.
 */
public final class FluidFamilies {
    private final DeferredRegister<FluidType> TYPES;
    private final DeferredRegister<Fluid> FLUIDS;
    private final DeferredRegister.Blocks BLOCKS;
    private final DeferredRegister.Items BUCKETS;
    private final java.util.List<Family> entries = new java.util.ArrayList<>();

    public FluidFamilies(String namespace) {
        TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES,
            namespace);
        FLUIDS = DeferredRegister.create(Registries.FLUID, namespace);
        BLOCKS = DeferredRegister.createBlocks(namespace);
        BUCKETS = DeferredRegister.createItems(namespace);
    }

    public Family add(String name, int tint) {
        return add(name, tint,
            () -> new FluidType(FluidType.Properties.create()));
    }

    public Family add(String name, int tint,
        java.util.function.Supplier<FluidType> factory) {
        var family = new Family(name, tint, factory);
        entries.add(family);
        return family;
    }

    public java.util.List<Family> entries() {
        return java.util.List.copyOf(entries);
    }

    public void register(IEventBus bus) {
        TYPES.register(bus);
        FLUIDS.register(bus);
        BLOCKS.register(bus);
        BUCKETS.register(bus);
    }

    public final class Family {
        public final DeferredHolder<FluidType, FluidType> type;
        public final DeferredHolder<Fluid, BaseFlowingFluid.Source> source;
        public final DeferredHolder<Fluid, BaseFlowingFluid.Flowing> flowing;
        public final DeferredItem<BucketItem> bucket;
        public final int tint;
        public final DeferredBlock<LiquidBlock> block;

        private Family(String name, int tint,
            java.util.function.Supplier<FluidType> factory) {
            this.tint = tint;
            type = TYPES.register(name, factory);
            source = FLUIDS.register(name,
                () -> new BaseFlowingFluid.Source(properties()));
            flowing = FLUIDS.register("flowing_" + name,
                () -> new BaseFlowingFluid.Flowing(properties()));
            block = BLOCKS.register(name, () -> new LiquidBlock(source.get(),
                BlockBehaviour.Properties.ofFullCopy(Blocks.WATER)));
            bucket = BUCKETS.register(name + "_bucket",
                () -> new BucketItem(source.get(), new Item.Properties()
                    .craftRemainder(Items.BUCKET).stacksTo(1)));
        }

        private BaseFlowingFluid.Properties properties() {
            return new BaseFlowingFluid.Properties(type, source, flowing)
                .block(block).bucket(bucket);
        }
    }
}
