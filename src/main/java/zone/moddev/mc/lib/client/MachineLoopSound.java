package zone.moddev.mc.lib.client;
import java.lang.ref.WeakReference;

import java.util.function.Function;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Keep one handle per loop and call play from the client tick. Use an unbound
 * sampler to avoid retaining the owner.
 */
public final class MachineLoopSound<T extends BlockEntity>
    extends
        AbstractTickableSoundInstance {
    public record Sample(Vec3 position, float volume, float pitch) {
    }
    private final WeakReference<T> owner;
    private Function<T, Sample> sampler;
    private double range;
    private MachineLoopSound(T machine, SoundEvent event, double range,
        Function<T, Sample> sampler) {
        super(event, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        owner = new WeakReference<>(machine);
        this.sampler = sampler;
        this.range = range;
        looping = true;
        attenuation = SoundInstance.Attenuation.LINEAR;
    }
    public static <T extends BlockEntity> MachineLoopSound<T> play(T machine,
        SoundEvent event, double range, Function<T, Sample> sampler,
        MachineLoopSound<T> current) {
        var manager = Minecraft.getInstance().getSoundManager();
        if (current != null && !current.isStopped()) {
            if (current.owner.get() == machine
                && current.getLocation().equals(event.getLocation())
                && manager.isActive(current)) {
                current.range = range;
                current.sampler = sampler;
                current.tick();
                return current.isStopped() ? null : current;
            }
            current.close();
        }
        var sound = new MachineLoopSound<>(machine, event, range, sampler);
        sound.tick();
        if (sound.isStopped())
            return null;
        manager.play(sound);
        return sound;
    }
    public void close() {
        stop();
    }
    @Override
    public void tick() {
        var client = Minecraft.getInstance();
        var machine = owner.get();
        if (machine == null || machine.isRemoved() || client.level == null
            || client.level != machine.getLevel()
            || !client.level.hasChunkAt(machine.getBlockPos())) {
            stop();
            return;
        }
        var sample = sampler.apply(machine);
        if (sample == null || !(sample.volume() > 0) || !(range > 0)
            || client.gameRenderer.getMainCamera().getPosition()
                .distanceToSqr(sample.position()) >= range * range) {
            stop();
            return;
        }
        x = sample.position().x;
        y = sample.position().y;
        z = sample.position().z;
        volume = sample.volume();
        pitch = sample.pitch();
    }
}
