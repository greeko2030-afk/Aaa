package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.BoatEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BoatEntityRenderer.class)
public abstract class BoatRendererMixin {
    @Inject(
        method = "render(Lnet/minecraft/entity/vehicle/BoatEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;multiply(Lorg/joml/Quaternionf;)V", ordinal = 0, shift = At.Shift.AFTER))
    private void aaa$tilt(BoatEntity boat, float yaw, float tickDelta, MatrixStack matrices,
                          VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.tiltEnabled || !boat.isTouchingWater()) return;

        double t = OceanWaves.time(boat.getWorld(), tickDelta);
        double x = MathHelper.lerp(tickDelta, boat.prevX, boat.getX());
        double z = MathHelper.lerp(tickDelta, boat.prevZ, boat.getZ());
        double f = OceanWaves.physicsFactor(boat.getWorld(), x, z);
        if (f <= 0.0) return;
        double gx = (OceanWaves.height(x + 1, z, t, f) - OceanWaves.height(x - 1, z, t, f)) / 2.0;
        double gz = (OceanWaves.height(x, z + 1, t, f) - OceanWaves.height(x, z - 1, t, f)) / 2.0;

        double r = Math.toRadians(yaw);
        double sin = Math.sin(r), cos = Math.cos(r);
        double slopeZ = gx * sin - gz * cos;
        double slopeX = -gx * cos - gz * sin;

        float limit = 0.35f;
        float pitch = (float) MathHelper.clamp(Math.atan(slopeZ) * cfg.waveTiltScale, -limit, limit);
        float roll = (float) MathHelper.clamp(Math.atan(slopeX) * cfg.waveTiltScale, -limit, limit);
        matrices.multiply(RotationAxis.POSITIVE_X.rotation(-pitch));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotation(roll));
    }
          }
