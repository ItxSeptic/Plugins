package me.voiddepths;

import org.bukkit.Material;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.util.noise.SimplexNoiseGenerator;

import java.util.Random;

/** Infinite, deterministic volcanic wasteland floating over nothing. */
public final class VolcanoGenerator extends ChunkGenerator {

    private static final int CELL = 384; // at most one volcano per cell

    private final long seed;
    private final SimplexNoiseGenerator hills, detail, holes, rivers, cracks, warp, thickness;

    public VolcanoGenerator(long seed) {
        this.seed = seed;
        hills = new SimplexNoiseGenerator(seed + 1);
        detail = new SimplexNoiseGenerator(seed + 2);
        holes = new SimplexNoiseGenerator(seed + 3);
        rivers = new SimplexNoiseGenerator(seed + 4);
        cracks = new SimplexNoiseGenerator(seed + 5);
        warp = new SimplexNoiseGenerator(seed + 6);
        thickness = new SimplexNoiseGenerator(seed + 7);
    }

    /** bottom..top is solid; lava is the highest lava block, or MIN_VALUE if none. */
    private record Column(int bottom, int top, int lava, boolean crack, double hole) {}

    /** Returns null for a void hole. */
    private Column column(int x, int z) {
        // Warping makes hole edges and lava streams jagged and winding
        double wx = x + warp.noise(x * 0.02, z * 0.02) * 14;
        double wz = z + warp.noise(z * 0.02 + 100, x * 0.02 + 100) * 14;

        double hole = holes.noise(wx * 0.014, wz * 0.014)
                + detail.noise(x * 0.07, z * 0.07) * 0.08;
        if (hole > 0.6) return null;

        double height = 55 + hills.noise(x * 0.008, z * 0.008) * 10
                + detail.noise(x * 0.04, z * 0.04) * 3;

        // Volcanoes
        double crater = -1;      // lava level inside a crater
        boolean flow = false;    // lava running down a volcano's side
        int cellX = Math.floorDiv(x, CELL), cellZ = Math.floorDiv(z, CELL);
        Random r = new Random(seed ^ (cellX * 341873128712L + cellZ * 132897987541L));
        if (r.nextDouble() < 0.75) {
            double radius = 80 + r.nextInt(40);
            double peak = 55 + r.nextInt(30);
            // Kept fully inside its cell so cones are never cut off
            double cx = cellX * CELL + 130 + r.nextInt(CELL - 260);
            double cz = cellZ * CELL + 130 + r.nextInt(CELL - 260);
            double dx = wx - cx, dz = wz - cz;
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < radius) {
                double rim = radius * 0.16;
                double slope = 1 - Math.max(d, rim) / radius;
                double base = height;
                height += peak * Math.pow(slope, 1.5);
                if (d < rim) {
                    crater = base + peak * Math.pow(1 - rim / radius, 1.5) - 3;
                    height = crater - 5 - (1 - d / rim) * 6;
                    hole = -1; // no holes through the crater
                } else {
                    double angle = Math.atan2(dz, dx);
                    double streak = rivers.noise(Math.cos(angle) * 3 + cellX * 17,
                            Math.sin(angle) * 3 + cellZ * 17);
                    flow = Math.abs(streak) < 0.07;
                }
            }
        }

        int top = (int) height;
        int lava = Integer.MIN_VALUE;
        boolean crack = Math.abs(cracks.noise(wx * 0.035, wz * 0.035)) < 0.04;

        if (crater >= 0) {
            lava = (int) crater;
        } else if (flow) {
            lava = top;
            top -= 1;
        } else if (Math.abs(rivers.noise(wx * 0.009, wz * 0.009)) < 0.045) {
            // Lava stream in a trench that breaks the ground
            lava = top - 3;
            top -= 5;
        }

        // Thick in the middle, crumbling thin next to holes
        double depth = 24 + thickness.noise(x * 0.03, z * 0.03) * 10;
        if (hole > 0.38) depth *= Math.max(0.12, (0.6 - hole) / 0.22);
        int bottom = Math.max(5, top - (int) depth);

        return new Column(bottom, top, lava, crack, hole);
    }

    @Override
    public void generateNoise(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = (chunkX << 4) + lx, z = (chunkZ << 4) + lz;
                Column c = column(x, z);
                if (c == null) continue;

                for (int y = c.bottom(); y <= c.top(); y++) {
                    data.setBlock(lx, y, lz, rock(x, y, z, c));
                }
                for (int y = c.top() + 1; y <= c.lava(); y++) {
                    data.setBlock(lx, y, lz, Material.LAVA);
                }
                // Scattered jagged basalt spikes
                if (c.lava() == Integer.MIN_VALUE && roll(x, 0, z) < 4) {
                    int spike = 2 + roll(x, 1, z) % 7;
                    for (int y = 1; y <= spike; y++) {
                        data.setBlock(lx, c.top() + y, lz, Material.BASALT);
                    }
                }
            }
        }
    }

    private Material rock(int x, int y, int z, Column c) {
        int n = roll(x, y, z);
        boolean surface = y >= c.top() - 1;
        if (surface && c.crack()) return Material.MAGMA_BLOCK;
        if (c.lava() != Integer.MIN_VALUE && y >= c.top() - 1) {
            return n < 500 ? Material.MAGMA_BLOCK : Material.BLACKSTONE;
        }
        if (surface) {
            if (n < 350) return Material.BLACKSTONE;
            if (n < 600) return Material.BASALT;
            if (n < 750) return Material.COBBLED_DEEPSLATE;
            if (n < 880) return Material.TUFF;
            if (n < 995) return Material.SMOOTH_BASALT;
            return Material.CRYING_OBSIDIAN;
        }
        if (n < 8) return Material.GILDED_BLACKSTONE;
        if (n < 14) return Material.ANCIENT_DEBRIS;
        if (n < 40) return Material.MAGMA_BLOCK;
        return n < 550 ? Material.BLACKSTONE : Material.DEEPSLATE;
    }

    /** Stable pseudo-random number from 0 to 999 for a block position. */
    private int roll(int x, int y, int z) {
        long h = seed ^ (x * 3129871L) ^ (z * 116129781L) ^ (y * 42317861L);
        h = h * h * 42317861L + h * 11L;
        return (int) Math.floorMod(h >> 16, 1000L);
    }

    /** Finds solid, lava-free ground near x,z. Returns {x, z, groundY}. */
    public int[] findSafeSpot(int x, int z) {
        for (int radius = 0; radius <= 640; radius += 8) {
            int steps = Math.max(1, radius / 2);
            for (int i = 0; i < steps; i++) {
                double a = 2 * Math.PI * i / steps;
                int px = x + (int) (Math.cos(a) * radius);
                int pz = z + (int) (Math.sin(a) * radius);
                if (isSafe(px, pz)) return new int[]{px, pz, column(px, pz).top()};
            }
        }
        return new int[]{x, z, 120};
    }

    private boolean isSafe(int x, int z) {
        // Require a small solid patch so a slight drift doesn't kill
        for (int dx = -4; dx <= 4; dx += 4) {
            for (int dz = -4; dz <= 4; dz += 4) {
                Column c = column(x + dx, z + dz);
                if (c == null || c.lava() != Integer.MIN_VALUE || c.hole() > 0.45) return false;
            }
        }
        return true;
    }

    @Override
    public boolean shouldGenerateMobSpawns() {
        return true;
    }
}
