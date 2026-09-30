package me.fulcanelly.dreamtp.point.model;

import lombok.Value;

import java.util.regex.Pattern;

/**
 * An admin-registered location DreamTP can teleport eligible players to.
 *
 * {@code key} is the admin-facing identity (never shown to players); the exact saved
 * position is the trusted final destination. {@code description} is optional arrival text
 * and is deliberately independent of identity/location so it can grow into localized lines later.
 */
@Value
public class ShowcasePoint {

    // ASCII letters separated by single slashes, e.g. "castle/main".
    private static final Pattern KEY_PATTERN = Pattern.compile("[A-Za-z]+(?:/[A-Za-z]+)*");

    long id;

    String key;

    /** Null when the admin gave none. */
    String description;

    String world;
    double x;
    double y;
    double z;

    float yaw;
    float pitch;

    public static boolean isValidKey(String key) {
        return key != null && KEY_PATTERN.matcher(key).matches();
    }
}
