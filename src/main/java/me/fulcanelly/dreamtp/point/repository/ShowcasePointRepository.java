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

    /** @throws DuplicatePointKeyException if a point with this key already exists */
    public synchronized ShowcasePoint insert(
            String key,
            String description,
            String createdByMcName,
            String world,
            double x,
            double y,
            double z,
            float yaw,
            float pitch) throws SQLException {
        if (findByKey(key).isPresent()) {
            throw new DuplicatePointKeyException(key);
        }

        try (var statement = connection.prepareStatement("""
                INSERT INTO showcase_points(
                  point_key, description, world, x, y, z, yaw, pitch, created_by_mc_name, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, key);
            statement.setString(2, description);
            statement.setString(3, world);
            statement.setDouble(4, x);
            statement.setDouble(5, y);
            statement.setDouble(6, z);
            statement.setFloat(7, yaw);
            statement.setFloat(8, pitch);
            statement.setString(9, createdByMcName);
            statement.setLong(10, System.currentTimeMillis());
            statement.executeUpdate();

            try (var keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return new ShowcasePoint(keys.getLong(1), key, description, world, x, y, z, yaw, pitch);
                }
            }
        }
        throw new SQLException("showcase_points id was not generated");
    }

    public synchronized boolean removeByKey(String key) throws SQLException {
        try (var statement = connection.prepareStatement("DELETE FROM showcase_points WHERE point_key = ?")) {
            statement.setString(1, key);
            return statement.executeUpdate() > 0;
        }
    }

    public synchronized Optional<ShowcasePoint> findByKey(String key) throws SQLException {
        try (var statement = connection.prepareStatement(
                "SELECT * FROM showcase_points WHERE point_key = ?")) {
            statement.setString(1, key);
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
                rows.getString("point_key"),
                rows.getString("description"),
                rows.getString("world"),
                rows.getDouble("x"),
                rows.getDouble("y"),
                rows.getDouble("z"),
                rows.getFloat("yaw"),
                rows.getFloat("pitch"));
    }
}
