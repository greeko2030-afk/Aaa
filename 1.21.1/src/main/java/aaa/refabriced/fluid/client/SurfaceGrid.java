package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.chunk.WorldChunk;
import org.joml.Matrix4f;

import java.util.Arrays;

/**
 * A grid of water-surface columns around the camera, drawn as a translucent reflective surface that follows the
 * real water: it bends naturally, carries the big irregular ocean waves, deforms along flowing water, follows
 * every hole and step of the terrain (each column keeps its own water height, so flowing water is a smooth
 * slope instead of vanilla's steps) and reflects sky, horizon and the sun / moon.
 * Two instances are used: a fine one near the camera and a coarse one for the far ocean.
 */
final class SurfaceGrid {
    /** Everything the colour of a surface point depends on, set once per frame. */
    static final class Env {
        float lx, ly, lz;                 // direction to sun (or moon)
        float sunI, sr, sg, sb;           // sun strength and colour (0..255)
        float hr, hg, hb;                 // horizon colour (0..255)
        float zr, zg, zb;                 // zenith colour (0..255)
        float dr, dg, db;                 // deep water colour (0..255)
        float refl, spec, a0, waveAlpha, crest, rain;
    }

    final int step;
    int radius;
    int n, gx0, gz0;
    ClientWorld world;
    long time = Long.MIN_VALUE;
    double camX, camZ;

    double[] y = new double[0], ty = new double[0];
    boolean[] full = new boolean[0], unl = new boolean[0], interior = new boolean[0], compLarge = new boolean[0];
    float[] vx = new float[0], vz = new float[0], flowStr = new float[0], steep = new float[0], fade = new float[0];
    float[] hbig = new float[0], sx = new float[0], sz = new float[0];
    int[] comp = new int[0], queue = new int[0], dist = new int[0], col = new int[0];

    SurfaceGrid(int step, int radius) { this.step = step; this.radius = radius; }

    // ---------------------------------------------------------------- sampling (every ~1.5 s)
    void refresh(ClientWorld w, Vec3d cp, int newRadius) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        long now = w.getTime();
        double lim = Math.max(4.0, step * 2.0);
        boolean stale = w != world || n == 0 || now < time || now - time >= 30 || newRadius != radius
                || Math.abs(cp.x - camX) > lim || Math.abs(cp.z - camZ) > lim;
        if (!stale) return;
        world = w; time = now; camX = cp.x; camZ = cp.z; radius = newRadius;
        int half = Math.max(2, radius / step);
        n = 2 * half + 1;
        gx0 = Math.floorDiv(MathHelper.floor(cp.x), step) * step - half * step;
        gz0 = Math.floorDiv(MathHelper.floor(cp.z), step) * step - half * step;
        int total = n * n;
        if (y.length != total) {
            y = new double[total]; ty = new double[total];
            full = new boolean[total]; unl = new boolean[total]; interior = new boolean[total]; compLarge = new boolean[total];
            vx = new float[total]; vz = new float[total]; flowStr = new float[total]; steep = new float[total]; fade = new float[total];
            hbig = new float[total]; sx = new float[total]; sz = new float[total];
            comp = new int[total]; queue = new int[total]; dist = new int[total]; col = new int[total];
        }

