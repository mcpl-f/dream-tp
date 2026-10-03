package me.fulcanelly.dreamtp.dream.wave;

/** One short dream shown once the player has played {@code atPlaytimeTicks}; identified by its position in the config. */
public record NewcomerWave(int index, long atPlaytimeTicks, int visits) {}
