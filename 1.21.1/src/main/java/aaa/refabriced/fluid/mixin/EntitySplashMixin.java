package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Big splash when something enters water fast; size follows speed and body size. */
@Mixin(Entity.class)
public abstract class EntitySplashMixin {
    @Inject(method = "onSwimmingStart", at = @At("TAIL"), require = 0)
    private void aaa$splash(CallbackInfo ci) {
        if (!PhysicsConfig.INSTANCE.splashEnabled) return;
        Entity e = (Entity) (Object) this;
        if (!(e.getWorld() instanceof ServerWorld sw)) return;
        Vec3d v = e.getVelocity();
        double speed = v.length();
        if (speed < 0.25) return;
        double mass = Math.max(0.2, e.getWidth() * e.getWidth() * e.getHeight());
        int count = MathHelper.clamp((int) (speed * 60.0 * Math.sqrt(mass)), 4, 160);
        double y = e.getY() + e.getHeight() * 0.5;
        sw.spawnParticles(ParticleTypes.SPLASH, e.getX(), y, e.getZ(), count, e.getWidth() * 0.6, 0.1, e.getWidth() * 0.6, 0.25);
        sw.spawnParticles(ParticleTypes.BUBBLE, e.getX(), y - 0.3, e.getZ(), count / 2, e.getWidth() * 0.4, 0.2, e.getWidth() * 0.4, 0.1);
    }
}
