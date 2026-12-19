package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigInteger;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;
class EnergyTransfersTest {
    @Test
    void disconnectDuringExtractionRefundsTheEntireTransfer() {
        var a = new EnergyBuffer(100, 100);
        var b = new EnergyBuffer(100, 100);
        var enabled = new AtomicBoolean(true);
        a.setStored(50);
        a.onChange(() -> enabled.set(false));
        assertEquals(0, EnergyTransfers.transfer(a, b, 10, enabled::get,
            excess -> fail("Unexpected overflow")));
        assertEquals(0, b.stored());
        assertEquals(50, a.stored());
        assertEquals(BigInteger.ZERO, a.extracted());
    }

    @Test
    void concurrentRefillReturnsOnlyOverflowToTheOwner() {
        var a = new EnergyBuffer(100, 100);
        var b = new EnergyBuffer(100, 100);
        var pending = new AtomicLong();
        a.setStored(100);
        a.onChange(() -> {
            a.onChange(() -> {
            });
            b.setStored(97);
            a.insert(6, false);
        });
        assertEquals(3,
            EnergyTransfers.transfer(a, b, 10, () -> true, pending::addAndGet));
        assertEquals(100, b.stored());
        assertEquals(100, a.stored());
        assertEquals(BigInteger.valueOf(3), a.extracted());
        assertEquals(3, pending.get());
    }

    @Test
    void receiverCapacityBoundsExtraction() {
        var a = new EnergyBuffer(100, 100, 100);
        var b = new EnergyBuffer(3, 3, 3);
        a.insert(50, false);
        assertEquals(3, EnergyTransfers.transfer(a, b, 10, () -> true,
            excess -> fail("Unexpected overflow")));
        assertEquals(47, a.stored());
        assertEquals(3, b.stored());
    }
}
