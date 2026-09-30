package me.fulcanelly.dreamtp.listeners.commands;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.database.repository.ShowcasePointRepository;
import me.fulcanelly.dreamtp.domain.ShowcasePoint;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.stream.Collectors;

/** {@code /dream add|remove|list [name]} - see plugin.yml. */
@RequiredArgsConstructor
public final class DreamPointCommand implements CommandExecutor {

    private final ShowcasePointRepository points;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            return false;
        }

        try {
            return switch (args[0].toLowerCase()) {
                case "add" -> add(sender, args);
                case "remove" -> remove(sender, args);
                case "list" -> list(sender);
                default -> false;
            };
        } catch (SQLException e) {
            sender.sendMessage("DreamTP command failed: " + e.getMessage());
            return true;
        }
    }

    private boolean add(CommandSender sender, String[] args) throws SQLException {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can add a point at their current location.");
            return true;
        }
        if (args.length < 2) {
            return false;
        }

        String name = Arrays.stream(args, 1, args.length).collect(Collectors.joining(" ")).trim();
        if (name.isEmpty()) {
            return false;
        }

        Location location = player.getLocation();
        ShowcasePoint point = points.insert(
                name,
                player.getName(),
                location.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch());

        sender.sendMessage("Added showcase point #" + point.getId() + " \"" + point.getName() + "\".");
        return true;
    }

    private boolean remove(CommandSender sender, String[] args) throws SQLException {
        if (args.length < 2) {
            return false;
        }
        String name = Arrays.stream(args, 1, args.length).collect(Collectors.joining(" ")).trim();
        boolean removed = points.removeByName(name);
        sender.sendMessage(removed ? "Removed \"" + name + "\"." : "No such point: \"" + name + "\".");
        return true;
    }

    private boolean list(CommandSender sender) throws SQLException {
        var all = points.findAll();
        if (all.isEmpty()) {
            sender.sendMessage("No showcase points registered yet.");
            return true;
        }
        for (ShowcasePoint point : all) {
            sender.sendMessage("#%d %s - %s (%.0f, %.0f, %.0f)".formatted(
                    point.getId(), point.getName(), point.getWorld(), point.getX(), point.getY(), point.getZ()));
        }
        return true;
    }
}
