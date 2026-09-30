package me.fulcanelly.dreamtp.domain;

import lombok.Value;

/**
 * Where a player actually was before their first dream teleport,
 * so they can be sent back. */
@Value
public class OriginalPosition {

    String world;
    
    double x;
    double y;
    double z;

    float yaw;
    float pitch;
}
