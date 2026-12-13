package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.OceanWaves;
import aaa.refabriced.fluid.PhysicsConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class FluidPhysicsClient implements ClientModInitializer {
    /** The shader pack is bundled inside this mod's jar (src/main/resources/AAA_Refabriced_Shader.zip). */
    private static final String SHADER_RES = "/AAA_Refabriced_Shader.zip";
    private static final String SHADER_NAME = "AAA_Refabriced_Shader.zip";

    @Override
    public void onInitializeClient() {
        installShader();
        ClientTickEvents.END_CLIENT_TICK.register(FluidPhysicsClient::foam);
    }

    // ---------- foam on wave crests ----------
    private static void foam(MinecraftClient mc) {
        PhysicsConfig cfg = PhysicsConfig.INSTANCE;
        ClientWorld w = mc.world;
        if (!cfg.foamEnabled || w == null || mc.player == null || mc.isPaused()) return;
        if (Math.abs(mc.player.getY() - cfg.waveSurfaceY) > 12.0) return;

        double t = OceanWaves.time(w, 0f);
        int baseY = MathHelper.floor(cfg.waveSurfaceY);
        for (int i = 0; i < cfg.foamPerTick; i++) {
            double x = mc.player.getX() + (w.random.nextDouble() * 2.0 - 1.0) * cfg.foamRadius;
            double z = mc.player.getZ() + (w.random.nextDouble() * 2.0 - 1.0) * cfg.foamRadius;
            BlockPos pos = new BlockPos(MathHelper.floor(x), baseY, MathHelper.floor(z));
            if (!w.getFluidState(pos).isIn(FluidTags.WATER) || !w.getFluidState(pos.up()).isEmpty()) continue;
            double h = OceanWaves.height(x, z, t);
            if (h < cfg.waveAmplitude * 0.5) continue; // crests only
            w.addParticle(ParticleTypes.SPLASH, x, cfg.waveSurfaceY + 0.1 + h * 0.4, z, 0.0, 0.02, 0.0);
        }
    }

    // ---------- bundled shader: copy to shaderpacks/ and select it in Iris (once per shader version) ----------
    private static void installShader() {
        if (!PhysicsConfig.INSTANCE.installShader) return;
        try (InputStream in = FluidPhysicsClient.class.getResourceAsStream(SHADER_RES)) {
            if (in == null) {
                System.out.println("[AAA Fluid Physics] no bundled shader found (" + SHADER_RES + "), skipping install");
                return;
            }
            byte[] data = in.readAllBytes();
            Path dir = FabricLoader.getInstance().getGameDir().resolve("shaderpacks");
            Files.createDirectories(dir);
            Path target = dir.resolve(SHADER_NAME);
            if (!Files.exists(target) || Files.size(target) != data.length) Files.write(target, data);

            Path cfgDir = FabricLoader.getInstance().getConfigDir();
            Path marker = cfgDir.resolve("aaa_fluid_physics_shader.marker");
            String stamp = Integer.toString(data.length);
            if (Files.exists(marker) && Files.readString(marker).trim().equals(stamp)) return;

            Path irisCfg = cfgDir.resolve("iris.properties");
            Properties p = new Properties();
            if (Files.exists(irisCfg)) {
                try (Reader r = Files.newBufferedReader(irisCfg)) { p.load(r); }
            }
            p.setProperty("shaderPack", SHADER_NAME);
            p.setProperty("enableShaders", "true");
            try (Writer wr = Files.newBufferedWriter(irisCfg)) { p.store(wr, "Iris Shaders Configuration"); }
            Files.writeString(marker, stamp);
        } catch (IOException e) {
            System.err.println("[AAA Fluid Physics] shader install failed: " + e);
        }
    }
}
