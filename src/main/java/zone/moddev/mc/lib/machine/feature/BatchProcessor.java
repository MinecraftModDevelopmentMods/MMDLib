package zone.moddev.mc.lib.machine.feature;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.resources.ResourceLocation;

public abstract class BatchProcessor extends StoredProcessor {
    private final int rate;
    private final String energy;
    private final int count;
    protected final ProcessorState.Key<Integer> mode;
    private final ProcessorState.Key<Integer> batch;
    private final ProcessorState.Key<Integer> elapsed = variables
        .integer("elapsed", 0, Integer.MAX_VALUE, 0).define();
    private final Map<ResourceLocation, ProcessorAction> modeActions;

    protected BatchProcessor(int batchCount, String energy, int rate,
        ResourceLocation... actions) {
        if (batchCount <= 0 || rate < 0 || actions.length == 0
            || java.util.Set.of(actions).size() != actions.length)
            throw new IllegalArgumentException("Invalid batch configuration");
        this.energy = energy;
        this.rate = rate;
        this.count = batchCount;
        mode = variables.integer("mode", 0, actions.length - 1, 0).synced()
            .define();
        batch = variables.integer("batch", -1, batchCount - 1, -1).define();
        var controls = new LinkedHashMap<ResourceLocation, ProcessorAction>();
        for (int index = 0; index < actions.length; index++) {
            int selection = index;
            controls.put(actions[index], new ProcessorAction(
                (state, context) -> true, (state, context) -> {
                    state.set(mode, selection);
                    return ProcessorAction.Result.success();
                }));
        }
        modeActions = Map.copyOf(controls);
    }

    @Override
    public final Map<ResourceLocation, ProcessorAction> actions() {
        return modeActions;
    }

    protected final int batchProgress() {
        return variables.get(elapsed);
    }

    protected final int batchDuration() {
        int recipe = variables.get(batch);
        return recipe < 0 ? 0 : duration(recipe);
    }

    @Override
    public final boolean canStart(ProcessorState state,
        ProcessorMachine context) {
        return state.get(batch) >= 0
            || chooseBatch(context, state.get(mode)) >= 0;
    }

    @Override
    protected final boolean retryingCompletion() {
        return variables.get(batch) >= 0 && batchProgress() >= batchDuration();
    }

    @Override
    protected boolean performedWork(ProcessState result) {
        // The last work step is paid even if delivering its products must wait.
        return super.performedWork(result)
            || result == ProcessState.BLOCKED && retryingCompletion();
    }

    @Override
    public final ProcessState process(ProcessorState state,
        ProcessorMachine context, int deltaTicks) {
        var host = context;
        if (deltaTicks <= 0)
            throw new IllegalArgumentException();
        int recipe = state.get(batch);
        if (recipe >= 0 && !hasInputs(host, recipe)) {
            boolean completed = state.get(elapsed) >= duration(recipe);
            clearBatch(state);
            // Never start unpaid work on an output-only retry.
            if (completed)
                return ProcessState.IDLE;
            recipe = -1;
        }
        if (recipe < 0) {
            recipe = chooseBatch(host, state.get(mode));
            if (recipe < 0)
                return ProcessState.IDLE;
            if (recipe >= count || duration(recipe) <= 0)
                throw new IllegalStateException("Invalid batch");
            if (!hasOutputSpace(host, recipe))
                return ProcessState.BLOCKED;
            // Saved keys decode independently. Progress without a valid batch
            // cannot be credited to a newly selected recipe.
            state.set(elapsed, 0);
            state.set(batch, recipe);
            startBatch(host, recipe);
        }
        int progress = state.get(elapsed);
        int duration = duration(recipe);
        if (progress < duration) {
            int step = Math.min(deltaTicks, duration - progress);
            if (rate > 0) {
                var resources = host.resources();
                long cost = (long) rate * step;
                try (var tx = resources.begin()) {
                    if (resources.energy(energy).consume(cost, tx) != cost)
                        return ProcessState.HELD;
                    tx.commit();
                }
            }
            progress += step;
            state.set(elapsed, progress);
        }
        if (progress < duration)
            return ProcessState.RUNNING;
        if (!finishBatch(host, recipe))
            return ProcessState.BLOCKED;
        clearBatch(state);
        return ProcessState.RUNNING;
    }

    private void clearBatch(ProcessorState state) {
        state.set(batch, -1);
        state.set(elapsed, 0);
    }

    protected abstract int chooseBatch(ProcessorMachine host, int mode);
    protected abstract boolean hasInputs(ProcessorMachine host, int recipe);
    protected abstract boolean hasOutputSpace(ProcessorMachine host,
        int recipe);
    protected abstract int duration(int recipe);
    protected void startBatch(ProcessorMachine host, int recipe) {
    }
    /**
     * Commit all inputs and outputs together. Failure retries without further
     * energy use.
     */
    protected abstract boolean finishBatch(ProcessorMachine host, int recipe);
}
