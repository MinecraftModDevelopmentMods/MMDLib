package zone.moddev.mc.lib.machine.feature;
import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.resources.ResourceLocation;

import org.junit.jupiter.api.Test;
class BatchProcessorTest {
    static class Example extends BatchProcessor {
        boolean ready;
        Example() {
            super(1, "power", 0, ResourceLocation.parse("test:run"));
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
