package aaa.refabriced.fluid.mixin;

import aaa.refabriced.fluid.PhysicsConfig;
import net.minecraft.block.BlockState;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Destruction: blocks destroyed by an explosion are thrown outwards as falling debris. */
@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow @Final private World world;
    @Shadow @Final private double x;
    @Shadow @Final private double y;
    @Shadow @Final private double z;

    @Shadow public abstract List<BlockPos> getAffectedBlocks();

    @Inject(method = "affectWorld", at = @At("HEAD"))
    private void aaa$throwDebris(boolean particles, CallbackInfo ci) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.debrisEnabled || !(world instanceof ServerWorld sw)) return;

        List<BlockPos> list = new ArrayList<>(getAffectedBlocks());
        Collections.shuffle(list, new java.util.Random(sw.getTime() ^ (long) (x * 31 + z * 17)));
        int budget = cfg.maxDebrisPerExplosion;
        Vec3d center = new Vec3d(x, y, z);

        for (BlockPos pos : list) {
            if (budget <= 0) break;
            BlockState state = sw.getBlockState(pos);
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) continue;
            if (state.getHardness(sw, pos) < 0) continue;
            if (!state.isOpaqueFullCube(sw, pos)) continue;

            Vec3d dir = Vec3d.ofCenter(pos).subtract(center);
            double dist = Math.max(0.5, dir.length());
            Vec3d v = dir.normalize().multiply(cfg.debrisSpeed / (1.0 + dist * 0.08))
                    .add((sw.random.nextDouble() - 0.5) * 0.2, 0.25 + sw.random.nextDouble() * 0.25, (sw.random.nextDouble() - 0.5) * 0.2);

            FallingBlockEntity debris = FallingBlockEntity.spawnFromBlock(sw, pos, state);
            debris.setVelocity(v);
            debris.setDestroyedOnLanding();
            debris.setHurtEntities(2.0f, 40);
            budget--;
        }
    }
}
