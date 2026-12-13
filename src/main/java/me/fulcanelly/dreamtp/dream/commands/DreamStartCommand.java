package me.fulcanelly.dreamtp.dream.commands;

import static org.incendo.cloud.parser.standard.StringParser.stringParser;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.dream.DreamCoordinator;
import me.fulcanelly.dreamtp.dream.model.VisitReason;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.suggestion.SuggestionProvider;

import java.util.List;

/**
 * {@code /dream start <player>}: an admin puts an online player into a dream right now - see plugin.yml for the
 * permission. The name must match exactly: Bukkit's lenient lookup would take a prefix for a different player.
 */
@RequiredArgsConstructor
public final class DreamStartCommand {

    private static final String PERMISSION = "dreamtp.command.admin";

    private final DreamCoordinator coordinator;
    private final Server server;

    public void register(CommandManager<CommandSender> manager) {
        manager.command(manager.commandBuilder("dream")
                .permission(PERMISSION)
                .literal("start")
                .required("player", stringParser(), SuggestionProvider.blockingStrings((context, input) -> onlineNames()))
                .handler(context -> start(context.sender(), context.<String>get("player"))));
    }

    private void start(CommandSender sender, String name) {
        Player player = server.getPlayerExact(name);
        if (player == null) {
            sender.sendMessage("Player \"" + name + "\" is not online.");
        } else if (coordinator.beginManual(player, VisitReason.MANUAL_ENTRY_ADMIN)) {
            sender.sendMessage("Started a dream for " + player.getName() + ".");
        } else {
            sender.sendMessage(player.getName() + " already has a dream.");
        }
    }

    private List<String> onlineNames() {
        return server.getOnlinePlayers().stream().map(Player::getName).toList();
    }
}
