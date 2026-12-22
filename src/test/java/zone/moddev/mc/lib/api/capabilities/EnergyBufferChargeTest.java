package zone.moddev.mc.lib.api.capabilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class EnergyBufferChargeTest {
    @Test
    void transferUsesExternalReservationAndRefund() {
        var battery = new EnergyBuffer(100, 100);
        battery.setStored(80);
        var adapter = new EnergyBuffer(0, 0) {
            @Override
            public long stored() {
                return battery.stored();
            }
            @Override
            public long capacity() {
                return battery.capacity();
            }
            @Override
            public boolean reserve(long amount) {
                return amount <= 50 && battery.reserve(amount);
            }
            @Override
            public long refund(long amount) {
                return battery.refund(amount);
            }
        };
        assertNull(adapter.holdTransferCost(60));
        assertEquals(80, adapter.balance());
        var charge = adapter.holdTransferCost(50);
        assertEquals(30, battery.stored());
        assertEquals(80, adapter.balance());
        assertEquals(0, charge.settle(20));
        assertEquals(60, battery.stored());
        assertEquals(60, adapter.balance());
        assertThrows(IllegalStateException.class, () -> charge.settle(0));
    }

    @Test
    void provisionalHoldsAreSilentAndOverflowIsReturned() {
        var buffer = new EnergyBuffer(100, 100);
        buffer.setStored(100);
        var changes = new java.util.concurrent.atomic.AtomicInteger();
        buffer.onChange(changes::incrementAndGet);
        var cancelled = buffer.holdTransferCost(50);
        assertEquals(0, cancelled.settle(0));
        assertEquals(0, changes.get());
        var charge = buffer.holdTransferCost(40);
        assertEquals(30, buffer.insert(30, false));
        assertEquals(100, buffer.balance());
        assertEquals(10, charge.settle(20));
        assertEquals(100, buffer.stored());
        assertEquals(2, changes.get());
    }
}
