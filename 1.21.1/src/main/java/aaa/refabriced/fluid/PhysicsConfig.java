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
    public int currentRadius = 24;
    /** 0..1: how fast an entity's speed blends towards the current each tick (smaller = smoother). */
    public double currentSmoothing = 0.12;

    // --- ocean waves (boats) ---
    public boolean wavesEnabled = true;
    /** Must equal OCEAN_WAVE_AMPLITUDE in the shader so boats follow the visible waves. */
    public double waveAmplitude = 0.8;
    /** Y of the still-water surface (sea level 63 -> 62.889), same as OCEAN_WAVE_SURFACE_Y in the shader. */
    public double waveSurfaceY = 62.889;
    /** How strongly the boat follows the wave height (vanilla water drag eats part of it). */
    public double waveBoatGain = 2.0;
    /** Boats slide down wave slopes. */
    public double waveDrift = 0.015;
    /** Only bob where the water is at least 3 blocks deep. */
    public boolean waveOnlyDeepWater = true;
    /** Boats tilt with the wave slope (client). Negative value flips the direction. */
    public boolean tiltEnabled = true;
    public double waveTiltScale = 1.0;
    /** White splash particles on wave crests (client). */
    public boolean foamEnabled = true;
    public int foamPerTick = 2;
    public int foamRadius = 20;
    /** Copy the bundled shader pack into shaderpacks/ and select it in Iris once. */
    public boolean installShader = true;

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
