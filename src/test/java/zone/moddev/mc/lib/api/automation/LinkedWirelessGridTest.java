package zone.moddev.mc.lib.api.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;

class LinkedWirelessGridTest {
    @Test
    void onlyAcceptedEnergyLeavesTheSender() {
        var source = new EnergyBuffer(100, 100);
        source.setStored(100);
        var sink = new EnergyBuffer(100, 100) {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                return simulate
                    ? amount
                    : super.receiveEnergy(Math.min(amount, 7), false);
            }
        };
        assertEquals(7,
            LinkedWirelessGrid.transfer(50, sink,
                n -> source.extractEnergy(n, false), source::refundExtraction,
                () -> true));
        assertEquals(93, source.stored());
        assertEquals(7, source.extracted().intValueExact());
        assertEquals(0, source.inserted().intValueExact());
        assertEquals(7, sink.stored());
    }

    @Test
    void invalidationDuringExtractionRefundsTheEntireOffer() {
        var source = new EnergyBuffer(100, 100);
        var sink = new EnergyBuffer(100, 100);
        source.setStored(100);
        var active = new AtomicBoolean(true);
        source.onChange(() -> active.set(false));
        assertEquals(0,
            LinkedWirelessGrid.transfer(30, sink,
                n -> source.extractEnergy(n, false), source::refundExtraction,
                active::get));
        assertEquals(100, source.stored());
        assertEquals(0, sink.stored());
        assertEquals(0, source.extracted().intValueExact());
    }
}
