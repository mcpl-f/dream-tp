package me.fulcanelly.dreamtp.support;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.EnumMap;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/** A mocked {@link World} whose blocks come from a pure function, for safe-landing tests. */
public final class TerrainWorld {

    @FunctionalInterface
    public interface Terrain {
        Material at(int x, int y, int z);
    }

    private TerrainWorld() {}

    public static World of(Terrain terrain) {
        World world = mock(World.class);
        when(world.getName()).thenReturn("world");
        when(world.getMaxHeight()).thenReturn(256);

        // The finder only reads getType(), so one block mock per material is enough (and fast).
        Map<Material, Block> blocks = new EnumMap<>(Material.class);
        when(world.getBlockAt(anyInt(), anyInt(), anyInt())).thenAnswer(invocation ->
                blocks.computeIfAbsent(
                        terrain.at(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)),
                        material -> {
                            Block block = mock(Block.class);
                            when(block.getType()).thenReturn(material);
                            return block;
                        }));
        return world;
    }

    /** Stone up to and including {@code groundY}, air above. */
    public static World flat(int groundY) {
        return of((x, y, z) -> y <= groundY ? Material.STONE : Material.AIR);
    }
}
