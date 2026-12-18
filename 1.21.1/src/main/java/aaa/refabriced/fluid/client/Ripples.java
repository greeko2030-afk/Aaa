package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import aaa.refabriced.fluid.WaterBodies;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Expanding rings on the water surface. Created when a boat / player / mob / item moves in water or falls into
 * it (detected on the client, no networking needed). Works on every water surface, big or small.
 */
public final class Ripples {
    private static final double LIFE = 3.2;      // seconds
    private static final double SPEED = 2.2;     // blocks per second the ring front travels
    private static final int RAD = 10, ANG = 28;
    private static final double TAU = Math.PI * 2.0;

    private static final class Ripple {
        final double x, z, y; final float s; final long born;
        Ripple(double x, double z, double y, float s, long born) { this.x = x; this.z = z; this.y = y; this.s = s; this.born = born; }
    }

    private static final ArrayList<Ripple> LIST = new ArrayList<>();
    private static final HashMap<Integer, Boolean> WET = new HashMap<>();
    private static ClientWorld lastWorld;
    private static final float[] PX = new float[(RAD + 1) * (ANG + 1)], PY = new float[PX.length],
            PZ = new float[PX.length], PA = new float[PX.length];

    private Ripples() {}

    public static boolean hasAny() { return !LIST.isEmpty(); }

