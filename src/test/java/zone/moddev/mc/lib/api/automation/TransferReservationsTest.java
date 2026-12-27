package zone.moddev.mc.lib.api.automation;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TransferReservationsTest {
    @Test
    void sharedCapacityAndCancellation() {
        var ledger = new TransferReservations<String, String>();
        var a = ledger.reserve("tank", "water", 7, n -> n);
        var b = ledger.reserve("tank", "water", Long.MAX_VALUE,
            n -> Math.min(n, 10));
        assertEquals(3, b.remaining());
        assertEquals(0, ledger.reserve("tank", "lava", 1, n -> n).remaining());
        a.delivered(2);
        assertEquals(8, ledger.reserved("tank"));
        a.close();
        a.close();
        assertEquals(3, ledger.reserved("tank"));
        b.close();
        assertEquals(0, ledger.reserved("tank"));
    }
}
