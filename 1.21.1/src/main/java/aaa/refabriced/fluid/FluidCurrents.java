package aaa.refabriced.fluid;

import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Set;

/** Momentum: flowing water pushes living entities, items and falling blocks much more convincingly. */
public final class FluidCurrents {
    private FluidCurrents() {}

    public static void tick(ServerWorld w) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.currentsEnabled || w.getTime() % 2 != 0) return;
        Set<Integer> done = new HashSet<>();
        for (ServerPlayerEntity player : w.getPlayers()) {
            var box = player.getBoundingBox().expand(cfg.currentRadius);
            for (Entity e : w.getOtherEntities(null, box, FluidCurrents::eligible)) {
                if (!done.add(e.getId())) continue;
                BlockPos pos = e.getBlockPos();
                FluidState fs = w.getFluidState(pos);
                if (!fs.isIn(FluidTags.WATER) || fs.isStill()) continue;
                Vec3d flow = fs.getVelocity(w, pos);
                if (flow.lengthSquared() < 1.0e-6) continue;
                double scale = cfg.currentPush * 0.014 * 2; // runs every 2nd tick
                e.addVelocity(flow.x * scale, flow.y * scale, flow.z * scale);
                e.velocityModified = true;
            }
        }
    }

    private static boolean eligible(Entity e) {
        if (e.isSpectator() || !e.isTouchingWater()) return false;
        if (e instanceof PlayerEntity p && p.getAbilities().flying) return false;
        return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof FallingBlockEntity;
    }
}
