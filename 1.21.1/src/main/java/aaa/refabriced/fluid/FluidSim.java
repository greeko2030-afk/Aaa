package aaa.refabriced.fluid;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

/**
 * Mass-conserving water/lava simulation. Every fluid block holds 1..8 units.
 *  - gravity: fluid moves down into any free space first
 *  - spreading: neighbours level out (pass half of the difference); thin films stop (surface tension)
 *  - pressure: a full column pushes fluid up in a connected neighbour (U-tubes, communicating vessels)
 *  - lava is viscous: slower, 1 unit at a time
 *  - pools of 2+ adjacent source blocks (ocean, lakes) are infinite reservoirs, a lone bucket is finite
 *  - thin water films evaporate, thin lava films cool into basalt
 */
public final class FluidSim {
    private static final Direction[] H = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    private static long budgetTime = Long.MIN_VALUE;
    private static int used;
    private static long sprayTime = Long.MIN_VALUE;
    private static int sprayCount;

    private FluidSim() {}

    public static void tick(ServerWorld w, BlockPos pos, boolean lava) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        FlowableFluid f = lava ? Fluids.FLOWING_LAVA : Fluids.FLOWING_WATER;
        int rate = f.getTickRate(w);

        long now = w.getTime();
        if (now != budgetTime) { budgetTime = now; used = 0; }
        if (++used > cfg.simBudgetPerTick) { w.scheduleFluidTick(pos, f, rate); return; }

        // only simulate near players: unattended natural water stays exactly as generated
        double range = cfg.simRadiusChunks * 16.0;
        if (w.getClosestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, range, false) == null) return;

        int a = amount(w, pos, f);
        if (a <= 0) return;
        boolean reservoir = cfg.infiniteSources && isReservoir(w, pos, f);
        if (reservoir) a = 8;
        int start = a;
        Random rnd = w.random;
        boolean active = false;

        // 1) gravity
        BlockPos below = pos.down();
        int b = amount(w, below, f);
        if (b >= 0 && b < 8) {
            int t = Math.min(a, 8 - b);
            put(w, below, f, b + t);
            if (!reservoir) a -= t;
            active = true;
        }

        // 2) spreading (thin films stay put)
        int minSpread = lava ? cfg.lavaMinSpread : cfg.waterMinSpread;
        if (a >= minSpread) {
            Direction[] order = H.clone();
            for (int i = order.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                Direction tmp = order[i]; order[i] = order[j]; order[j] = tmp;
            }
            for (Direction d : order) {
                if (!reservoir && a < minSpread) break;
                BlockPos n = pos.offset(d);
                int na = amount(w, n, f);
                if (na < 0) continue;
                int diff = (reservoir ? 8 : a) - na;
                if (diff < 2) continue;
                int t = diff / 2;
                if (lava) {
                    if (rnd.nextFloat() < 0.5f) continue; // viscous: hesitates
                    t = 1;
                }
                put(w, n, f, na + t);
                if (!reservoir) a -= t;
                active = true;
            }
        }

        // 3) pressure: a full cell pushes up when a connected neighbour column stands higher
        if (a == 8 && !reservoir) {
            BlockPos up = pos.up();
            int ua = amount(w, up, f);
            if (ua >= 0 && ua < 8) {
                double hn = 0.0;
                for (Direction d : H) {
                    BlockPos n = pos.offset(d);
                    if (amount(w, n, f) > 0) hn = Math.max(hn, head(w, n, f));
                }
                if (hn > pos.getY() + 1 + 0.125) {
                    put(w, up, f, ua + 1);
                    a--;
                    active = true;
                }
            }
        }

        // write own cell
        if (!reservoir && a != start) {
            if (a <= 0) w.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
            else put(w, pos, f, a);
        }

        // 4) thin films: evaporate / cool (checked about once per second)
        if (!reservoir && a == 1 && amount(w, pos.up(), f) <= 0) {
            if (!lava && rnd.nextDouble() < cfg.evaporationChance) {
                w.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                return;
            }
            if (lava && rnd.nextDouble() < cfg.lavaCoolChance) {
                w.setBlockState(pos, Blocks.BASALT.getDefaultState(), Block.NOTIFY_ALL);
                return;
            }
            w.scheduleFluidTick(pos, f, 20);
            return;
        }
        if (active) w.scheduleFluidTick(pos, f, rate);
    }

    /** -1 = blocked, 0 = free (air / replaceable plant), 1..8 = this fluid. */
    private static int amount(ServerWorld w, BlockPos p, FlowableFluid f) {
        BlockState bs = w.getBlockState(p);
        if (bs.isAir()) return 0;
        FluidState fs = bs.getFluidState();
        if (bs.getBlock() instanceof FluidBlock) return fs.getFluid().matchesType(f) ? fs.getLevel() : -1;
        if (fs.isEmpty() && bs.isReplaceable()) return 0;
        return -1;
    }

    private static boolean isReservoir(ServerWorld w, BlockPos p, FlowableFluid f) {
        FluidState fs = w.getFluidState(p);
        if (!fs.isStill() || !fs.getFluid().matchesType(f)) return false;
        int n = 0;
        for (Direction d : H) {
            FluidState o = w.getFluidState(p.offset(d));
            if (o.isStill() && o.getFluid().matchesType(f)) n++;
        }
        return n >= 2;
    }

    /** Surface height of the fluid column that contains p. */
    private static double head(ServerWorld w, BlockPos p, FlowableFluid f) {
        BlockPos c = p;
        int ca = amount(w, c, f);
        for (int i = 0; i < 24 && ca == 8; i++) {
            int ua = amount(w, c.up(), f);
            if (ua <= 0) break;
            c = c.up();
            ca = ua;
        }
        return c.getY() + ca / 8.0;
    }

    /** Splash where water surges in: more units arriving = more spray (capped per tick to spare the network). */
    private static void spray(ServerWorld w, BlockPos p, int delta, int level) {
        long now = w.getTime();
        if (now != sprayTime) { sprayTime = now; sprayCount = 0; }
        if (++sprayCount > 24) return;
        int n = Math.min(14, delta * 3);
        w.spawnParticles(ParticleTypes.SPLASH, p.getX() + 0.5, p.getY() + Math.max(0.15, level / 8.0), p.getZ() + 0.5, n, 0.3, 0.05, 0.3, 0.2);
    }

    private static void put(ServerWorld w, BlockPos p, FlowableFluid f, int amount) {
        if (PhysicsConfig.INSTANCE.sprayEnabled && f == Fluids.FLOWING_WATER) {
            int old = amount(w, p, f);
            if (old >= 0 && amount - old >= 3) spray(w, p, amount - old, amount);
        }
        BlockState ns;
        if (amount <= 0) {
            ns = Blocks.AIR.getDefaultState();
        } else {
            boolean falling = amount(w, p.up(), f) > 0;
            ns = f.getFlowing(Math.min(8, amount), falling).getBlockState();
        }
        if (w.getBlockState(p) != ns) w.setBlockState(p, ns, Block.NOTIFY_ALL);
        if (amount > 0) w.scheduleFluidTick(p, f, f.getTickRate(w));
    }
}
