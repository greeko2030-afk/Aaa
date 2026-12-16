package aaa.refabriced.fluid;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.world.ServerWorld;

public class FluidPhysicsMod implements ModInitializer {
    public static final String ID = "aaa_fluid_physics";

    @Override
    public void onInitialize() {
        PhysicsConfig.load();
        ServerLifecycleEvents.SERVER_STARTED.register(s -> StructuralCollapse.reload());
        ServerTickEvents.END_WORLD_TICK.register(FluidCurrents::tick);
        ServerTickEvents.END_WORLD_TICK.register(FluidDynamics::tick);
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (world instanceof ServerWorld sw) StructuralCollapse.onBlockBroken(sw, pos.toImmutable());
        });
    }
}
