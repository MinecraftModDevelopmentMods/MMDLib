package zone.moddev.mc.lib.machine.recipe;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import zone.moddev.mc.lib.machine.inventory.MachineInventory;

/**
 * One generator lane. Fuel recipes describe consumed inputs, retained catalysts
 * and byproducts. The host owns ticking, dirty marking and saving the active
 * burn. Restore onto freshly loaded storage before enabling automation.
 */
public final class GeneratorCycle {
    public record Fuel(ResourceLocation id, MachineRecipe recipe, long energy,
        long rate) {
        public Fuel {
            if (energy <= 0 || rate <= 0)
                throw new IllegalArgumentException("Nonpositive generation");
        }
    }
    public record Burn(CyclePlan plan, long total, long remaining, long rate) {
        public static final Codec<Burn> CODEC = RecordCodecBuilder.create(i -> i
            .group(CyclePlan.CODEC.fieldOf("plan").forGetter(Burn::plan),
                Codec.LONG.fieldOf("total").forGetter(Burn::total),
                Codec.LONG.fieldOf("remaining").forGetter(Burn::remaining),
                Codec.LONG.fieldOf("rate").forGetter(Burn::rate))
            .apply(i, Burn::new));
        public Burn {
            if (remaining <= 0 || remaining > total || rate <= 0
                || !valid(plan))
                throw new IllegalArgumentException("Invalid burn");
        }
    }
    private static boolean valid(CyclePlan plan) {
        return plan.energy().isEmpty() && (plan.items().stream()
            .anyMatch(t -> t.stack().getCount() > t.retained())
            || plan.fluids().stream()
                .anyMatch(t -> t.fluid().amount() > t.retained()));
    }
    private final MachineInventory inventory;
    private final String buffer;
    private Burn burn;
    public GeneratorCycle(MachineInventory inventory, String buffer) {
        inventory.energy(buffer);
        this.inventory = inventory;
        this.buffer = buffer;
    }
    public java.util.Optional<Burn> active() {
        return java.util.Optional.ofNullable(burn);
    }
    /** Only for a host replacing its entire inventory during load or clear. */
    public void reset() {
        if (burn != null)
            burn.plan().release(inventory);
        burn = null;
    }
    public boolean restore(Burn saved) {
        if (burn != null || !saved.plan().restore(inventory))
            return false;
        burn = saved;
        return true;
    }
    /**
     * First matching recipe wins. Put recipes with optional catalysts first.
     */
    public boolean ignite(Iterable<Fuel> fuels) {
        var energy = inventory.energy(buffer);
        if (burn != null || energy.stored() >= energy.capacity())
            return false;
        for (var fuel : fuels) {
            var candidate = CyclePlan.of(fuel.id(), fuel.recipe(), inventory)
                .filter(GeneratorCycle::valid);
            if (candidate.isEmpty() || !candidate.get().reserve(inventory))
                continue;
            burn = new Burn(candidate.get(), fuel.energy(), fuel.energy(),
                fuel.rate());
            return true;
        }
        return false;
    }
    /**
     * A full buffer pauses the burn. Final energy, input consumption and
     * byproducts commit together.
     */
    public long tick(RandomSource random) {
        return tick(random, Overflow.PAUSE);
    }
    public enum Overflow {
        PAUSE, VENT
    }
    /**
     * Venting generators spend a full tick of fuel even if only part of the
     * output fits. Returns stored FE.
     */
    public long tick(RandomSource random, Overflow overflow) {
        if (burn == null)
            return 0;
        try (var tx = inventory.begin()) {
            long offered = Math.min(burn.rate(), burn.remaining());
            long generated = inventory.energy(buffer).insert(offered, tx);
            if (generated < 0 || generated > offered
                || generated == 0 && overflow != Overflow.VENT)
                return 0;
            long left = burn.remaining()
                - (overflow == Overflow.VENT ? offered : generated);
            if (left == 0 && !burn.plan().finish(inventory, random, tx))
                return 0;
            tx.commit();
            burn = left == 0
                ? null
                : new Burn(burn.plan(), burn.total(), left, burn.rate());
            return generated;
        }
    }
    /**
     * Settle before dropping contents. Only an untouched reservation may be
     * returned for free.
     */
    public boolean dismantle(RandomSource random) {
        if (burn == null)
            return true;
        if (burn.remaining() == burn.total())
            burn.plan().release(inventory);
        else if (!burn.plan().finish(inventory, random))
            return false;
        burn = null;
        return true;
    }
}
