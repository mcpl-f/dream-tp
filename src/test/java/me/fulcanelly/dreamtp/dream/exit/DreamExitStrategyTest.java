package me.fulcanelly.dreamtp.dream.exit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.DreamSession;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;

class DreamExitStrategyTest {

    private final Player player = mock(Player.class);
    private final Server server = mock(Server.class);
    private final World world = mock(World.class);

    private DreamContext context() {
        var original = new OriginalPosition("world", 1.5, 65.0, -3.25, 90f, 15f);
        return new DreamContext(player, new DreamSession(java.util.UUID.randomUUID(), original));
    }

    @Test
    void returnToOriginTeleportsToTheSavedPositionIncludingFacing() {
        when(server.getWorld("world")).thenReturn(world);

        new ReturnToOriginExitStrategy(server).finish(context());

        verify(player).teleport(new Location(world, 1.5, 65.0, -3.25, 90f, 15f));
    }

    @Test
    void returnToOriginDoesNothingWhenTheOriginWorldIsGone() {
        when(server.getWorld("world")).thenReturn(null);

        new ReturnToOriginExitStrategy(server).finish(context());

        verify(player, never()).teleport(any(Location.class));
    }

    @Test
    void stayAtLastPointDoesNotMoveThePlayer() {
        new StayAtLastPointExitStrategy().finish(context());

        verify(player, never()).teleport(any(Location.class));
    }
}
