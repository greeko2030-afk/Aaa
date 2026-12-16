package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.fluid.WaterFluid;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Livelier water: shorter update interval. */
@Mixin(WaterFluid.class)
public abstract class WaterFluidMixin {
    @Inject(method = "getTickRate", at = @At("RETURN"), cancellable = true, require = 0)
    private void aaa$rate(WorldView world, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(Math.max(1, PhysicsConfig.INSTANCE.waterTickRate));
    }
}
