package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import aaa.refabriced.fluid.WaterBodies;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Boats:
 *  - the wave height is added as a position offset AFTER vanilla's tick and removed BEFORE it, so vanilla
 *    physics always works in "flat water" and the boat is never thrown into the air / snapped down;
 *  - buoyancy fix: vanilla boats have no buoyancy in flowing water (they slowly sink). A spring pulls the boat to
 *    the water surface in any water.
 * Only runs where this side moves the boat (the rider's client, or the server for unridden boats);
 * everybody else receives the finished position.
 */
@Mixin(BoatEntity.class)
public abstract class BoatMixin {
    @Unique private double aaa$offset;

    @Inject(method = "tick", at = @At("HEAD"))
    private void aaa$removeOffset(CallbackInfo ci) {
        BoatEntity boat = (BoatEntity) (Object) this;
        if (aaa$offset != 0.0) {
            if (boat.isLogicalSideForUpdatingMovement()) {
                boat.setPosition(boat.getX(), boat.getY() - aaa$offset, boat.getZ());
            }
            aaa$offset = 0.0;
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void aaa$floatOnWaves(CallbackInfo ci) {
        BoatEntity boat = (BoatEntity) (Object) this;
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (boat.isRemoved() || !boat.isLogicalSideForUpdatingMovement()) return;
        World w = boat.getWorld();
        double x = boat.getX(), z = boat.getZ();

        // 1) buoyancy in any water (fixes sinking)
        if (cfg.boatBuoyancy && boat.isTouchingWater()) {
            double surface = WaterBodies.waterSurface(w, x, boat.getY() + boat.getHeight() * 0.5, z);
            if (!Double.isNaN(surface)) {
                double dy = (surface - 0.37) - boat.getY(); // vanilla's own floating depth is 0.37 below the surface
                if (Math.abs(dy) < 3.0) {
                    Vec3d v = boat.getVelocity();
                    double target = MathHelper.clamp(dy * 0.30, -0.20, 0.20);
                    boat.setVelocity(v.x, v.y + (target - v.y) * 0.5, v.z);
                    boat.fallDistance = 0.0f;
                }
            }
        }

        // 2) ocean wave: slide down the slope + position offset (only on big open water)
        if (!cfg.wavesEnabled) return;
        double f = OceanWaves.physicsFactor(w, x, z);
        if (f <= 0.0) return;
        double t = OceanWaves.time(w, 0f);
        double h = OceanWaves.height(x, z, t, f);
        double gx = OceanWaves.height(x + 0.5, z, t, f) - OceanWaves.height(x - 0.5, z, t, f);
        double gz = OceanWaves.height(x, z + 0.5, t, f) - OceanWaves.height(x, z - 0.5, t, f);
        Vec3d v = boat.getVelocity();
        boat.setVelocity(v.x - gx * cfg.waveDrift, v.y, v.z - gz * cfg.waveDrift);
        if (h != 0.0) {
            boat.setPosition(x, boat.getY() + h, z);
            aaa$offset = h;
            boat.fallDistance = 0.0f;
        }
    }
}
