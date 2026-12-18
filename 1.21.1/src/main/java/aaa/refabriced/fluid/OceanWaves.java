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

    /** Sum of three travelling waves, about -0.92 .. 0.92. */
    public static double raw(double x, double z, double t) {
        double c = clock(t);
        return 0.50 * Math.sin(TAU / 38.0 * (D1[0] * x + D1[1] * z) - TAU / 15.0 * c)
             + 0.28 * Math.sin(TAU / 23.0 * (D2[0] * x + D2[1] * z) - TAU / 10.0 * c + 1.3)
             + 0.14 * Math.sin(TAU / 13.0 * (D3[0] * x + D3[1] * z) - TAU /  6.5 * c + 2.1);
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
