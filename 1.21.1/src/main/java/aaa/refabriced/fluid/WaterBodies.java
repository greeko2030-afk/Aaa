package aaa.refabriced.fluid;

import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Which water is "open water"? A still surface body is large (gets ocean waves) when it covers more than
 * PhysicsConfig.waveMinAreaBlocks surface blocks (144 = 12x12). Works on client and server worlds and never
 * loads chunks.
 */
public final class WaterBodies {
    public static final int NONE = Integer.MIN_VALUE;
    public static final int UNLOADED = Integer.MIN_VALUE + 1;

    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 1, -1};
    /** world -> (packed column -> expiry*2 + large). Each world is only touched by its own thread. */
    private static final Map<World, Map<Long, Long>> CACHES = Collections.synchronizedMap(new WeakHashMap<>());

    private WaterBodies() {}

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }
    private static int kx(long k) { return (int) (k >> 32); }
    private static int kz(long k) { return (int) k; }

    /** Y of the top block of this column if it is a full surface water block; NONE if not; UNLOADED if no chunk. */
    public static int surfaceY(World w, int x, int z) {
        WorldChunk c = w.getChunkManager().getWorldChunk(x >> 4, z >> 4);
        if (c == null) return UNLOADED;
        int top = c.getHeightmap(Heightmap.Type.WORLD_SURFACE).get(x & 15, z & 15) - 1;
        if (top < w.getBottomY()) return NONE;
        FluidState fs = c.getFluidState(new BlockPos(x, top, z));
        return fs.isIn(FluidTags.WATER) && fs.getLevel() >= 8 ? top : NONE;
    }

    /** Is the surface water body that contains this column bigger than 12x12 (waveMinAreaBlocks)? */
    public static boolean isLarge(World w, int x, int z) {
        long now = w.getTime();
        Map<Long, Long> cache = CACHES.computeIfAbsent(w, k -> new HashMap<>());
        if (cache.size() > 150_000) cache.clear();
        Long e = cache.get(key(x, z));
        if (e != null && (e >> 1) > now) return (e & 1L) == 1L;

        int top = surfaceY(w, x, z);
        if (top <= UNLOADED) return false;

        int limit = Math.max(1, PhysicsConfig.INSTANCE.waveMinAreaBlocks);
        ArrayDeque<Long> queue = new ArrayDeque<>();
        HashSet<Long> seen = new HashSet<>();
        ArrayList<Long> members = new ArrayList<>();
        long k0 = key(x, z);
        seen.add(k0);
        members.add(k0);
        queue.add(k0);
        boolean large = false;
        search:
        while (!queue.isEmpty()) {
            long k = queue.poll();
            int cx = kx(k), cz = kz(k);
            for (int i = 0; i < 4; i++) {
                int nx = cx + DX[i], nz = cz + DZ[i];
                long nk = key(nx, nz);
                if (!seen.add(nk)) continue;
                int ny = surfaceY(w, nx, nz);
                if (ny == UNLOADED) { large = true; break search; } // body continues past the loaded area
                if (ny != top) continue;
                Long ce = cache.get(nk);
                if (ce != null && (ce >> 1) > now) { large = (ce & 1L) == 1L; break search; }
                members.add(nk);
                queue.add(nk);
                if (members.size() > limit) { large = true; break search; }
            }
        }
        long expiry = now + 80 + ((x * 31 + z) & 31);
        long val = expiry * 2 + (large ? 1 : 0);
        for (long m : members) cache.put(m, val);
        return large;
    }

    /** 0..1: how strongly ocean waves act at this spot (0 = calm: small pool, shore, not open surface water). */
    public static double waveFactor(World w, double x, double z) {
        int bx = MathHelper.floor(x), bz = MathHelper.floor(z);
        int top = surfaceY(w, bx, bz);
        if (top <= UNLOADED) return 0.0;
        if (!isLarge(w, bx, bz)) return 0.0;
        double fade = Math.max(1.0, PhysicsConfig.INSTANCE.waveShoreFade);
        double[] ds = {fade * 0.3, fade * 0.65, fade};
        int water = 0, total = 0;
        for (double d : ds) {
            for (int a = 0; a < 8; a++) {
                double ang = a * Math.PI / 4.0;
                int sy = surfaceY(w, bx + (int) Math.round(Math.cos(ang) * d), bz + (int) Math.round(Math.sin(ang) * d));
                total++;
                if (sy == top || sy == UNLOADED) water++;
            }
        }
        double frac = (double) water / total;
        double s = MathHelper.clamp((frac - 0.6) / 0.35, 0.0, 1.0);
        return s * s * (3.0 - 2.0 * s);
    }

    /** Surface height of the water column at (x, y, z) (y = roughly where the entity is). NaN if no water there. */
    public static double waterSurface(World w, double x, double y, double z) {
        BlockPos.Mutable p = new BlockPos.Mutable(MathHelper.floor(x), MathHelper.floor(y), MathHelper.floor(z));
        if (!w.getFluidState(p).isIn(FluidTags.WATER)) {
            p.setY(p.getY() - 1);
            if (!w.getFluidState(p).isIn(FluidTags.WATER)) return Double.NaN;
        }
        for (int i = 0; i < 16; i++) {
            p.setY(p.getY() + 1);
            if (!w.getFluidState(p).isIn(FluidTags.WATER)) { p.setY(p.getY() - 1); break; }
        }
        return p.getY() + w.getFluidState(p).getHeight(w, p);
    }
}
