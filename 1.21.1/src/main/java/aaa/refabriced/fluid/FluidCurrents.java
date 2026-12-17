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

/** Momentum: flowing water (fast) and lava (slow, thick) carry entities; speed is blended smoothly every tick. */
public final class FluidCurrents {
    private FluidCurrents() {}

    public static void tick(ServerWorld w) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.currentsEnabled) return;
        Set<Integer> done = new HashSet<>();
        for (ServerPlayerEntity player : w.getPlayers()) {
            var box = player.getBoundingBox().expand(cfg.currentRadius);
            for (Entity e : w.getOtherEntities(null, box, FluidCurrents::eligible)) {
                if (!done.add(e.getId())) continue;
                BlockPos pos = e.getBlockPos();
                FluidState fs = w.getFluidState(pos);
                boolean water = fs.isIn(FluidTags.WATER);
                boolean lava = fs.isIn(FluidTags.LAVA);
                if ((!water && !lava) || fs.isStill()) continue;
                Vec3d flow = fs.getVelocity(w, pos);
                double horiz = Math.sqrt(flow.x * flow.x + flow.z * flow.z);
                if (horiz < 1.0e-4) continue;
                // open water has no current: only near a shore
                if (cfg.currentShoreOnly && !nearShore(w, pos, Math.max(1, cfg.currentShoreRange))) continue;

                double speed = 0.045 * cfg.currentPush * (lava ? cfg.currentLavaPush : 1.0);
                double tx = flow.x / horiz * speed, tz = flow.z / horiz * speed;
                double s = Math.max(0.0, Math.min(1.0, cfg.currentSmoothing)) * (lava ? 0.5 : 1.0);

                Vec3d v = e.getVelocity();
                e.setVelocity(v.x + (tx - v.x) * s, v.y, v.z + (tz - v.z) * s);
                e.velocityModified = true;
            }
        }
    }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** Land (or an air gap) within `range` blocks horizontally. */
    private static boolean nearShore(ServerWorld w, BlockPos pos, int range) {
        for (int[] d : DIRS) {
            for (int r = 1; r <= range; r++) {
                BlockPos p = pos.add(d[0] * r, 0, d[1] * r);
                if (w.getFluidState(p).isIn(FluidTags.WATER) || w.getFluidState(p.down()).isIn(FluidTags.WATER)) continue;
                return true;
            }
        }
        return false;
    }

    private static boolean eligible(Entity e) {
        if (e.isSpectator() || !(e.isTouchingWater() || e.isInLava())) return false;
        if (e instanceof PlayerEntity p && p.getAbilities().flying) return false;
        return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof FallingBlockEntity;
    }
}
