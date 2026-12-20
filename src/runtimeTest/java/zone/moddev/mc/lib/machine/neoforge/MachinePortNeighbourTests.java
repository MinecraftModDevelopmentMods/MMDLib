package zone.moddev.mc.lib.machine.neoforge;

import java.util.EnumSet;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mmdlib")
@PrefixGameTestTemplate(false)
public final class MachinePortNeighbourTests {
    @GameTest(template = "empty")
    public static void portRefreshStopsAtLoadedChunkEdge(GameTestHelper h) {
        var level = h.getLevel();
        var origin = h.absolutePos(BlockPos.ZERO);
        // Find an existing edge in empty sky without loading or editing
        // terrain.
        var edge = new BlockPos(origin.getX() | 15,
            level.getMaxBuildHeight() - 3, (origin.getZ() & ~15) + 8);
        for (int i = 0; i < 128 && level.hasChunkAt(edge.east()); i++)
            edge = edge.east(16);
        var port = edge;
        h.assertTrue(level.hasChunkAt(port) && !level.hasChunkAt(port.east()),
            "Fixture needs an unloaded eastern neighbour");
        var notified = EnumSet.noneOf(Direction.class);
        Consumer<BlockEvent.NeighborNotifyEvent> capture = event -> {
            if (event.getLevel() == level && event.getPos().equals(port))
                notified.addAll(event.getNotifiedSides());
        };
        NeoForge.EVENT_BUS.addListener(capture);
        try {
            MachinePorts.notifyNeighbours(level, port,
                level.getBlockState(port));
        } finally {
            NeoForge.EVENT_BUS.unregister(capture);
        }
        h.assertTrue(
            !level.hasChunkAt(port.east()) && notified
                .equals(EnumSet.complementOf(EnumSet.of(Direction.EAST))),
            "Refresh notifies only the five loaded sides");
        h.succeed();
    }
}
