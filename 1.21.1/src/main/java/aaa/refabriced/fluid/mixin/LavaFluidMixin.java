package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.fluid.LavaFluid;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Thick, slow lava: longer update interval. */
@Mixin(LavaFluid.class)
public abstract class LavaFluidMixin {
    @Inject(method = "getTickRate", at = @At("RETURN"), cancellable = true, require = 0)
    private void aaa$rate(WorldView world, CallbackInfoReturnable<Integer> cir) {
        int base = cir.getReturnValueI();
        cir.setReturnValue(Math.max(1, (int) Math.round(base * PhysicsConfig.INSTANCE.lavaTickMultiplier)));
    }
}
