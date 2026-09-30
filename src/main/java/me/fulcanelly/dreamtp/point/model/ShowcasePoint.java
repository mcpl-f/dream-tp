package me.fulcanelly.dreamtp.point.model;

import lombok.Value;

/**
 * An admin-registered location DreamTP can teleport eligible players to.
 * */
@Value
public class ShowcasePoint {

    long id;
    
    String name;

    String world;
    double x;
    double y;
    double z;

    float yaw;
    float pitch;
}
