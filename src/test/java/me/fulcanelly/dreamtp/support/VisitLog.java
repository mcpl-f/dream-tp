package me.fulcanelly.dreamtp.support;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Reads the debug {@code reason} of a player's visit events straight from the table, oldest first. */
public final class VisitLog {

    private VisitLog() {}

    public static List<String> reasons(Connection connection, UUID playerId) throws SQLException {
        List<String> reasons = new ArrayList<>();
        try (var statement = connection.prepareStatement(
                "SELECT reason FROM point_visit_events WHERE player_uuid = ? ORDER BY id")) {
            statement.setString(1, playerId.toString());
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    reasons.add(rows.getString("reason"));
                }
            }
        }
        return reasons;
    }
}
