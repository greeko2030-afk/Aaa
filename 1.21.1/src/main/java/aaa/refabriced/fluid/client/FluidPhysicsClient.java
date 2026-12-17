package aaa.refabriced.fluid.client;

import aaa.refabriced.fluid.PhysicsConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;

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
        WorldRenderEvents.AFTER_TRANSLUCENT.register(OceanRenderer::render);
        ClientTickEvents.END_WORLD_TICK.register(w -> {
            Ripples.tick(w);
            OceanRenderer.foam(w);
        });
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
