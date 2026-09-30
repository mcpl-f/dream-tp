package me.fulcanelly.dreamtp.dream.model;

import org.bukkit.entity.Player;

/** What end conditions and exit strategies get to look at: the player and their live session. */
public record DreamContext(Player player, DreamSession session) {}
