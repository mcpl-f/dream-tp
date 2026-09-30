package me.fulcanelly.dreamtp.point.repository;

import lombok.RequiredArgsConstructor;
import me.fulcanelly.dreamtp.point.model.ShowcasePoint;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
public final class ShowcasePointRepository {

    private final Connection connection;

    public synchronized ShowcasePoint insert(
            String name,
            String createdByMcName,
            String world,
            double x,
            double y,
            double z,
            float yaw,
            float pitch) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO showcase_points(
                  name, world, x, y, z, yaw, pitch, created_by_mc_name, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, name);
            statement.setString(2, world);
            statement.setDouble(3, x);
            statement.setDouble(4, y);
            statement.setDouble(5, z);
            statement.setFloat(6, yaw);
            statement.setFloat(7, pitch);
            statement.setString(8, createdByMcName);
            statement.setLong(9, System.currentTimeMillis());
            statement.executeUpdate();

            try (var keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return new ShowcasePoint(keys.getLong(1), name, world, x, y, z, yaw, pitch);
                }
            }
        }
        throw new SQLException("showcase_points id was not generated");
    }

    public synchronized boolean removeByName(String name) throws SQLException {
        try (var statement = connection.prepareStatement("DELETE FROM showcase_points WHERE name = ?")) {
            statement.setString(1, name);
            return statement.executeUpdate() > 0;
        }
    }

    public synchronized Optional<ShowcasePoint> findByName(String name) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT * FROM showcase_points WHERE name = ?")) {
            statement.setString(1, name);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(mapRow(rows)) : Optional.empty();
            }
        }
    }

    public synchronized List<ShowcasePoint> findAll() throws SQLException {
        var result = new ArrayList<ShowcasePoint>();
        try (var statement = connection.prepareStatement("SELECT * FROM showcase_points ORDER BY id ASC");
                var rows = statement.executeQuery()) {
            while (rows.next()) {
                result.add(mapRow(rows));
            }
        }
        return result;
    }

    private ShowcasePoint mapRow(ResultSet rows) throws SQLException {
        return new ShowcasePoint(
                rows.getLong("id"),
                rows.getString("name"),
                rows.getString("world"),
                rows.getDouble("x"),
                rows.getDouble("y"),
                rows.getDouble("z"),
                rows.getFloat("yaw"),
                rows.getFloat("pitch"));
    }
}
