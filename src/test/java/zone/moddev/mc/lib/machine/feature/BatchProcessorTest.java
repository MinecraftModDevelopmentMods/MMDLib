package zone.moddev.mc.lib.machine.feature;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;
import zone.moddev.mc.lib.machine.inventory.MachineInventory;
import zone.moddev.mc.lib.machine.neoforge.StorageGroups;
class BatchProcessorTest {
    static class Example extends BatchProcessor {
        boolean ready;
        Example() {
            this(0);
        }
        Example(int rate) {
            super(1, "energy", rate, ResourceLocation.parse("test:run"));
        }
        protected int chooseBatch(ProcessorMachine host, int mode) {
            return 0;
        }
        protected boolean hasInputs(ProcessorMachine host, int recipe) {
            return true;
        }
        protected boolean hasOutputSpace(ProcessorMachine host, int recipe) {
            return true;
        }
        protected int duration(int recipe) {
            return 2;
        }
        protected boolean finishBatch(ProcessorMachine host, int recipe) {
            return ready;
        }
        void step() {
            process(variables, null, 1);
        }
    }
    private record Host(MachineInventory resources)
        implements ProcessorMachine {
        public Level level() {
            return null;
        }
        public BlockPos position() {
            return BlockPos.ZERO;
        }
        public BlockState blockState() {
            return null;
        }
        public ItemStack item() {
            return ItemStack.EMPTY;
        }
        public void changed() {
        }
        public void remove() {
        }
        public boolean removed() {
            return false;
        }
    }

    @Test
    void blockedCompletionChargesBothCostsOnceAcrossReload() {
        var buffer = new EnergyBuffer(90, 90);
        buffer.setStored(90);
        var host = new Host(MachineInventory.builder()
            .group("energy", StorageGroups.energy(buffer)).build());
        var before = new Example(40);
        before.operatingCost(5).initialize("test", host);
        before.tick(null);
        assertEquals(45, buffer.stored());
        before.tick(null);
        assertEquals(2, before.batchProgress());
        assertEquals(0, buffer.stored());
        var after = new Example(40);
        after.operatingCost(5).initialize("test", host);
        after.restore(before.state());
        after.tick(null);
        assertEquals(2, after.batchProgress());
        after.ready = true;
        after.tick(null);
        assertEquals(0, after.batchDuration());
        assertEquals(90, buffer.used().intValueExact());
    }

    @Test
    void orphanedProgressCannotPayForANewBatch() {
        var saved = new Example();
        saved.step();
        saved.step();
        var partial = saved.state();
        partial.remove("batch");
        var buffer = new EnergyBuffer(80, 80);
        buffer.setStored(80);
        var host = new Host(MachineInventory.builder()
            .group("energy", StorageGroups.energy(buffer)).build());
        var after = new Example(40);
        after.initialize("test", host);
        after.restore(partial);
        after.ready = true;
        after.tick(null);
        assertEquals(1, after.batchProgress());
        assertEquals(40, buffer.stored());
        after.tick(null);
        assertEquals(0, after.batchDuration());
        assertEquals(0, buffer.stored());
    }

    @Test
    void resumesAtBlockedOutput() {
        var before = new Example();
        before.step();
        before.step();
        assertEquals(2, before.batchProgress());
        var after = new Example();
        after.restore(before.state());
        after.ready = true;
        after.step();
        assertEquals(0, after.batchProgress());
        assertEquals(0, after.batchDuration());
    }
}