        // 1) sample the top water block of every column
        BlockPos.Mutable p = new BlockPos.Mutable();
        BlockPos.Mutable q = new BlockPos.Mutable();
        int[] dx = {1, -1, 0, 0}, dz = {0, 0, 1, -1};
        int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;
        WorldChunk c = null;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                int wx = gx0 + i * step, wz = gz0 + j * step;
                int cx = wx >> 4, cz = wz >> 4;
                if (cx != lastCx || cz != lastCz) { c = w.getChunkManager().getWorldChunk(cx, cz); lastCx = cx; lastCz = cz; }
                unl[k] = c == null;
                y[k] = Double.NaN; full[k] = false; vx[k] = 0f; vz[k] = 0f; flowStr[k] = 0f; steep[k] = 0f;
                if (c == null) continue;
                int top = c.getHeightmap(Heightmap.Type.WORLD_SURFACE).get(wx & 15, wz & 15) - 1;
                if (top < w.getBottomY()) continue;
                p.set(wx, top, wz);
                FluidState fs = c.getFluidState(p);
                if (!fs.isIn(FluidTags.WATER)) continue;
                y[k] = top + fs.getHeight(w, p);
                boolean falling = fs.getFluid() instanceof FlowableFluid && fs.contains(FlowableFluid.FALLING) && fs.get(FlowableFluid.FALLING);
                if (fs.isStill() && !falling) {
                    full[k] = fs.getLevel() >= 8;
                    continue;
                }
                // flowing water: direction + how steep the flow is
                Vec3d v = fs.getVelocity(w, p);
                vx[k] = (float) v.x; vz[k] = (float) v.z;
                float st = 0f;
                if (falling) {
                    st = 1f;
                } else {
                    double h = fs.getHeight(w, p), diff = 0.0;
                    boolean rock = false;
                    for (int d = 0; d < 4; d++) {
                        q.set(wx + dx[d], top, wz + dz[d]);
                        FluidState f2 = w.getFluidState(q);
                        if (f2.isIn(FluidTags.WATER)) {
                            diff = Math.max(diff, Math.abs(h - f2.getHeight(w, q)));
                        } else {
                            BlockState bs = w.getBlockState(q);
                            if (bs.isAir()) {
                                q.set(wx + dx[d], top - 1, wz + dz[d]);
                                if (w.getFluidState(q).isIn(FluidTags.WATER)) diff = Math.max(diff, 0.6);
                            } else if (!bs.getCollisionShape(w, q).isEmpty()) {
                                rock = true;
                            }
                        }
                    }
                    st = (float) MathHelper.clamp((diff * 9.0 - 1.0) / 3.0, 0.0, 1.0);
                    if (rock && st > 0.2f) st = Math.min(1f, st + 0.25f);
                }
                steep[k] = st;
                flowStr[k] = Math.max(st, 0.3f);
            }
        }

        // 2) interior = every neighbour is water too (edge nodes fade out, so the layer has no hard border)
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                boolean in = !Double.isNaN(y[k]);
                if (in && i > 0) in = !Double.isNaN(y[k - 1]) || unl[k - 1];
                if (in && i < n - 1) in = !Double.isNaN(y[k + 1]) || unl[k + 1];
                if (in && j > 0) in = !Double.isNaN(y[k - n]) || unl[k - n];
                if (in && j < n - 1) in = !Double.isNaN(y[k + n]) || unl[k + n];
                interior[k] = in;
            }
        }

        // 3) big calm bodies: connected full nodes of the same level; > waveMinAreaBlocks (12x12) = real ocean waves
        Arrays.fill(comp, -1);
        int nc = 0;
        for (int k0 = 0; k0 < total; k0++) {
            if (!full[k0] || comp[k0] >= 0) continue;
            int head = 0, tail = 0, count = 0;
            boolean touch = false;
            comp[k0] = nc; queue[tail++] = k0;
            while (head < tail) {
                int k = queue[head++];
                count++;
                int i = k % n, j = k / n;
                if (i == 0 || j == 0 || i == n - 1 || j == n - 1) touch = true;
                for (int d = 0; d < 4; d++) {
                    int ni = i + (d == 0 ? 1 : d == 1 ? -1 : 0), nj = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;
                    int k2 = nj * n + ni;
                    if (unl[k2]) touch = true;
                    if (comp[k2] < 0 && full[k2] && y[k2] == y[k]) { comp[k2] = nc; queue[tail++] = k2; }
                }
            }
            compLarge[nc] = touch || (long) count * step * step > cfg.waveMinAreaBlocks;
            nc++;
        }

        // 4) waves fade out towards the shore
        final int INF = 1 << 20;
        for (int k = 0; k < total; k++) {
            boolean big = full[k] && compLarge[comp[k]];
            dist[k] = big || unl[k] ? INF : 0;
        }
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            int k = j * n + i;
            if (i > 0) dist[k] = Math.min(dist[k], dist[k - 1] + 1);
            if (j > 0) dist[k] = Math.min(dist[k], dist[k - n] + 1);
        }
        for (int j = n - 1; j >= 0; j--) for (int i = n - 1; i >= 0; i--) {
            int k = j * n + i;
            if (i < n - 1) dist[k] = Math.min(dist[k], dist[k + 1] + 1);
            if (j < n - 1) dist[k] = Math.min(dist[k], dist[k + n] + 1);
        }
        float fadeBlocks = (float) Math.max(1.0, cfg.waveShoreFade);
        for (int k = 0; k < total; k++) {
            boolean big = full[k] && compLarge[comp[k]];
            if (!big) { fade[k] = 0f; continue; }
            float xx = MathHelper.clamp(Math.min(dist[k], 1 << 12) * (float) step / fadeBlocks, 0f, 1f);
            fade[k] = xx * xx * (3f - 2f * xx);
        }
    }

    // ---------------------------------------------------------------- every frame
    /** Heights, slopes and colours for time t (seconds). */
    void update(double t, Vec3d cp, Env e) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (n < 2) return;
        double lift = 0.08;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                if (Double.isNaN(y[k])) { ty[k] = Double.NaN; hbig[k] = 0f; continue; }
                double wx = gx0 + i * step, wz = gz0 + j * step;
                double hb = fade[k] > 0f ? OceanWaves.height(wx, wz, t, fade[k]) : 0.0;
                double h = hb + OceanWaves.gentle(wx, wz, t);
                if (flowStr[k] > 0f) h += OceanWaves.flow(wx, wz, t, vx[k], vz[k], flowStr[k]);
                hbig[k] = (float) hb;
                ty[k] = y[k] + lift + h;
            }
        }
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                if (Double.isNaN(ty[k])) { col[k] = 0; continue; }
                double hl = i > 0 && !Double.isNaN(ty[k - 1]) ? ty[k - 1] : ty[k];
                double hr = i < n - 1 && !Double.isNaN(ty[k + 1]) ? ty[k + 1] : ty[k];
                double hd = j > 0 && !Double.isNaN(ty[k - n]) ? ty[k - n] : ty[k];
                double hu = j < n - 1 && !Double.isNaN(ty[k + n]) ? ty[k + n] : ty[k];
                sx[k] = (float) ((hr - hl) / ((hr != ty[k] && hl != ty[k]) ? 2.0 * step : (double) step));
                sz[k] = (float) ((hu - hd) / ((hu != ty[k] && hd != ty[k]) ? 2.0 * step : (double) step));
                col[k] = shade(k, gx0 + i * step - cp.x, ty[k] - cp.y, gz0 + j * step - cp.z, e);
            }
        }
    }

    /** Colour of one surface point: deep water + sky/horizon reflection (Fresnel) + sun glitter. Packed ARGB. */
    private int shade(int k, double dxp, double dyp, double dzp, Env e) {
        if (dyp > 0.0) return 0; // camera is below the surface: nothing to draw
        float px = (float) dxp, py = (float) dyp, pz = (float) dzp;
        float d = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (d < 1.0e-3f) return 0;
        float vx_ = -px / d, vy_ = -py / d, vz_ = -pz / d; // towards the camera
        float nx = -sx[k], ny = 1f, nz = -sz[k];
        float inv = 1f / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx *= inv; ny *= inv; nz *= inv;
        float ndv = Math.max(0f, nx * vx_ + ny * vy_ + nz * vz_);
        float qq = 1f - ndv;
        float q2 = qq * qq;
        float fres = Math.min(0.92f, (0.04f + 0.96f * q2 * q2 * qq) * e.refl);

        // reflected view ray -> environment colour (horizon at the bottom, zenith above)
        float ry = 2f * ndv * ny - vy_;
        float ev = MathHelper.clamp(ry * 1.6f, 0f, 1f);
        ev = (float) Math.sqrt(ev);
        float dark = ry < 0f ? 0.6f : 1f;
        float er = (e.hr * (1f - ev) + e.zr * ev) * dark;
        float eg = (e.hg * (1f - ev) + e.zg * ev) * dark;
        float eb = (e.hb * (1f - ev) + e.zb * ev) * dark;

        // sun / moon glitter (Blinn-Phong, exponent 256)
        float hx = e.lx + vx_, hy = e.ly + vy_, hz = e.lz + vz_;
        float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
        float spec = 0f;
        if (hl > 1.0e-4f) {
            float ndh = Math.max(0f, (nx * hx + ny * hy + nz * hz) / hl);
            for (int r = 0; r < 8; r++) ndh *= ndh;
            spec = ndh * e.sunI * e.spec;
        }

        float r = e.dr * (1f - fres) + er * fres + e.sr * spec;
        float g = e.dg * (1f - fres) + eg * fres + e.sg * spec;
        float b = e.db * (1f - fres) + eb * fres + e.sb * spec;
        float a = e.a0 + fres * 0.55f + spec * 0.8f;

        float hb = hbig[k];
        if (hb > 0f) { // big wave crest: more body, and white water on the highest crests
            float ce = MathHelper.clamp(hb / 0.35f, 0f, 1f);
            ce = ce * ce * (3f - 2f * ce);
            a = Math.max(a, e.waveAlpha * ce);
            float foam = MathHelper.clamp((hb - e.crest) / Math.max(0.2f, e.crest * 0.5f), 0f, 0.4f) * (1f - e.rain * 0.5f);
            r = r * (1f - foam) + 255f * foam;
            g = g * (1f - foam) + 255f * foam;
            b = b * (1f - foam) + 255f * foam;
        }
        if (!interior[k]) a *= 0.25f;
        a = MathHelper.clamp(a, 0f, 0.92f);
        return (OceanRenderer.clamp255(a * 255f) << 24) | (OceanRenderer.clamp255(r) << 16)
                | (OceanRenderer.clamp255(g) << 8) | OceanRenderer.clamp255(b);
    }

    /** Emits the quads. innerHalf > 0: skip quads fully inside that square around the camera (the fine grid covers it). */
    int draw(BufferBuilder bb, Matrix4f m, Vec3d cp, double innerHalf) {
        if (n < 2) return 0;
        int quads = 0;
        double maxR2 = (double) radius * radius;
        for (int j = 0; j < n - 1; j++) {
            for (int i = 0; i < n - 1; i++) {
                int k00 = j * n + i, k10 = k00 + 1, k01 = k00 + n, k11 = k01 + 1;
                int c00 = col[k00], c10 = col[k10], c01 = col[k01], c11 = col[k11];
                if (((c00 | c10 | c01 | c11) >>> 24) == 0) continue;
                if (Double.isNaN(ty[k00]) || Double.isNaN(ty[k10]) || Double.isNaN(ty[k01]) || Double.isNaN(ty[k11])) continue;
                double lo = Math.min(Math.min(ty[k00], ty[k10]), Math.min(ty[k01], ty[k11]));
                double hi = Math.max(Math.max(ty[k00], ty[k10]), Math.max(ty[k01], ty[k11]));
                if (hi - lo > 1.3) continue; // a cliff / waterfall edge, not a surface
                double wx = gx0 + i * step, wz = gz0 + j * step;
                double ddx = wx - cp.x, ddz = wz - cp.z;
                if (ddx * ddx + ddz * ddz > maxR2) continue;
                if (innerHalf > 0.0 && Math.abs(ddx) <= innerHalf && Math.abs(ddx + step) <= innerHalf
                        && Math.abs(ddz) <= innerHalf && Math.abs(ddz + step) <= innerHalf) continue; // fine grid covers it
                float x0 = (float) (wx - cp.x), x1 = x0 + step, z0 = (float) (wz - cp.z), z1 = z0 + step;
                put(bb, m, x0, (float) (ty[k00] - cp.y), z0, c00);
                put(bb, m, x0, (float) (ty[k01] - cp.y), z1, c01);
                put(bb, m, x1, (float) (ty[k11] - cp.y), z1, c11);
                put(bb, m, x1, (float) (ty[k10] - cp.y), z0, c10);
                quads++;
            }
        }
        return quads;
    }

    private static void put(BufferBuilder bb, Matrix4f m, float x, float y, float z, int argb) {
        OceanRenderer.vtx(bb, m, x, y, z, 0f, 0f, (argb >> 16) & 255, (argb >> 8) & 255, argb & 255, argb >>> 24);
    }
}
