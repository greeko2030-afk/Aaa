package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import aaa.refabriced.fluid.WaterBodies;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.Arrays;

/**
 * Draws the ocean swell itself (a displaced translucent water mesh above the vanilla surface) and the ripples.
 * It is a normal world-render pass, not part of a shader pack, so it shows with any shader pack or none.
 * The grid is sampled from the loaded chunks every ~1.5 s; wave heights are recomputed every frame.
 */
public final class OceanRenderer {
    private static ClientWorld gridWorld;
    private static long gridTime = Long.MIN_VALUE;
    private static double gridCamX, gridCamZ;
    private static int n, step, gx0, gz0, gridRadius;
    private static double[] surf = new double[0];
    private static float[] fade = new float[0];
    private static float[] hv = new float[0];
    private static int[] comp = new int[0], queue = new int[0], dist = new int[0];
    private static boolean[] unl = new boolean[0], compLarge = new boolean[0];

    private OceanRenderer() {}

    // ------------------------------------------------------------------ frame
    public static void render(WorldRenderContext ctx) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        ClientWorld w = ctx.world();
        MatrixStack ms = ctx.matrixStack();
        if (w == null || ms == null) return;
        boolean doWaves = cfg.wavesEnabled && cfg.waveRender;
        boolean doRipples = cfg.ripplesEnabled && Ripples.hasAny();
        if (!doWaves && !doRipples && !cfg.foamSurfaceEnabled) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        Vec3d cp = ctx.camera().getPos();
        float td = mc.getRenderTickCounter().getTickDelta(false);
        double t = OceanWaves.time(w, td);
        Sprite sp = mc.getBlockRenderManager().getModels().getModelParticleSprite(Blocks.WATER.getDefaultState());
        int rgb = BiomeColors.getWaterColor(w, BlockPos.ofFloored(cp));
        float light = 0.35f + 0.65f * w.getSkyBrightness(td);
        Matrix4f m = ms.peek().getPositionMatrix();

        // pass 1: the mod's own wave mesh (block atlas water texture) - optional
        if (doWaves) {
            BufferBuilder bb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            drawWaves(bb, m, w, cp, t, sp, rgb, light, w.getSkyColor(cp, td));
            flush(bb, SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        }
        // pass 2: white water (rapids, banks, rocks) + ripple rings (foam texture)
        BufferBuilder fb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        FoamRenderer.draw(fb, m, w, cp, t, light);
        flush(fb, FOAM);
        // pass 3: ripple rings (plain white texture, only faint dark/light lines)
        if (doRipples) {
            BufferBuilder rb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            Ripples.draw(rb, m, w, cp, w.getTime() + td, t, light);
            flush(rb, WHITE);
        }
    }

    private static final Identifier WHITE = Identifier.of("aaa_fluid_physics", "textures/misc/white.png");
    private static final Identifier FOAM = Identifier.of("aaa_fluid_physics", "textures/misc/foam.png");

