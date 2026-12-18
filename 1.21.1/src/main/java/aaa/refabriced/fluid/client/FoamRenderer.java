package aaa.refabriced.fluid.client;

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

/**
 * White water: foam drawn on top of the water surface (so it works with any shader pack, the shader keeps
 * drawing the water itself). Foam appears
 *   - where water flows (stronger = faster), scrolling along the flow direction like rapids,
 *   - where water falls (waterfall base),
 *   - along banks and around rocks (calm shore lapping).
 * The surface is sampled from the loaded chunks every 10 ticks; the scrolling is animated every frame.
 */
public final class FoamRenderer {
    private static ClientWorld gridWorld;
    private static long gridTime = Long.MIN_VALUE;
    private static int n, gx0, gz0, radius;
    private static float[] str = new float[0], vx = new float[0], vz = new float[0];
    private static double[] sy = new double[0];
    private static boolean[] wet = new boolean[0];

    private FoamRenderer() {}

    private static void refresh(ClientWorld w, Vec3d cp) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        int r = Math.max(8, cfg.foamSurfaceRadius);
        long now = w.getTime();
        boolean stale = w != gridWorld || n == 0 || now < gridTime || now - gridTime >= 10 || r != radius
                || Math.abs(MathHelper.floor(cp.x) - (gx0 + radius)) > 6 || Math.abs(MathHelper.floor(cp.z) - (gz0 + radius)) > 6;
        if (!stale) return;
        gridWorld = w; gridTime = now; radius = r;
        n = 2 * r + 1;
        gx0 = MathHelper.floor(cp.x) - r;
        gz0 = MathHelper.floor(cp.z) - r;
        int total = n * n;
        if (str.length != total) { str = new float[total]; vx = new float[total]; vz = new float[total]; sy = new double[total]; wet = new boolean[total]; }

        BlockPos.Mutable p = new BlockPos.Mutable();
        BlockPos.Mutable q = new BlockPos.Mutable();
        int[] dx = {1, -1, 0, 0}, dz = {0, 0, 1, -1};
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                int x = gx0 + i, z = gz0 + j;
                wet[k] = false; str[k] = 0f; vx[k] = 0f; vz[k] = 0f;
                WorldChunk c = w.getChunkManager().getWorldChunk(x >> 4, z >> 4);
                if (c == null) continue;
                int top = c.getHeightmap(Heightmap.Type.WORLD_SURFACE).get(x & 15, z & 15) - 1;
                if (top < w.getBottomY()) continue;
                p.set(x, top, z);
                FluidState fs = c.getFluidState(p);
                if (!fs.isIn(FluidTags.WATER)) continue;
                wet[k] = true;
                sy[k] = top + fs.getHeight(w, p);

