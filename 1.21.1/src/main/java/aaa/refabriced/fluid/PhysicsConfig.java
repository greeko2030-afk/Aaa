package aaa.refabriced.fluid;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** config/aaa_fluid_physics.json */
public class PhysicsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static PhysicsConfig INSTANCE = new PhysicsConfig();

    // --- momentum (fluids) ---
    public boolean currentsEnabled = true;
    /** Extra push from flowing water on top of vanilla (vanilla = 1.0 worth of push, this is added). */
    public double currentPush = 1.6;
    public int currentRadius = 32;

    // --- gravity (collapse) ---
    public boolean collapseEnabled = true;
    /** Connected collapsible blocks above this count are treated as 'attached to the world'. */
    public int maxComponent = 192;
    /** Max blocks turned into falling blocks by one break event. */
    public int maxFallingPerEvent = 160;

    // --- destruction (explosions) ---
    public boolean debrisEnabled = true;
    public int maxDebrisPerExplosion = 80;
    public double debrisSpeed = 0.9;

    public List<String> collapsibleTags = new ArrayList<>(List.of(
            "minecraft:base_stone_overworld", "minecraft:dirt", "minecraft:sand", "minecraft:terracotta"));
    public List<String> collapsibleBlocks = new ArrayList<>(List.of(
            "minecraft:gravel", "minecraft:clay", "minecraft:snow_block", "minecraft:sandstone",
            "minecraft:red_sandstone", "minecraft:tuff", "minecraft:deepslate"));

    public static void load() {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("aaa_fluid_physics.json");
        try {
            if (Files.exists(p)) {
                PhysicsConfig c = GSON.fromJson(Files.readString(p), PhysicsConfig.class);
                if (c != null) INSTANCE = c;
            } else {
                Files.writeString(p, GSON.toJson(INSTANCE));
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[AAA Fluid Physics] config error, using defaults: " + e);
        }
    }
}
