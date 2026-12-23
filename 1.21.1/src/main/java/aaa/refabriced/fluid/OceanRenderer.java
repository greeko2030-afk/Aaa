package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.PhysicsConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.world.BiomeColors;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/**
 * Draws the dynamic water surface (see SurfaceGrid) as a world-render pass of its own, so it works with any shader
 * pack: the pack keeps drawing the water, this adds the shape, the waves and the reflection on top.
 */
public final class OceanRenderer {
    /** Fine grid around the camera and coarse grid for the far ocean. */
    static final SurfaceGrid NEAR = new SurfaceGrid(1, 32);
    static final SurfaceGrid FAR = new SurfaceGrid(3, 112);

    private static final Identifier WHITE = Identifier.of("aaa_fluid_physics", "textures/misc/white.png");
    private static final Identifier FOAM = Identifier.of("aaa_fluid_physics", "textures/misc/foam.png");

    private OceanRenderer() {}

    public static void render(WorldRenderContext ctx) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        ClientWorld w = ctx.world();
        MatrixStack ms = ctx.matrixStack();
        if (w == null || ms == null) return;
        boolean doSurface = cfg.waveRender;
        boolean doFoam = cfg.foamSurfaceEnabled;
        boolean doRipples = cfg.ripplesEnabled && Ripples.hasAny();
        if (!doSurface && !doFoam && !doRipples) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        Vec3d cp = ctx.camera().getPos();
        float td = mc.getRenderTickCounter().getTickDelta(false);
        double t = (w.getTime() + td) / 20.0;
        float light = 0.35f + 0.65f * w.getSkyBrightness(td);
        Matrix4f m = ms.peek().getPositionMatrix();

        if (doSurface) {
            SurfaceGrid.Env env = environment(w, cp, td, light, cfg);
            int nearR = Math.max(8, cfg.surfaceNearRadius);
            NEAR.refresh(w, cp, nearR);
            FAR.refresh(w, cp, Math.max(nearR + 8, cfg.waveRenderRadius));
            NEAR.update(t, cp, env);
            FAR.update(t, cp, env);
            BufferBuilder bb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            FAR.draw(bb, m, cp, nearR - 1.0);
            NEAR.draw(bb, m, cp, 0.0);
            flush(bb, WHITE);
        }
        if (doFoam) {
            BufferBuilder fb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            FoamRenderer.draw(fb, m, w, cp, t, light);
            flush(fb, FOAM);
        }
        if (doRipples) {
            BufferBuilder rb = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
            Ripples.draw(rb, m, w, cp, w.getTime() + td, t, light);
            flush(rb, WHITE);
        }
    }

    /** Sun / moon direction, sky colours, deep water colour for this frame. */
    private static SurfaceGrid.Env environment(ClientWorld w, Vec3d cp, float td, float light, PhysicsConfig cfg) {
        SurfaceGrid.Env e = new SurfaceGrid.Env();
        float a = w.getSkyAngle(td) * 6.2831855f;
        float sdx = -(float) Math.sin(a), sdy = (float) Math.cos(a);
        boolean day = sdy >= 0f;
        e.lx = day ? sdx : -sdx;
        e.ly = day ? sdy : -sdy;
        e.lz = 0f;
        float rain = MathHelper.clamp(w.getRainGradient(td), 0f, 1f);
        e.rain = rain;
        float up = MathHelper.clamp(e.ly * 3f, 0f, 1f);
        e.sunI = up * (day ? 1f : 0.25f) * (1f - rain * 0.9f);
        // low sun is orange, high sun is white; the moon is pale
        e.sr = day ? 255f : 200f;
        e.sg = day ? 150f + 95f * up : 210f;
        e.sb = day ? 80f + 135f * up : 255f;

        Vec3d sky = w.getSkyColor(cp, td);
        e.zr = (float) sky.x * 255f; e.zg = (float) sky.y * 255f; e.zb = (float) sky.z * 255f;
        float[] fog = RenderSystem.getShaderFogColor();
        if (fog != null && fog.length >= 3) {
            e.hr = fog[0] * 255f; e.hg = fog[1] * 255f; e.hb = fog[2] * 255f;
        } else {
            e.hr = e.zr * 0.9f; e.hg = e.zg * 0.9f; e.hb = e.zb * 0.95f;
        }
        int rgb = BiomeColors.getWaterColor(w, BlockPos.ofFloored(cp));
        float dark = (float) cfg.waveDarken * light;
        e.dr = ((rgb >> 16) & 255) * dark; e.dg = ((rgb >> 8) & 255) * dark; e.db = (rgb & 255) * dark;
        e.refl = (float) cfg.reflection * (1f - rain * 0.3f);
        e.spec = (float) cfg.sunSpecular;
        e.a0 = (float) cfg.surfaceAlpha;
        e.waveAlpha = (float) cfg.waveAlpha;
        e.crest = (float) (cfg.waveAmplitude * 0.75);
        return e;
    }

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

    static void vtx(BufferBuilder bb, Matrix4f m, float x, float y, float z, float u, float v, int r, int g, int b, int a) {
        bb.vertex(m, x, y, z).texture(u, v).color(r, g, b, a);
    }

    static int clamp255(float v) { return v < 0f ? 0 : Math.min(255, (int) v); }
}
