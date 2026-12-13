package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BoatEntity.class)
public abstract class BoatMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void aaa$rideWaves(CallbackInfo ci) {
        BoatEntity boat = (BoatEntity) (Object) this;
        if (!OceanWaves.applies(boat)) return;
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;

        World w = boat.getWorld();
        double now = OceanWaves.time(w, 0f);
        double prev = now - 1.0 / 20.0;
        double x = boat.getX(), z = boat.getZ();

        double dh = OceanWaves.height(x, z, now) - OceanWaves.height(x, z, prev);
        double gx = OceanWaves.height(x + 0.5, z, now) - OceanWaves.height(x - 0.5, z, now);
        double gz = OceanWaves.height(x, z + 0.5, now) - OceanWaves.height(x, z - 0.5, now);

        Vec3d v = boat.getVelocity();
        boat.setVelocity(v.x - gx * cfg.waveDrift, v.y + dh * cfg.waveBoatGain, v.z - gz * cfg.waveDrift);
    }
}
