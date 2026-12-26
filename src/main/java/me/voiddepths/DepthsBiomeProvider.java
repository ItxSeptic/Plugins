package me.voiddepths;

import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.WorldInfo;

import java.util.List;

/** Basalt Deltas everywhere: falling ash, grey-purple fog, magma cubes and ghasts. */
public final class DepthsBiomeProvider extends BiomeProvider {
    @Override
    public Biome getBiome(WorldInfo info, int x, int y, int z) {
        return Biome.BASALT_DELTAS;
    }

    @Override
    public List<Biome> getBiomes(WorldInfo info) {
        return List.of(Biome.BASALT_DELTAS);
    }
}