                // Only a strong current makes white water: falling water, or a steep flowing slope
                // (big level difference to a neighbour, or a step down). Calm water and plain banks: no foam.
                Vec3d v = fs.getVelocity(w, p);
                boolean falling = fs.getFluid() instanceof FlowableFluid && fs.contains(FlowableFluid.FALLING) && fs.get(FlowableFluid.FALLING);
                float strong = 0f;
                if (falling) {
                    strong = 1f;
                } else if (!fs.isStill()) {
                    double h = fs.getHeight(w, p), diff = 0.0;
                    boolean rock = false;
                    for (int d = 0; d < 4; d++) {
                        q.set(x + dx[d], top, z + dz[d]);
                        FluidState f2 = w.getFluidState(q);
                        if (f2.isIn(FluidTags.WATER)) {
                            diff = Math.max(diff, Math.abs(h - f2.getHeight(w, q)));
                        } else {
                            BlockState bs = w.getBlockState(q);
                            if (bs.isAir()) {
                                q.set(x + dx[d], top - 1, z + dz[d]);
                                if (w.getFluidState(q).isIn(FluidTags.WATER)) diff = Math.max(diff, 0.6); // step down
                            } else if (!bs.getCollisionShape(w, q).isEmpty()) {
                                rock = true;
                            }
                        }
                    }
                    strong = (float) MathHelper.clamp((diff * 9.0 - 1.0) / 3.0, 0.0, 1.0); // 2 levels = weak, 4+ = full
                    if (rock && strong > 0.2f) strong = Math.min(1f, strong + 0.25f);
                }
                str[k] = strong * (float) cfg.foamSurfaceStrength;
                vx[k] = (float) v.x; vz[k] = (float) v.z;
            }
        }
    }

    /** Appends the foam quads (texture = foam.png). Returns the number of quads. */
    public static int draw(BufferBuilder bb, Matrix4f m, ClientWorld w, Vec3d cp, double t, float light) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.foamSurfaceEnabled) return 0;
        refresh(w, cp);
        if (n < 2) return 0;
        int c = OceanRenderer.clamp255(255f * light);
        int quads = 0;
        double maxD2 = (double) radius * radius;
        for (int j = 0; j < n - 1; j++) {
            for (int i = 0; i < n - 1; i++) {
                int k00 = j * n + i, k10 = k00 + 1, k01 = k00 + n, k11 = k01 + 1;
                if (!(wet[k00] && wet[k10] && wet[k01] && wet[k11])) continue;
                float s00 = str[k00], s10 = str[k10], s01 = str[k01], s11 = str[k11];
                float mx = Math.max(Math.max(s00, s10), Math.max(s01, s11));
                if (mx < 0.12f) continue;
                double wx = gx0 + i + 0.5, wz = gz0 + j + 0.5;
                double ddx = wx - cp.x, ddz = wz - cp.z;
                double d2 = ddx * ddx + ddz * ddz;
                if (d2 > maxD2) continue;
                float distFade = 1f - (float) (d2 / maxD2);

                float avx = (vx[k00] + vx[k10] + vx[k01] + vx[k11]) * 0.25f;
                float avz = (vz[k00] + vz[k10] + vz[k01] + vz[k11]) * 0.25f;
                float x0 = (float) (wx - cp.x), x1 = x0 + 1f, z0 = (float) (wz - cp.z), z1 = z0 + 1f;

                for (int layer = 0; layer < 2; layer++) {
                    double scale = layer == 0 ? 0.30 : 0.17;
                    double speed = layer == 0 ? 0.9 : 0.55;
                    double drift = layer == 0 ? 0.03 : -0.02; // calm shore foam still drifts a little
                    float u0 = (float) ((wx * scale - (avx * speed + drift) * t) % 1.0);
                    float v0 = (float) ((wz * scale - (avz * speed + drift * 0.6) * t + (layer == 0 ? 0.0 : 0.37)) % 1.0);
                    float us = (float) scale;
                    float lift = layer == 0 ? 0.03f : 0.045f;
                    float lf = layer == 0 ? 0.85f : 0.55f;
                    int a00 = alpha(s00, lf, distFade), a10 = alpha(s10, lf, distFade), a01 = alpha(s01, lf, distFade), a11 = alpha(s11, lf, distFade);
                    OceanRenderer.vtx(bb, m, x0, (float) (sy[k00] + lift - cp.y), z0, u0, v0, c, c, c, a00);
                    OceanRenderer.vtx(bb, m, x0, (float) (sy[k01] + lift - cp.y), z1, u0, v0 + us, c, c, c, a01);
                    OceanRenderer.vtx(bb, m, x1, (float) (sy[k11] + lift - cp.y), z1, u0 + us, v0 + us, c, c, c, a11);
                    OceanRenderer.vtx(bb, m, x1, (float) (sy[k10] + lift - cp.y), z0, u0 + us, v0, c, c, c, a10);
                    quads++;
                }
            }
        }
        return quads;
    }

    private static int alpha(float s, float layerFactor, float distFade) {
        float a = (s < 0.12f ? 0f : s) * 0.9f * layerFactor * distFade;
        return Math.max(0, Math.min(255, (int) (a * 255f)));
    }
}
