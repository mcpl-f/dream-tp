package me.fulcanelly.dreamtp.config;

import java.util.List;

/** Thrown at startup when config.yml has invalid values; the message lists every problem. */
public final class InvalidConfigException extends RuntimeException {

    public InvalidConfigException(List<String> problems) {
        super("Invalid config.yml:\n - " + String.join("\n - ", problems));
    }
}
