package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.PhysicsConfig;
import aaa.refabriced.fluid.WaterBodies;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;

/**
 * Bubbles and splashes: whatever touches water (player, mob, boat, item) throws droplets and releases bubbles;
 * fast / falling water splashes and bubbles by itself. Client-side particles, no networking.
 */
public final class Splashes {
    private static final HashMap<Integer, Boolean> WET = new HashMap<>();
    private static ClientWorld lastWorld;

    private Splashes() {}

    public static void tick(ClientWorld w) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (w != lastWorld) { WET.clear(); lastWorld = w; }
        if (!cfg.bubblesEnabled) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.gameRenderer == null || mc.gameRenderer.getCamera() == null) return;
        Vec3d cam = mc.gameRenderer.getCamera().getPos();
        long now = w.getTime();

        // 1) things touching the water
        for (Entity e : w.getEntities()) {
            if (e.isSpectator() || e.squaredDistanceTo(cam) > 40.0 * 40.0) continue;
            int id = e.getId();
            boolean wet = e.isTouchingWater();
            Boolean was = WET.put(id, wet);
            if (!wet) continue;
            double dx = e.getX() - e.prevX, dy = e.getY() - e.prevY, dz = e.getZ() - e.prevZ;
            double sp = Math.sqrt(dx * dx + dz * dz);
            boolean entered = Boolean.FALSE.equals(was);
            boolean moving = sp > 0.03;
            if (!entered && !moving && !(e instanceof BoatEntity && (now + id) % 30 == 0)) continue;
            if (!entered && moving && (now + id) % 3 != 0) continue;

            double surface = WaterBodies.waterSurface(w, e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ());
            if (Double.isNaN(surface)) continue;
            boolean atSurface = e.getY() <= surface + 0.4 && e.getY() + e.getHeight() >= surface - 0.5;
            double width = Math.max(0.3, e.getWidth() * 0.5);

            if (entered && atSurface) {
                double s = MathHelper.clamp(0.5 + Math.abs(dy) * 2.5 + sp * 3.0, 0.5, 2.0);
                int drops = (int) (8 + s * 10);
                for (int i = 0; i < drops; i++) {
                    double ang = w.random.nextDouble() * Math.PI * 2.0, r = width * (0.4 + w.random.nextDouble() * 0.8);
                    double v = 0.04 + w.random.nextDouble() * 0.10 * s;
                    w.addParticle(ParticleTypes.SPLASH, e.getX() + Math.cos(ang) * r, surface + 0.05, e.getZ() + Math.sin(ang) * r,
                            Math.cos(ang) * v, 0.12 + w.random.nextDouble() * 0.18 * s, Math.sin(ang) * v);
                }
                int bubbles = (int) (5 + s * 6);
                for (int i = 0; i < bubbles; i++) {
                    w.addParticle(ParticleTypes.BUBBLE, e.getX() + (w.random.nextDouble() - 0.5) * width * 2.0,
                            surface - 0.2 - w.random.nextDouble() * 0.9, e.getZ() + (w.random.nextDouble() - 0.5) * width * 2.0,
                            0.0, 0.05 + w.random.nextDouble() * 0.08, 0.0);
                }
            } else if (moving || e instanceof BoatEntity) {
                double s = MathHelper.clamp(sp * 6.0, 0.3, 1.2);
                if (atSurface) {
                    int drops = 1 + (int) (s * 2);
                    for (int i = 0; i < drops; i++) {
                        w.addParticle(ParticleTypes.SPLASH, e.getX() + (w.random.nextDouble() - 0.5) * width * 2.0, surface + 0.05,
                                e.getZ() + (w.random.nextDouble() - 0.5) * width * 2.0, dx * 0.6, 0.05 + w.random.nextDouble() * 0.08, dz * 0.6);
                    }
                }
                if (w.random.nextFloat() < 0.5f * (float) s) {
                    w.addParticle(ParticleTypes.BUBBLE, e.getX() + (w.random.nextDouble() - 0.5) * width,
                            Math.min(surface - 0.15, e.getY() + e.getHeight() * 0.5), e.getZ() + (w.random.nextDouble() - 0.5) * width,
                            0.0, 0.06, 0.0);
                }
            }
        }
        if (WET.size() > 4000) WET.clear();

        // 2) fast / falling water splashes and bubbles by itself (uses the fine surface grid around the player)
        PlayerEntity p = mc.player;
        SurfaceGrid g = OceanRenderer.NEAR;
        if (p == null || g.world != w || g.n < 2) return;
        for (int c = 0; c < cfg.bubbleFlowPerTick; c++) {
            int i = w.random.nextInt(g.n), j = w.random.nextInt(g.n);
            int k = j * g.n + i;
            if (Double.isNaN(g.y[k]) || g.steep[k] < 0.4f) continue;
            double x = g.gx0 + i * g.step + w.random.nextDouble(), z = g.gz0 + j * g.step + w.random.nextDouble();
            double dxp = x - p.getX(), dzp = z - p.getZ();
            if (dxp * dxp + dzp * dzp > 28.0 * 28.0) continue;
            float st = g.steep[k];
            w.addParticle(ParticleTypes.SPLASH, x, g.y[k] + 0.05, z, g.vx[k] * 0.04, 0.08 + w.random.nextDouble() * 0.12 * st, g.vz[k] * 0.04);
            if (w.random.nextFloat() < 0.6f) {
                w.addParticle(ParticleTypes.BUBBLE, x, g.y[k] - 0.2 - w.random.nextDouble() * 0.5, z, g.vx[k] * 0.05, 0.06, g.vz[k] * 0.05);
            }
            if (st > 0.8f && w.random.nextFloat() < 0.4f) {
                w.addParticle(ParticleTypes.BUBBLE_POP, x, g.y[k] + 0.1, z, 0.0, 0.02, 0.0);
            }
        }
    }
}
