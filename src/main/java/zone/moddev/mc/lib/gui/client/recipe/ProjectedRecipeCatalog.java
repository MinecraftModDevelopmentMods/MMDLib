package zone.moddev.mc.lib.gui.client.recipe;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

/** One immutable ordered projection for a drawer and its viewer integration. */
@EventBusSubscriber(modid = "mmdlib", value = Dist.CLIENT)
public final class ProjectedRecipeCatalog<T> implements RecipeCatalog {
    private static volatile long revision;
    /** Invalidate for mod-specific data maps and external recipe sources. */
    public static void invalidate() {
        revision++;
    }
    private long seen = -1;
    private java.lang.ref.WeakReference<ClientLevel> level = new java.lang.ref.WeakReference<>(
        null);
    private final Function<ClientLevel, List<T>> source;
    private final Comparator<? super T> order;
    private final Function<List<T>, List<Group>> projection;
    private final BiPredicate<Group, Choice> submit;
    private List<Group> groups = List.of();
    private List<T> entries = List.of();
    public ProjectedRecipeCatalog(Function<ClientLevel, List<T>> source,
        Comparator<? super T> order, Function<List<T>, List<Group>> projection,
        BiPredicate<Group, Choice> submit) {
        this.source = source;
        this.order = order;
        this.projection = projection;
        this.submit = submit;
    }
    @SubscribeEvent
    public static void recipes(RecipesUpdatedEvent event) {
        revision++;
    }
    @SubscribeEvent
    public static void tags(TagsUpdatedEvent event) {
        if (event
            .getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED)
            revision++;
    }
    public List<T> entries() {
        groups();
        return entries;
    }
    public List<Group> groups() {
        var current = Minecraft.getInstance().level;
        if (current == null || current != level.get() || revision != seen) {
            var next = current == null
                ? List.<T>of()
                : source.apply(current).stream().sorted(order).toList();
            groups = current == null
                ? List.of()
                : List.copyOf(projection.apply(next));
            entries = next;
            level = new java.lang.ref.WeakReference<>(current);
            seen = revision;
        }
        return groups;
    }
    public boolean select(Group group, Choice choice) {
        return groups().stream().anyMatch(g -> g == group)
            && group.choices().stream().anyMatch(c -> c == choice)
            && submit.test(group, choice);
    }
}