    public static void tick(ClientWorld w) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (w != lastWorld) { LIST.clear(); WET.clear(); lastWorld = w; }
        if (!cfg.ripplesEnabled) return;
        long now = w.getTime();
        LIST.removeIf(r -> (now - r.born) / 20.0 > LIFE);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.gameRenderer == null || mc.gameRenderer.getCamera() == null) return;
        Vec3d cam = mc.gameRenderer.getCamera().getPos();
        double t = OceanWaves.time(w, 0f);

        for (Entity e : w.getEntities()) {
            if (e.isSpectator() || e.squaredDistanceTo(cam) > 48.0 * 48.0) continue;
            int id = e.getId();
            boolean wet = e.isTouchingWater();
            Boolean was = WET.put(id, wet);
            if (!wet) continue;

            double dx = e.getX() - e.prevX, dy = e.getY() - e.prevY, dz = e.getZ() - e.prevZ;
            double sp = Math.sqrt(dx * dx + dz * dz);
            boolean entered = Boolean.FALSE.equals(was);
            boolean boat = e instanceof BoatEntity;
            boolean moving = sp > 0.035;
            boolean idleBoat = boat && !moving && (now + id) % 26 == 0;
            if (!entered && !moving && !idleBoat) continue;
            if (!entered && moving && (now + id) % (boat ? 3 : 5) != 0) continue; // throttle

            double surface = WaterBodies.waterSurface(w, e.getX(), e.getY() + e.getHeight() * 0.5, e.getZ());
            if (Double.isNaN(surface)) continue;
            // a boat riding a crest sits above the flat level: compare against the visible surface
            double vis = surface;
            if (boat) vis += OceanWaves.height(e.getX(), e.getZ(), t, OceanWaves.physicsFactor(w, e.getX(), e.getZ()));
            if (e.getY() > vis + 0.35 || e.getY() + e.getHeight() < vis - 0.6) continue;

            float s = entered ? (float) MathHelper.clamp(0.6 + Math.abs(dy) * 3.0 + sp * 3.0, 0.6, 1.8)
                    : idleBoat ? 0.3f : (float) MathHelper.clamp(sp * 5.0, 0.2, 1.0);
            add(e.getX(), e.getZ(), surface, s, now);
        }
        if (WET.size() > 4000) WET.clear();
    }

    private static void add(double x, double z, double y, float s, long now) {
        if (LIST.size() >= Math.max(1, PhysicsConfig.INSTANCE.rippleMax)) LIST.remove(0);
        LIST.add(new Ripple(x, z, y, s, now));
    }

    /** Texture coordinate from a camera-relative position (the texture repeats). */
    private static float uv(float p, float off) { return p * 0.25f + off; }

    /** Appends the ring meshes. nowTicks = world time + partial tick, t = same in seconds. */
    public static void draw(BufferBuilder bb, Matrix4f m, ClientWorld w, Vec3d cp, double nowTicks, double t, float light) {
        int cr = OceanRenderer.clamp255(225f * light), cg = OceanRenderer.clamp255(240f * light), cb = OceanRenderer.clamp255(255f * light);
        for (Ripple r : LIST) {
            double age = (nowTicks - r.born) / 20.0;
            if (age < 0.0 || age > LIFE) continue;
            double ddx = r.x - cp.x, ddz = r.z - cp.z;
            if (ddx * ddx + ddz * ddz > 80.0 * 80.0) continue;
            double front = SPEED * age;
            double env = r.s * Math.exp(-age / 1.5) / (1.0 + 0.35 * front) * Math.min(1.0, age * 8.0);
            if (env < 0.02) continue;
            double rIn = Math.max(0.0, front - 2.0), rOut = front + 0.8;
            double f = OceanWaves.visualFactor(w, r.x, r.z); // rings ride the drawn swell
            float uo = (float) ((r.born % 7) * 0.13);

            for (int ia = 0; ia <= ANG; ia++) {
                double ang = TAU * ia / ANG, ca = Math.cos(ang), sa = Math.sin(ang);
                for (int ir = 0; ir <= RAD; ir++) {
                    double rad = rIn + (rOut - rIn) * ir / RAD;
                    double px = r.x + ca * rad, pz = r.z + sa * rad;
                    double q0 = (rad - front) / 0.45, q1 = (rad - (front - 0.9)) / 0.45;
                    double g0 = Math.exp(-q0 * q0), g1 = 0.55 * Math.exp(-q1 * q1);
                    double disp = env * 0.14 * (g0 * Math.cos((rad - front) * 6.0) + g1 * Math.cos((rad - front + 0.9) * 6.0));
                    double alpha = Math.min(0.6, env * 1.6 * (g0 + g1));
                    double wy = f > 0.0 ? OceanWaves.height(px, pz, t, f) : 0.0;
                    int idx = ia * (RAD + 1) + ir;
                    PX[idx] = (float) (px - cp.x);
                    PY[idx] = (float) (r.y + 0.04 + wy + disp - cp.y);
                    PZ[idx] = (float) (pz - cp.z);
                    PA[idx] = (float) alpha;
                }
            }
            for (int ia = 0; ia < ANG; ia++) {
                for (int ir = 0; ir < RAD; ir++) {
                    int i00 = ia * (RAD + 1) + ir, i01 = i00 + 1, i10 = i00 + (RAD + 1), i11 = i10 + 1;
                    float mx = Math.max(Math.max(PA[i00], PA[i01]), Math.max(PA[i10], PA[i11]));
                    if (mx < 0.03f) continue;
                    OceanRenderer.vtx(bb, m, PX[i00], PY[i00], PZ[i00], uv(PX[i00], uo), uv(PZ[i00], uo), cr, cg, cb, (int) (PA[i00] * 255f));
                    OceanRenderer.vtx(bb, m, PX[i01], PY[i01], PZ[i01], uv(PX[i01], uo), uv(PZ[i01], uo), cr, cg, cb, (int) (PA[i01] * 255f));
                    OceanRenderer.vtx(bb, m, PX[i11], PY[i11], PZ[i11], uv(PX[i11], uo), uv(PZ[i11], uo), cr, cg, cb, (int) (PA[i11] * 255f));
                    OceanRenderer.vtx(bb, m, PX[i10], PY[i10], PZ[i10], uv(PX[i10], uo), uv(PZ[i10], uo), cr, cg, cb, (int) (PA[i10] * 255f));
                }
            }
        }
    }
}
