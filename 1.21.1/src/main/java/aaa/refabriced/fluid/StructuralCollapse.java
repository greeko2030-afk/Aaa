package aaa.refabriced.fluid;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.*;

/** Gravity: when a block is mined, small pieces of terrain that lost all support fall down. */
public final class StructuralCollapse {
    private static Set<Block> blocks;
    private static List<TagKey<Block>> tags;

    private StructuralCollapse() {}

    public static void reload() {
        PhysicsConfig c = PhysicsConfig.INSTANCE;
        Set<Block> b = new HashSet<>();
        for (String s : c.collapsibleBlocks) {
            Identifier id = Identifier.tryParse(s);
            if (id != null && Registries.BLOCK.containsId(id)) b.add(Registries.BLOCK.get(id));
        }
        List<TagKey<Block>> t = new ArrayList<>();
        for (String s : c.collapsibleTags) {
            Identifier id = Identifier.tryParse(s);
            if (id != null) t.add(TagKey.of(RegistryKeys.BLOCK, id));
        }
        blocks = b;
        tags = t;
    }

    public static boolean collapsible(BlockState s) {
        if (blocks == null) reload();
        if (s.isAir() || s.hasBlockEntity()) return false;
        if (blocks.contains(s.getBlock())) return true;
        for (TagKey<Block> t : tags) if (s.isIn(t)) return true;
        return false;
    }

    public static void onBlockBroken(ServerWorld w, BlockPos broken) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        if (!cfg.collapseEnabled) return;
        Set<BlockPos> visitedAll = new HashSet<>();
        int budget = cfg.maxFallingPerEvent;

        for (Direction d : Direction.values()) {
            BlockPos start = broken.offset(d);
            if (visitedAll.contains(start) || !collapsible(w.getBlockState(start))) continue;

            List<BlockPos> comp = new ArrayList<>();
            Set<BlockPos> seen = new HashSet<>();
            ArrayDeque<BlockPos> q = new ArrayDeque<>();
            q.add(start);
            seen.add(start);
            boolean stable = false;

            while (!q.isEmpty()) {
                BlockPos p = q.poll();
                comp.add(p);
                if (comp.size() > cfg.maxComponent || isAnchored(w, p, seen)) { stable = true; break; }
                for (Direction n : Direction.values()) {
                    BlockPos np = p.offset(n);
                    if (!seen.contains(np) && collapsible(w.getBlockState(np))) {
                        seen.add(np);
                        q.add(np);
                    }
                }
            }
            visitedAll.addAll(seen);
            if (stable || comp.size() > budget) continue;

            comp.sort(Comparator.comparingInt(BlockPos::getY)); // lowest first
            for (BlockPos p : comp) {
                BlockState s = w.getBlockState(p);
                if (collapsible(s)) FallingBlockEntity.spawnFromBlock(w, p, s);
            }
            budget -= comp.size();
            if (budget <= 0) break;
        }
    }

    /** A block is supported if the world floor, or a solid non-collapsible block (stone-like terrain excluded), touches it. */
    private static boolean isAnchored(ServerWorld w, BlockPos p, Set<BlockPos> component) {
        if (p.getY() <= w.getBottomY()) return true;
        for (Direction n : Direction.values()) {
            BlockPos np = p.offset(n);
            if (component.contains(np)) continue;
            BlockState s = w.getBlockState(np);
            if (s.isAir() || !s.getFluidState().isEmpty() || collapsible(s)) continue;
            if (s.isOpaqueFullCube(w, np)) return true;
        }
        return false;
    }
}
