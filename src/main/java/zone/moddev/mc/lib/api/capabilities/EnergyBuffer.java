package zone.moddev.mc.lib.api.capabilities;

import java.util.function.Supplier;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;

import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.energy.IEnergyStorage;

import zone.moddev.mc.lib.api.stats.Statistics;
import zone.moddev.mc.lib.api.stats.StatsProvider;
import zone.moddev.mc.lib.api.util.ChangeSignal;

/**
 * A machine's energy, counted as a {@code long} so large buffers do not
 * overflow. Automation sees it through {@link IEnergyStorage}, whose
 * {@code int} values are clamped, and is limited to the transfer rates. The
 * owning block entity uses {@link #insert} and {@link #extract}, which ignore
 * the rates.
 */
public class EnergyBuffer
    implements IEnergyStorage, INBTSerializable<Tag>, StatsProvider {
    private final ChangeSignal changes = new ChangeSignal();

    /**
     * Observe content/capacity changes without replacing the persistence
     * callback.
     */
    public ChangeSignal changes() {
        return changes;
    }

    private java.math.BigInteger inserted = java.math.BigInteger.ZERO;
    private java.math.BigInteger extracted = java.math.BigInteger.ZERO;
    private java.math.BigInteger used = java.math.BigInteger.ZERO;

    public java.math.BigInteger used() {
        return used;
    }

    @Override
    public Statistics statistics() {
        var rows = new java.util.ArrayList<Statistics.Row>();
        if (canReceive())
            rows.add(Statistics.rf("in", new Statistics.Counter(inserted, 20)));
        if (canExtract())
            rows.add(
                Statistics.rf("out", new Statistics.Counter(extracted, 20)));
        if (canReceive())
            rows.add(Statistics.transfer("in_max", maxInsert));
        if (canExtract())
            rows.add(Statistics.transfer("out_max", maxExtract));
        rows.add(Statistics.rf("used", new Statistics.Counter(used, 20))
            .whenUsed(this));
        rows.add(Statistics.rf("used_max", new Statistics.MaximumUse(this))
            .whenUsed(this));
        return new Statistics(Statistics.label("energy"), rows);
    }

    /**
     * Runtime transfer counters. Loading, resizing and direct assignments are
     * not transfers.
     */
    public java.math.BigInteger inserted() {
        return inserted;
    }

    public java.math.BigInteger extracted() {
        return extracted;
    }

    /**
     * Captures stored energy and transfer counters for a synchronous
     * transaction rollback.
     */
    public Runnable checkpoint() {
        long before = stored;
        var beforeIn = inserted;
        var beforeOut = extracted;
        var beforeUsed = used;
        return () -> {
            inserted = beforeIn;
            extracted = beforeOut;
            used = beforeUsed;
            setStored(before);
        };
    }

    private long stored;
    private long held;
    private boolean adjustingCharge;

    /** Conditions see committed energy even during a paid transfer. */
    public long balance() {
        long available = stored();
        return available + Math.min(held, capacity() - available);
    }

    /**
     * Temporarily remove spendable energy without publishing a provisional
     * charge. Settle synchronously, including on exceptional exits.
     */
    public TransferCharge holdTransferCost(long amount) {
        if (amount <= 0 || amount > stored())
            return null;
        held = Math.addExact(held, amount);
        boolean reserved = false;
        boolean previous = adjustingCharge;
        adjustingCharge = true;
        try {
            reserved = reserve(amount);
            return reserved ? new HeldCharge(amount) : null;
        } finally {
            adjustingCharge = previous;
            if (!reserved)
                held -= amount;
        }
    }

    /** External stores may implement their own synchronous reservation. */
    @FunctionalInterface
    public interface TransferCharge {
        /** Settle once and return any unspent FE that could not be restored. */
        long settle(long spent);
    }

    private final class HeldCharge implements TransferCharge {
        private long amount;

        private HeldCharge(long amount) {
            this.amount = amount;
        }

        @Override
        public long settle(long spent) {
            if (amount == 0 || spent < 0 || spent > amount)
                throw new IllegalStateException("Invalid transfer settlement");
            long unspent = amount - spent;
            held -= amount;
            amount = 0;
            long restored;
            boolean previous = adjustingCharge;
            adjustingCharge = true;
            try {
                restored = unspent == 0 ? 0 : refund(unspent);
            } finally {
                adjustingCharge = previous;
            }
            if (spent != 0 || restored != unspent) {
                changes().changed();
                onChange.run();
            }
            return unspent - restored;
        }
    }

    private long capacity;
    private long maxInsert;
    private long maxExtract;
    private Runnable onChange = () -> {
    };

    /**
     * An empty buffer. Negative values are treated as zero.
     *
     * @param capacity the most energy it holds
     * @param maxInsert the most automation may insert per call
     * @param maxExtract the most automation may extract per call
     */
    public EnergyBuffer(long capacity, long maxInsert, long maxExtract) {
        this.capacity = Math.max(0, capacity);
        this.maxInsert = Math.max(0, maxInsert);
        this.maxExtract = Math.max(0, maxExtract);
    }

    /** An empty buffer with the same insert and extract rate. */
    public EnergyBuffer(long capacity, long maxTransfer) {
        this(capacity, maxTransfer, maxTransfer);
    }

    /**
     * Runs after every change, typically the block entity's {@code setChanged}.
     */
    public EnergyBuffer onChange(Runnable onChange) {
        this.onChange = onChange;
        return this;
    }

    /** The energy stored, exact. */
    public long stored() {
        return stored;
    }

    /** The most energy the buffer holds. */
    public long capacity() {
        return capacity;
    }

    /** How much more energy fits. */
    public long space() {
        return capacity() - stored();
    }

    /** Sets the stored energy, clamped to the capacity. */
    public void setStored(long energy) {
        long clamped = Math.clamp(energy, 0, capacity);
        if (clamped != stored) {
            stored = clamped;
            if (adjustingCharge)
                return;
            changes.changed();
            onChange.run();
        }
    }

    /**
     * Sets the capacity, e.g. after an upgrade; stored energy above it is lost.
     */
    public void setCapacity(long capacity) {
        long next = Math.max(0, capacity);
        if (this.capacity == next)
            return;
        this.capacity = next;
        setStored(stored);
        changes.changed();
    }

    /**
     * Sets the per-call limits for automation; the owner's {@link #insert} and
     * {@link #extract} ignore them.
     */
    public void setRates(long maxInsert, long maxExtract) {
        long input = Math.max(0, maxInsert);
        long output = Math.max(0, maxExtract);
        if (this.maxInsert == input && this.maxExtract == output)
            return;
        this.maxInsert = input;
        this.maxExtract = output;
        changes.changed();
        onChange.run();
    }

    /**
     * Adds up to {@code amount}, ignoring the transfer rate. Returns the amount
     * added.
     */
    public long insert(long amount, boolean simulate) {
        long accepted = Math.clamp(amount, 0, space());
        if (!simulate && accepted > 0) {
            inserted = inserted.add(java.math.BigInteger.valueOf(accepted));
            setStored(stored + accepted);
        }
        return accepted;
    }

    /**
     * Removes up to {@code amount}, ignoring the transfer rate. Returns the
     * amount removed.
     */
    public long extract(long amount, boolean simulate) {
        long removed = Math.clamp(amount, 0, stored);
        if (!simulate && removed > 0) {
            extracted = extracted.add(java.math.BigInteger.valueOf(removed));
            setStored(stored - removed);
        }
        return removed;
    }

    /**
     * Removes exactly {@code amount} if that much is stored, e.g. to run one
     * tick of work.
     */
    public boolean consume(long amount) {
        if (amount < 0 || amount > stored)
            return false;
        used = used.add(java.math.BigInteger.valueOf(amount));
        setStored(stored - amount);
        return true;
    }

    /**
     * Escrows a transfer charge without counting it as processor use or
     * external output.
     */
    public boolean reserve(long amount) {
        long available = stored();
        if (amount < 0 || amount > available)
            return false;
        setStored(available - amount);
        return true;
    }

    /** Returns unused transfer escrow without counting it as external input. */
    public long refund(long amount) {
        long accepted = Math.clamp(amount, 0, space());
        setStored(stored() + accepted);
        return accepted;
    }

    /**
     * Reverse a rejected portion of a synchronous extraction, including its
     * output statistics. Returns the amount restored. The caller owns any
     * excess if another operation filled the space in the meantime.
     */
    public long refundExtraction(long amount) {
        var rejected = java.math.BigInteger.valueOf(amount);
        if (amount < 0 || rejected.compareTo(extracted) > 0)
            throw new IllegalArgumentException("Invalid extraction refund");
        extracted = extracted.subtract(rejected);
        return refund(amount);
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        return (int) insert(Math.min(toReceive, maxInsert), simulate);
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return (int) extract(Math.min(toExtract, maxExtract), simulate);
    }

    @Override
    public int getEnergyStored() {
        return (int) Math.min(stored, Integer.MAX_VALUE);
    }

    @Override
    public int getMaxEnergyStored() {
        return (int) Math.min(capacity, Integer.MAX_VALUE);
    }

    @Override
    public boolean canReceive() {
        return maxInsert > 0;
    }

    @Override
    public boolean canExtract() {
        return maxExtract > 0;
    }

    /**
     * An automation view with a fixed mode, e.g. {@link IoMode#BOTH} for
     * unsided access.
     */
    public IEnergyStorage view(IoMode mode) {
        return view(() -> mode);
    }

    /**
     * An automation view whose mode is read on every call, so it follows
     * side-configuration changes and rotation without invalidating
     * capabilities.
     */
    public IEnergyStorage view(Supplier<IoMode> mode) {
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(int toReceive, boolean simulate) {
                return mode.get().canInsert()
                    ? EnergyBuffer.this.receiveEnergy(toReceive, simulate)
                    : 0;
            }

            @Override
            public int extractEnergy(int toExtract, boolean simulate) {
                return mode.get().canExtract()
                    ? EnergyBuffer.this.extractEnergy(toExtract, simulate)
                    : 0;
            }

            @Override
            public int getEnergyStored() {
                return EnergyBuffer.this.getEnergyStored();
            }

            @Override
            public int getMaxEnergyStored() {
                return EnergyBuffer.this.getMaxEnergyStored();
            }

            @Override
            public boolean canReceive() {
                return mode.get().canInsert() && EnergyBuffer.this.canReceive();
            }

            @Override
            public boolean canExtract() {
                return mode.get().canExtract()
                    && EnergyBuffer.this.canExtract();
            }
        };
    }

    @Override
    public Tag serializeNBT(HolderLookup.Provider provider) {
        return LongTag.valueOf(stored);
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, Tag tag) {
        if (tag instanceof NumericTag number) {
            long next = Math.clamp(number.getAsLong(), 0, capacity);
            if (next != stored) {
                stored = next;
                changes.changed();
            }
        }
    }
}
