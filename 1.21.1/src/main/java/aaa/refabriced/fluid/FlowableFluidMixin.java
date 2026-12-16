package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.FluidSim;
import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.LavaFluid;
import net.minecraft.fluid.WaterFluid;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces vanilla water/lava spreading with the mass-conserving simulation (other fluids are untouched). */
@Mixin(FlowableFluid.class)
public abstract class FlowableFluidMixin {
    @Inject(method = "onScheduledTick", at = @At("HEAD"), cancellable = true)
    private void aaa$sim(World world, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (!PhysicsConfig.INSTANCE.fluidSimEnabled || !(world instanceof ServerWorld sw)) return;
        Object self = this;
        boolean lava = self instanceof LavaFluid;
        if (!lava && !(self instanceof WaterFluid)) return;
        FluidSim.tick(sw, pos, lava);
        ci.cancel();
    }
}
