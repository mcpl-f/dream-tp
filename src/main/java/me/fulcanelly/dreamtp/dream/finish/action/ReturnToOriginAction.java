package me.fulcanelly.dreamtp.dream.finish.action;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.model.DreamContext;
import me.fulcanelly.dreamtp.dream.model.OriginalPosition;

import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;

/** Sends the player back to where they were before their first dream teleport. */
@RequiredArgsConstructor
public final class ReturnToOriginAction implements DreamExitAction {

    private final Server server;

    @Override
    public void finish(DreamContext context) {
        OriginalPosition original = context.session().getOriginal();
        World world = server.getWorld(original.getWorld());
        if (world == null) {
            return;
        }
        context.player().teleport(new Location(
                world, original.getX(), original.getY(), original.getZ(), original.getYaw(), original.getPitch()));
    }
}
