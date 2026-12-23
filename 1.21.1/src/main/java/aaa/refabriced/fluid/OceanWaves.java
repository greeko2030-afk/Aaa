package aaa.refabriced.fluid;

import net.minecraft.world.World;

/**
 * The wave field. One deterministic function of (x, z, world time), so the server (boats), the client
 * (boats, rendering, ripples) always agree without any networking.
 * Heights are crest-only: troughs stay at the flat vanilla water level (vanilla water cannot be pushed down
 * by a mod), crests rise above it.
 */
public final class OceanWaves {
    private static final double TAU = Math.PI * 2.0;
    private static final double[] D1 = norm(1.00, 0.35);
    private static final double[] D2 = norm(-0.45, 1.00);
    private static final double[] D3 = norm(0.80, 0.80);

    private OceanWaves() {}

    private static double[] norm(double x, double z) {
        double l = Math.sqrt(x * x + z * z);
        return new double[]{x / l, z / l};
    }

    public static double time(World w, float tickDelta) {
        return (w.getTime() + tickDelta) / 20.0;
    }

    /** Warped clock: the wave speed drifts slowly (about 0.4x .. 1.6x), so the sea is not a metronome. */
    public static double clock(double t) {
        double k = Math.max(0.0, Math.min(1.0, PhysicsConfig.INSTANCE.waveSpeedVariation));
        if (k <= 0.0) return t;
        double a = 0.40 * k, b = 0.22 * k, p1 = 47.0, p2 = 19.0;
        return t + a * p1 / TAU * (1.0 - Math.cos(TAU * t / p1))
                 + b * p2 / TAU * (Math.cos(1.7) - Math.cos(TAU * t / p2 + 1.7));
    }

    // ---- irregular sea: 6 waves with unrelated wavelengths, directions that slowly drift, domain warping and
    // ---- patches of rougher / calmer water, so the same pattern never comes back.
    private static final double[] LAM = {43.0, 27.5, 17.3, 11.1, 7.3, 4.6};
    private static final double[] AMP = {0.46, 0.30, 0.20, 0.13, 0.08, 0.05};
    private static final double[] ANG = {0.35, 1.90, -0.80, 2.70, -1.90, 0.90};
    private static final double[] PHS = {0.0, 1.3, 2.9, 4.1, 5.2, 0.7};

    private static int ihash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1103515245;
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }

    private static double lat(int x, int y, int z) {
        return (ihash(x, y, z) & 0xffff) / 32767.5 - 1.0;
    }

    /** Smooth 3D value noise, -1 .. 1. */
    public static double vnoise(double x, double y, double z) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        double fx = x - xi, fy = y - yi, fz = z - zi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy); fz = fz * fz * (3 - 2 * fz);
        double x00 = lat(xi, yi, zi) * (1 - fx) + lat(xi + 1, yi, zi) * fx;
        double x10 = lat(xi, yi + 1, zi) * (1 - fx) + lat(xi + 1, yi + 1, zi) * fx;
        double x01 = lat(xi, yi, zi + 1) * (1 - fx) + lat(xi + 1, yi, zi + 1) * fx;
        double x11 = lat(xi, yi + 1, zi + 1) * (1 - fx) + lat(xi + 1, yi + 1, zi + 1) * fx;
        double y0 = x00 * (1 - fy) + x10 * fy, y1 = x01 * (1 - fy) + x11 * fy;
        return y0 * (1 - fz) + y1 * fz;
    }

    /** Irregular wave field, about -0.9 .. 0.9. */
    public static double raw(double x, double z, double t) {
        double c = clock(t);
        double wx = x + 4.0 * vnoise(x * 0.031, 1.7, z * 0.027 + t * 0.04);
        double wz = z + 4.0 * vnoise(x * 0.029 + 17.3, 5.1, z * 0.033 + t * 0.04 + 9.0);
        double sum = 0.0;
        for (int i = 0; i < LAM.length; i++) {
            double ang = ANG[i] + 0.35 * Math.sin(t * 0.013 * (i + 1) + i);
            double k = TAU / LAM[i];
            double om = Math.sqrt(2.0 * k);           // deep-water dispersion (slow, in blocks)
            sum += AMP[i] * Math.sin(k * (Math.cos(ang) * wx + Math.sin(ang) * wz) - om * c + PHS[i]);
        }
        double patch = 0.65 + 0.55 * vnoise(x * 0.012 + 3.1, 8.7, z * 0.012 + t * 0.03); // rough / calm patches
        return sum / 1.1 * Math.max(0.15, patch);
    }

    /** Small natural undulation of ANY water surface, 0 .. surfaceAmplitude (a pool is never perfectly flat). */
    public static double gentle(double x, double z, double t) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (cfg.surfaceAmplitude <= 0.0) return 0.0;
        double c = clock(t);
        double m = 0.40 * Math.sin(TAU / 5.3 * (0.8 * x + 0.6 * z) - 1.9 * c + 0.4)
                 + 0.30 * Math.sin(TAU / 3.1 * (-0.5 * x + 0.87 * z) - 2.4 * c + 2.2)
                 + 0.20 * Math.sin(TAU / 7.9 * (0.95 * x - 0.3 * z) - 1.4 * c + 4.0)
                 + 0.10 * Math.sin(TAU / 2.3 * (0.2 * x + 0.98 * z) - 2.9 * c + 1.1);
        double env = 0.75 + 0.45 * vnoise(x * 0.05, 2.3, z * 0.05 + t * 0.07);
        return cfg.surfaceAmplitude * (0.5 + 0.5 * m * env);
    }

    /** Surface deformation by a flow: ridges travelling along the flow direction. strength 0..1. */
    public static double flow(double x, double z, double t, double fx, double fz, double strength) {
        double len = Math.sqrt(fx * fx + fz * fz);
        if (len < 1.0e-3 || strength <= 0.01) return 0.0;
        double dx = fx / len, dz = fz / len;
        double ph = TAU * ((x * dx + z * dz) / 1.4 - t * 1.6);
        return PhysicsConfig.INSTANCE.flowDeform * 0.07 * strength
                * (0.5 + 0.5 * Math.sin(ph) + 0.25 * Math.sin(2.3 * ph + 1.0));
    }

    /** Height above flat water level at (x, z). factor = WaterBodies.waveFactor (0 = calm). */
    public static double height(double x, double z, double t, double factor) {
        if (factor <= 0.0) return 0.0;
        double swell = 1.0 + 0.25 * Math.sin(TAU * t / 61.0 + 0.8);
        double v = raw(x, z, t) * PhysicsConfig.INSTANCE.waveAmplitude * swell * factor;
        double e = 0.15; // soft crest-only clamp
        return 0.5 * (v + Math.sqrt(v * v + e * e)) - 0.5 * e;
    }

    public static double factor(World w, double x, double z) {
        if (!PhysicsConfig.INSTANCE.wavesEnabled) return 0.0;
        return WaterBodies.waveFactor(w, x, z);
    }

    /** Factor used for boats: smaller when the mod's own wave mesh is off (shader waves are not these waves). */
    public static double physicsFactor(World w, double x, double z) {
        PhysicsConfig c = PhysicsConfig.INSTANCE;
        return factor(w, x, z) * (c.waveRender ? 1.0 : Math.max(0.0, c.boatWaveScale));
    }

    /** Factor for things drawn on the wave mesh (0 when the mesh is off). */
    public static double visualFactor(World w, double x, double z) {
        return PhysicsConfig.INSTANCE.waveRender ? factor(w, x, z) : 0.0;
    }
}
