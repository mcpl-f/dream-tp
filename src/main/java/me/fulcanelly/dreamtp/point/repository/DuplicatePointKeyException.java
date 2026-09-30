package me.fulcanelly.dreamtp.point.repository;

import java.sql.SQLException;

public final class DuplicatePointKeyException extends SQLException {

    public DuplicatePointKeyException(String key) {
        super("A showcase point with key \"" + key + "\" already exists");
    }
}
