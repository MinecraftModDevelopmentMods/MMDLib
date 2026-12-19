package zone.moddev.mc.lib.api.automation;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;
import java.util.function.LongConsumer;

import net.neoforged.neoforge.energy.IEnergyStorage;

import zone.moddev.mc.lib.api.capabilities.EnergyBuffer;

/**
 * Single deliveries between already selected endpoints. Returns the accepted
 * FE.
 */
public final class EnergyTransfers {
    private EnergyTransfers() {
    }

    /** Persist any rejected FE that no longer fits in the source buffer. */
    public static long transfer(EnergyBuffer from, EnergyBuffer to, long limit,
        BooleanSupplier active, LongConsumer overflow) {
        if (from == to || limit <= 0 || !active.getAsBoolean())
            return 0;
        long space = to.insert(limit, true);
        if (space <= 0 || !active.getAsBoolean())
            return 0;
        long available = from.extract(space, false);
        // Extraction publishes storage changes synchronously. An observer
        // may disconnect either endpoint or fill either buffer.
        long moved = active.getAsBoolean() ? to.insert(available, false) : 0;
        if (available > moved) {
            long rejected = available - moved;
            long excess = rejected - from.refundExtraction(rejected);
            if (excess > 0)
                overflow.accept(excess);
        }
        return moved;
    }

    /** The refund callback owns any rejected FE even after disconnection. */
    public static int transfer(int limit, IEnergyStorage sink,
        IntUnaryOperator extract, IntConsumer refund, BooleanSupplier valid) {
        if (limit <= 0 || !valid.getAsBoolean())
            return 0;
        int space = Math.min(limit, sink.receiveEnergy(limit, true));
        if (space <= 0 || !valid.getAsBoolean())
            return 0;
        int sent = extract.applyAsInt(space);
        if (sent <= 0)
            return 0;
        int delivered = valid.getAsBoolean()
            ? Math.clamp(sink.receiveEnergy(sent, false), 0, sent)
            : 0;
        if (delivered < sent)
            refund.accept(sent - delivered);
        return delivered;
    }
}