    private static void flush(BufferBuilder bb, Identifier texture) {
        BuiltBuffer built = bb.endNullable();
        if (built == null) return;
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        BufferRenderer.drawWithGlobalProgram(built);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    // ------------------------------------------------------------------ wave mesh
    private static void drawWaves(BufferBuilder bb, Matrix4f m, ClientWorld w, Vec3d cp, double t, Sprite sp, int rgb, float light, Vec3d skyCol) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        ensureGrid(w, cp);
        if (n < 2) return;
        if (hv.length != n * n) hv = new float[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                hv[k] = fade[k] > 0f ? (float) OceanWaves.height(gx0 + i * step, gz0 + j * step, t, fade[k]) : 0f;
            }
        }
        float u0 = sp.getMinU(), u1 = sp.getMaxU(), v0 = sp.getMinV(), v1 = sp.getMaxV();
        float dark = (float) cfg.waveDarken;
        float baseR = ((rgb >> 16) & 255) * light * dark, baseG = ((rgb >> 8) & 255) * light * dark, baseB = (rgb & 255) * light * dark;
        float skyR = (float) skyCol.x * 255f * light, skyG = (float) skyCol.y * 255f * light, skyB = (float) skyCol.z * 255f * light;
        float refl = (float) cfg.waveSkyReflect, alphaMax = (float) cfg.waveAlpha;
        double maxR2 = (double) gridRadius * gridRadius;
        float crest = (float) (cfg.waveAmplitude * 0.75);
        for (int j = 0; j < n - 1; j++) {
            for (int i = 0; i < n - 1; i++) {
                int k00 = j * n + i, k10 = k00 + 1, k01 = k00 + n, k11 = k01 + 1;
                double s = surf[k00];
                if (Double.isNaN(s) || surf[k10] != s || surf[k01] != s || surf[k11] != s) continue;
                float h00 = hv[k00], h10 = hv[k10], h01 = hv[k01], h11 = hv[k11];
                if (Math.max(Math.max(h00, h10), Math.max(h01, h11)) < 0.03f) continue; // flat: shader water is enough
                double wx = gx0 + i * step, wz = gz0 + j * step;
                double ddx = wx - cp.x, ddz = wz - cp.z;
                if (ddx * ddx + ddz * ddz > maxR2) continue;

                // slope shading (sun from one side), foam on the highest crests
                float dhx = (h10 + h11 - h00 - h01) / (2f * step);
                float dhz = (h01 + h11 - h00 - h10) / (2f * step);
                float shade = MathHelper.clamp(0.88f - dhx * 0.55f - dhz * 0.35f, 0.65f, 1.15f);
                float hmax = Math.max(Math.max(h00, h10), Math.max(h01, h11));
                float foam = MathHelper.clamp((hmax - crest) / Math.max(0.2f, crest * 0.5f), 0f, 0.45f);

                float y0 = (float) (s + 0.02 - cp.y);
                float x0 = (float) (wx - cp.x), x1 = x0 + step;
                float z0 = (float) (wz - cp.z), z1 = z0 + step;
                float[] c = new float[]{baseR, baseG, baseB, skyR, skyG, skyB, shade, foam, light, refl, alphaMax};
                waveVtx(bb, m, x0, y0 + h00, z0, u0, v0, h00, c);
                waveVtx(bb, m, x0, y0 + h01, z1, u0, v1, h01, c);
                waveVtx(bb, m, x1, y0 + h11, z1, u1, v1, h11, c);
                waveVtx(bb, m, x1, y0 + h10, z0, u1, v0, h10, c);
            }
        }
    }

    /**
     * One wave vertex: deep water colour blended with the sky colour at grazing angles (like a reflection), so
     * it blends into shader water. Alpha grows from 0 at the foot of a crest, so no hard patch edges.
     * c = {baseR, baseG, baseB, skyR, skyG, skyB, shade, foam, light, reflect, alphaMax}
     */
    private static void waveVtx(BufferBuilder bb, Matrix4f m, float x, float y, float z, float u, float v, float h, float[] c) {
        float dist = (float) Math.sqrt(x * x + y * y + z * z);
        float cosv = dist > 1.0e-3f ? MathHelper.clamp(-y / dist, 0f, 1f) : 1f;
        float fres = MathHelper.clamp((float) Math.pow(1f - cosv, 3.0) * c[9], 0f, 0.85f);
        float r = (c[0] * (1f - fres) + c[3] * fres) * c[6];
        float g = (c[1] * (1f - fres) + c[4] * fres) * c[6];
        float b = (c[2] * (1f - fres) + c[5] * fres) * c[6];
        float foam = c[7];
        r = r * (1f - foam) + 255f * foam * c[8];
        g = g * (1f - foam) + 255f * foam * c[8];
        b = b * (1f - foam) + 255f * foam * c[8];
        float e = MathHelper.clamp(h / 0.35f, 0f, 1f);
        e = e * e * (3f - 2f * e);
        vtx(bb, m, x, y, z, u, v, clamp255(r), clamp255(g), clamp255(b), clamp255(255f * c[10] * e));
    }

    static void vtx(BufferBuilder bb, Matrix4f m, float x, float y, float z, float u, float v, int r, int g, int b, int a) {
        bb.vertex(m, x, y, z).texture(u, v).color(r, g, b, a);
    }

    static int clamp255(float v) { return v < 0f ? 0 : Math.min(255, (int) v); }

    // ------------------------------------------------------------------ grid of water columns
    private static void ensureGrid(ClientWorld w, Vec3d cp) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        int newStep = Math.max(1, cfg.waveGridStep);
        int radius = Math.max(16, cfg.waveRenderRadius);
        long now = w.getTime();
        boolean stale = w != gridWorld || n == 0 || now < gridTime || now - gridTime >= 30
                || Math.abs(cp.x - gridCamX) > 8 || Math.abs(cp.z - gridCamZ) > 8
                || newStep != step || radius != gridRadius;
        if (!stale) return;
        gridWorld = w; gridTime = now; gridCamX = cp.x; gridCamZ = cp.z;
        step = newStep; gridRadius = radius;
        int half = radius / step;
        n = 2 * half + 1;
        gx0 = Math.floorDiv(MathHelper.floor(cp.x), step) * step - half * step;
        gz0 = Math.floorDiv(MathHelper.floor(cp.z), step) * step - half * step;
        int total = n * n;
        if (surf.length != total) {
            surf = new double[total]; fade = new float[total]; comp = new int[total]; queue = new int[total];
            dist = new int[total]; unl = new boolean[total]; compLarge = new boolean[total];
        }

        // 1) sample surface water of every node
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                int top = WaterBodies.surfaceY(w, gx0 + i * step, gz0 + j * step);
                unl[k] = top == WaterBodies.UNLOADED;
                surf[k] = top > WaterBodies.UNLOADED ? top + 8.0 / 9.0 : Double.NaN;
            }
        }

        // 2) connected bodies (same level, 4-neighbour); big = more than waveMinAreaBlocks, or runs off the grid
        Arrays.fill(comp, -1);
        int nc = 0;
        for (int k0 = 0; k0 < total; k0++) {
            if (Double.isNaN(surf[k0]) || comp[k0] >= 0) continue;
            int head = 0, tail = 0, count = 0;
            boolean touch = false;
            comp[k0] = nc; queue[tail++] = k0;
            while (head < tail) {
                int k = queue[head++];
                count++;
                int i = k % n, j = k / n;
                if (i == 0 || j == 0 || i == n - 1 || j == n - 1) touch = true;
                for (int d = 0; d < 4; d++) {
                    int ni = i + (d == 0 ? 1 : d == 1 ? -1 : 0), nj = j + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (ni < 0 || nj < 0 || ni >= n || nj >= n) continue;
                    int k2 = nj * n + ni;
                    if (unl[k2]) touch = true;
                    if (comp[k2] < 0 && surf[k2] == surf[k]) { comp[k2] = nc; queue[tail++] = k2; }
                }
            }
            compLarge[nc] = touch || (long) count * step * step > cfg.waveMinAreaBlocks;
            nc++;
        }

        // 3) distance to the nearest shore / small pool (in nodes) -> fade the waves out towards land
        final int INF = 1 << 20;
        for (int k = 0; k < total; k++) {
            boolean bigWater = !Double.isNaN(surf[k]) && compLarge[comp[k]];
            dist[k] = bigWater || unl[k] ? INF : 0;
        }
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                if (i > 0) dist[k] = Math.min(dist[k], dist[k - 1] + 1);
                if (j > 0) dist[k] = Math.min(dist[k], dist[k - n] + 1);
            }
        }
        for (int j = n - 1; j >= 0; j--) {
            for (int i = n - 1; i >= 0; i--) {
                int k = j * n + i;
                if (i < n - 1) dist[k] = Math.min(dist[k], dist[k + 1] + 1);
                if (j < n - 1) dist[k] = Math.min(dist[k], dist[k + n] + 1);
            }
        }
        float fadeBlocks = (float) Math.max(1.0, cfg.waveShoreFade);
        for (int k = 0; k < total; k++) {
            boolean bigWater = !Double.isNaN(surf[k]) && compLarge[comp[k]];
            if (!bigWater) { fade[k] = 0f; continue; }
            float x = MathHelper.clamp(Math.min(dist[k], 1 << 12) * (float) step / fadeBlocks, 0f, 1f);
            fade[k] = x * x * (3f - 2f * x);
        }
    }

    // ------------------------------------------------------------------ foam on high crests
    public static void foam(ClientWorld w) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        PlayerEntity p = mc.player;
        if (!cfg.foamEnabled || !cfg.wavesEnabled || !cfg.waveRender || p == null || w != gridWorld || n < 2) return;
        double t = OceanWaves.time(w, 0f);
        for (int c = 0; c < cfg.foamPerTick; c++) {
            double x = p.getX() + (w.random.nextDouble() * 2.0 - 1.0) * cfg.foamRadius;
            double z = p.getZ() + (w.random.nextDouble() * 2.0 - 1.0) * cfg.foamRadius;
            int i = Math.floorDiv(MathHelper.floor(x) - gx0, step), j = Math.floorDiv(MathHelper.floor(z) - gz0, step);
            if (i < 0 || j < 0 || i >= n || j >= n) continue;
            int k = j * n + i;
            if (Double.isNaN(surf[k]) || fade[k] < 0.5f) continue;
            double h = OceanWaves.height(x, z, t, fade[k]);
            if (h < cfg.waveAmplitude * 0.6) continue;
            w.addParticle(ParticleTypes.SPLASH, x, surf[k] + 0.05 + h, z, 0.0, 0.02, 0.0);
        }
    }
}
