package zone.moddev.mc.lib.api.capabilities;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import net.minecraft.world.item.ItemStack;

/**
 * Plan a batch in destination order. Inputs enforce admission, machine outputs
 * bypass it. Both respect reservations. Only use with machine-owned stores on
 * the server thread.
 */
public final class ItemDistribution {
    public record Destination(ItemStorage storage, Predicate<ItemStack> accepts,
        boolean input) {
        public static Destination input(ItemStorage storage,
            Predicate<ItemStack> accepts) {
            return new Destination(storage, accepts, true);
        }
        public static Destination output(ItemStorage storage) {
            return new Destination(storage, stack -> true, false);
        }
    }

    private final List<Buffer> buffers;
    private boolean committed;
    private ItemDistribution(List<Buffer> buffers) {
        this.buffers = buffers;
    }

    public static Optional<ItemDistribution> plan(Iterable<ItemStack> drops,
        Destination... destinations) {
        var buffers = new LinkedHashMap<ItemStorage, Buffer>();
        for (var drop : drops) {
            var remaining = drop.copy();
            for (var target : destinations) {
                if (remaining.isEmpty())
                    break;
                if (target.accepts.test(remaining))
                    buffers.computeIfAbsent(target.storage, Buffer::new)
                        .insert(remaining, target.input);
            }
            if (!remaining.isEmpty())
                return Optional.empty();
        }
        return Optional.of(new ItemDistribution(List.copyOf(buffers.values())));
    }

    /** Refuse stale plans before writing any slot. */
    public boolean commit() {
        if (committed || buffers.stream()
            .anyMatch(b -> b.storage.revision() != b.revision))
            return false;
        committed = true;
        buffers.forEach(Buffer::apply);
        for (var buffer : buffers)
            if (!buffer.touched.isEmpty())
                buffer.storage.publishChange();
        return true;
    }

    /** Detached contents make capacity checks cumulative across every drop. */
    private static final class Buffer {
        private final ItemStorage storage;
        private final long revision;
        private final BitSet touched = new BitSet();
        private final List<ItemStack> contents = new ArrayList<>();

        Buffer(ItemStorage storage) {
            this.storage = storage;
            revision = storage.revision();
            for (int slot = 0; slot < storage.getSlots(); slot++)
                contents.add(storage.getStackInSlot(slot).copy());
        }

        void insert(ItemStack remaining, boolean input) {
            // Merge first: preserve existing slot assignments.
            for (int pass = 0; pass < 2 && !remaining.isEmpty(); pass++) {
                for (int slot = 0; slot < contents.size()
                    && !remaining.isEmpty(); slot++) {
                    var held = contents.get(slot);
                    if (held.isEmpty() != (pass == 1)
                        || input && !storage.isItemValid(slot, remaining))
                        continue;
                    if (!held.isEmpty()
                        && !ItemStack.isSameItemSameComponents(held, remaining))
                        continue;
                    int room = storage.maxHeld(slot, remaining)
                        - held.getCount();
                    int moved = Math.min(Math.max(0, room),
                        remaining.getCount());
                    if (moved == 0)
                        continue;
                    if (held.isEmpty())
                        contents.set(slot, remaining.copyWithCount(moved));
                    else
                        held.grow(moved);
                    touched.set(slot);
                    remaining.shrink(moved);
                }
            }
        }

        void apply() {
            for (int slot = touched.nextSetBit(0); slot >= 0; slot = touched
                .nextSetBit(slot + 1))
                storage.applyDistribution(slot, contents.get(slot));
        }
    }
}
