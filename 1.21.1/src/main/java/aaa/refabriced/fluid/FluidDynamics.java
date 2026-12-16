package aaa.refabriced.fluid;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Item;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.EmptyBlockView;

import java.util.HashSet;
import java.util.Set;

/**
 * Fluid dynamics for everything inside water or lava:
 *  - quadratic drag (a body hitting water at speed is stopped hard, a slow swimmer is barely affected)
 *  - viscous lava (thick, constant extra drag)
 *  - density: ores/ingots/stone/tools sink in water, wood/wool/leaves float
 */
public final class FluidDynamics {
    private static final TagKey<Item> INGOTS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "ingots"));
    private static final TagKey<Item> GEMS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "gems"));
    private static final TagKey<Item> NUGGETS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "nuggets"));
    private static final TagKey<Item> RAW = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "raw_materials"));

    private FluidDynamics() {}

    public static void tick(ServerWorld w) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.dynamicsEnabled) return;
        Set<Integer> done = new HashSet<>();
        for (ServerPlayerEntity player : w.getPlayers()) {
            var box = player.getBoundingBox().expand(cfg.currentRadius);
            for (Entity e : w.getOtherEntities(null, box, FluidDynamics::eligible)) {
                if (done.add(e.getId())) apply(e, cfg);
            }
        }
    }

    private static boolean eligible(Entity e) {
        if (e.isSpectator()) return false;
        if (e instanceof PlayerEntity p && p.getAbilities().flying) return false;
        return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof FallingBlockEntity;
    }

    private static void apply(Entity e, PhysicsConfig cfg) {
        double lavaH = e.getFluidHeight(FluidTags.LAVA);
        double waterH = e.getFluidHeight(FluidTags.WATER);
        boolean lava = lavaH > 0.0;
        double h = lava ? lavaH : waterH;
        if (h <= 0.0) return;

        double f = MathHelper.clamp(h / Math.max(0.25, e.getHeight()), 0.0, 1.0); // submerged fraction
        Vec3d v = e.getVelocity();
        double speed = v.length();

        double k = (lava ? cfg.lavaDrag : cfg.waterDrag) * speed * f;
        if (lava) k += cfg.lavaViscosity * f;
        k = MathHelper.clamp(k, 0.0, 0.7);
        v = v.multiply(1.0 - k);

        if (cfg.densityEnabled && !lava && e instanceof ItemEntity item) {
            double rho = density(item.getStack());
            if (rho > 1.0) {
                // cancel vanilla buoyancy and sink with terminal velocity
                double sink = 0.02 * Math.min(2.0, rho - 1.0) * f + 0.0006;
                v = new Vec3d(v.x, Math.max(v.y - sink, -0.10), v.z);
            }
        }
        e.setVelocity(v);
        e.velocityModified = true;
    }

    /** Density relative to water (1.0). */
    static double density(ItemStack s) {
        if (s.isIn(ItemTags.LOGS) || s.isIn(ItemTags.PLANKS) || s.isIn(ItemTags.WOOL)
                || s.isIn(ItemTags.LEAVES) || s.isIn(ItemTags.SAPLINGS) || s.isIn(ItemTags.BOATS)) return 0.6;
        if (s.isIn(INGOTS) || s.isIn(GEMS) || s.isIn(NUGGETS) || s.isIn(RAW)) return 3.0;
        Item item = s.getItem();
        if (item instanceof BlockItem bi) {
            Block b = bi.getBlock();
            float hardness = b.getDefaultState().getHardness(EmptyBlockView.INSTANCE, BlockPos.ORIGIN);
            return hardness >= 0.8f ? 2.4 : 0.9; // stone, ores, bricks sink; dirt-soft blocks drift
        }
        if (s.isDamageable()) return 2.2;        // tools, weapons, armour (metal)
        return 0.8;                              // food, sticks, paper ... float
    }
}
