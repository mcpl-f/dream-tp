package me.fulcanelly.dreamtp.point.commands;

import static org.incendo.cloud.parser.standard.StringParser.greedyStringParser;
import static org.incendo.cloud.parser.standard.StringParser.stringParser;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;
import me.fulcanelly.dreamtp.point.repository.DuplicatePointKeyException;
import me.fulcanelly.dreamtp.point.repository.ShowcasePointRepository;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.incendo.cloud.Command;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.suggestion.SuggestionProvider;

import java.sql.SQLException;
import java.util.List;

/** {@code /dream add <key> [description...] | remove <key> | list} - see plugin.yml for the permission. */
@RequiredArgsConstructor
public final class DreamPointCommands {

    private static final String PERMISSION = "dreamtp.command.admin";

    private final ShowcasePointRepository points;

    public void register(CommandManager<CommandSender> manager) {
        Command.Builder<CommandSender> dream = manager.commandBuilder("dream").permission(PERMISSION);

        manager.command(dream.literal("add")
                .required("key", stringParser())
                .optional("description", greedyStringParser())
                .senderType(Player.class)
                .handler(context -> add(
                        context.sender(),
                        context.<String>get("key"),
                        context.<String>optional("description").orElse(null))));

        manager.command(dream.literal("remove")
                .required("key", stringParser(), SuggestionProvider.blockingStrings((context, input) -> existingKeys()))
                .handler(context -> remove(context.sender(), context.<String>get("key"))));

        manager.command(dream.literal("list")
                .handler(context -> list(context.sender())));
    }

    private void add(Player player, String key, String description) {
        if (!ShowcasePoint.isValidKey(key)) {
            player.sendMessage("Invalid key \"" + key
                    + "\": use English letters separated by '/', e.g. castle/main.");
            return;
        }

        Location location = player.getLocation();
        try {
            ShowcasePoint point = points.insert(
                    key,
                    description == null || description.isBlank() ? null : description.trim(),
                    player.getName(),
                    location.getWorld().getName(),
                    location.getX(),
                    location.getY(),
                    location.getZ(),
                    location.getYaw(),
                    location.getPitch());
            player.sendMessage("Added showcase point #" + point.getId() + " \"" + point.getKey() + "\".");
        } catch (DuplicatePointKeyException e) {
            player.sendMessage("A showcase point with key \"" + key + "\" already exists.");
        } catch (SQLException e) {
            player.sendMessage("DreamTP command failed: " + e.getMessage());
        }
    }

    private void remove(CommandSender sender, String key) {
        try {
            boolean removed = points.removeByKey(key);
            sender.sendMessage(removed ? "Removed \"" + key + "\"." : "No such point: \"" + key + "\".");
        } catch (SQLException e) {
            sender.sendMessage("DreamTP command failed: " + e.getMessage());
        }
    }

    private void list(CommandSender sender) {
        try {
            var all = points.findAll();
            if (all.isEmpty()) {
                sender.sendMessage("No showcase points registered yet.");
                return;
            }
            for (ShowcasePoint point : all) {
                String description = point.getDescription() == null ? "" : " - " + point.getDescription();
                sender.sendMessage("#%d %s - %s (%.0f, %.0f, %.0f)%s".formatted(
                        point.getId(), point.getKey(), point.getWorld(),
                        point.getX(), point.getY(), point.getZ(), description));
            }
        } catch (SQLException e) {
            sender.sendMessage("DreamTP command failed: " + e.getMessage());
        }
    }

    private List<String> existingKeys() {
        try {
            return points.findAll().stream().map(ShowcasePoint::getKey).toList();
        } catch (SQLException e) {
            return List.of();
        }
    }
}
