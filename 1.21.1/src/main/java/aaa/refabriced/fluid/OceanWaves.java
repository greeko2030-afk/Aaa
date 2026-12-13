package aaa.refabriced.fluid;

import net.minecraft.entity.Entity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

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

    public static double height(double x, double z, double t) {
        double h = 0.55 * Math.sin(TAU / 28.0 * (D1[0] * x + D1[1] * z) - TAU / 12.0 * t)
                 + 0.30 * Math.sin(TAU / 17.0 * (D2[0] * x + D2[1] * z) - TAU /  8.0 * t + 1.3)
                 + 0.15 * Math.sin(TAU / 10.0 * (D3[0] * x + D3[1] * z) - TAU /  6.0 * t + 2.1);
        return h * PhysicsConfig.INSTANCE.waveAmplitude;
    }

    public static double time(World w, float tickDelta) {
        return ((w.getTimeOfDay() % 24000L) + tickDelta) / 20.0;
    }

    public static boolean applies(Entity e) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.wavesEnabled || !e.isTouchingWater()) return false;
        if (Math.abs(e.getY() - cfg.waveSurfaceY) > 2.5) return false;
        if (cfg.waveOnlyDeepWater) {
            World w = e.getWorld();
            BlockPos below = BlockPos.ofFloored(e.getX(), e.getY() - 2.0, e.getZ());
            if (!w.getFluidState(below).isIn(FluidTags.WATER) || !w.getFluidState(below.down()).isIn(FluidTags.WATER)) return false;
        }
        return true;
    }
              }
