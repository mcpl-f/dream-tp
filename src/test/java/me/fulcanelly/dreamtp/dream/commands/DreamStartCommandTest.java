package me.fulcanelly.dreamtp.dream.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.CompletionException;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.suggestion.Suggestion;
import org.junit.jupiter.api.Test;

import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.model.VisitReason;

class DreamStartCommandTest {

    private final DreamCoordinator coordinator = mock(DreamCoordinator.class);
    private final Server server = mock(Server.class);
    private final CommandSender admin = mock(CommandSender.class);
    private final Player notch = player("Notch");
    private boolean adminAllowed = true;

    private final CommandManager<CommandSender> manager = commandManager();

    /*
     * admin runs /dream start Notch
     *    -> Notch is online and has no dream: a dream begins for them, marked as the admin's; the admin is told
     *    -> Notch already has a dream:        nothing changes; the admin is told
     *    -> nobody online has that name:      nobody is touched; the admin is told
     *    -> the sender is not an admin:       nobody is touched
     */

    @Test
    void anOnlinePlayerWithoutADreamIsPutIntoOne() {
        when(server.getPlayerExact("Notch")).thenReturn(notch);
        when(coordinator.beginManual(notch, VisitReason.MANUAL_ENTRY_ADMIN)).thenReturn(true);

        run("dream start Notch");

        verify(admin).sendMessage("Started a dream for Notch.");
    }

    @Test
    void aPlayerWhoAlreadyHasADreamIsLeftAlone() {
        when(server.getPlayerExact("Notch")).thenReturn(notch);
        when(coordinator.beginManual(notch, VisitReason.MANUAL_ENTRY_ADMIN)).thenReturn(false);

        run("dream start Notch");

        verify(admin).sendMessage("Notch already has a dream.");
    }

    @Test
    void aNameNobodyOnlineHasStartsNothing() {
        run("dream start Nobody");

        verify(admin).sendMessage("Player \"Nobody\" is not online.");
        verify(coordinator, never()).beginManual(any(), any());
    }

    @Test
    void aSenderWithoutPermissionStartsNothing() {
        adminAllowed = false;

        assertThrows(CompletionException.class, () -> run("dream start Notch"));

        verifyNoInteractions(coordinator, server);
    }

    @Test
    void suggestsTheNamesOfOnlinePlayers() {
        doReturn(List.of(notch, player("Alex"))).when(server).getOnlinePlayers();

        List<String> suggestions = manager.suggestionFactory().suggestImmediately(admin, "dream start ").list().stream()
                .map(Suggestion::suggestion)
                .toList();

        assertEquals(List.of("Notch", "Alex"), suggestions);
    }

    private void run(String command) {
        manager.commandExecutor().executeCommand(admin, command).join();
    }

    private static Player player(String name) {
        Player player = mock(Player.class);
        when(player.getName()).thenReturn(name);
        return player;
    }

    private CommandManager<CommandSender> commandManager() {
        CommandManager<CommandSender> manager = new CommandManager<>(
                ExecutionCoordinator.simpleCoordinator(), CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(CommandSender sender, String permission) {
                return adminAllowed;
            }
        };
        new DreamStartCommand(coordinator, server).register(manager);
        return manager;
    }
}
