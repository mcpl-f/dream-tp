package me.fulcanelly.dreamtp.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Server;
import org.bukkit.block.BlockType;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Modern Bukkit resolves {@code Sound}, {@code Material#isSolid()} and friends through
 * server registries, so without a server they fail in static initialisers. This installs a
 * minimal {@link Server} whose registries hand out one mock per key; blocks are solid only
 * if listed below. Use as {@code @ExtendWith(BukkitRegistries.class)}.
 */
public final class BukkitRegistries implements BeforeAllCallback {

    private static final Set<String> SOLID_BLOCKS = Set.of(
            "stone", "grass_block", "oak_leaves", "oak_slab", "magma_block", "cactus", "bedrock");

    @Override
    public void beforeAll(ExtensionContext context) {
        install();
    }

    private static synchronized void install() {
        if (Bukkit.getServer() != null) {
            return;
        }
        Server server = mock(Server.class);
        when(server.getLogger()).thenReturn(Logger.getLogger("bukkit-registries"));
        when(server.getRegistry(any())).thenAnswer(invocation -> registryOf(invocation.getArgument(0)));
        Bukkit.setServer(server);
    }

    private static <T extends Keyed> Registry<T> registryOf(Class<T> type) {
        Map<NamespacedKey, T> entries = new HashMap<>();
        @SuppressWarnings("unchecked")
        Registry<T> registry = mock(Registry.class);
        when(registry.get(any())).thenAnswer(invocation -> entry(entries, type, invocation.getArgument(0)));
        when(registry.getOrThrow(any())).thenAnswer(invocation -> entry(entries, type, invocation.getArgument(0)));
        return registry;
    }

    // Not computeIfAbsent: creating a mock can initialise BlockType, which re-enters this registry.
    private static <T extends Keyed> T entry(Map<NamespacedKey, T> entries, Class<T> type, NamespacedKey key) {
        T existing = entries.get(key);
        if (existing != null) {
            return existing;
        }
        // BlockType's own static fields cast registry entries to BlockType.Typed.
        Class<?> mocked = type == BlockType.class ? BlockType.Typed.class : type;
        T value = type.cast(mock(mocked));
        when(value.getKey()).thenReturn(key);
        if (value instanceof BlockType block) {
            when(block.isSolid()).thenReturn(SOLID_BLOCKS.contains(key.getKey().toLowerCase(Locale.ROOT)));
        }
        entries.put(key, value);
        return value;
    }
}
