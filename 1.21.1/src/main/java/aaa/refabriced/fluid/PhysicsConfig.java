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
    /** Lava current strength relative to water (lava is thick and slow). */
    public double currentLavaPush = 0.25;
    /** 0..1: how fast an entity's speed blends towards the current each tick (smaller = smoother). */
    public double currentSmoothing = 0.12;

    // --- mass-conserving fluid simulation (replaces vanilla water/lava spreading) ---
    public boolean fluidSimEnabled = true;
    /**
     * false (default, realistic): ALL water and lava is finite, mass is conserved - nothing can flood the world.
     * true: pools of 2+ adjacent source blocks are infinite like vanilla (can flood valleys/caves!).
     */
    public boolean infiniteSources = false;
    /** The simulation only runs for fluid within this many chunks of a player. */
    public int simRadiusChunks = 8;
    /** Water thinner than this stops spreading sideways (surface tension). Higher = smaller puddles. */
    public int waterMinSpread = 3;
    /** Lava is thicker, so it stops earlier. */
    public int lavaMinSpread = 4;
    /** Chance per second that a 1/8 film of water evaporates. */
    public double evaporationChance = 0.02;
    /** Chance per second that a 1/8 film of lava cools into basalt. */
    public double lavaCoolChance = 0.03;
    /** Spray and splash particles where water surges into a block (the lively edge of a flowing sheet). */
    public boolean sprayEnabled = true;
    /** Safety limit: fluid cells processed per game tick (the rest wait for the next tick). */
    public int simBudgetPerTick = 3000;

    // --- real-life fluid dynamics (buoyancy, drag, density, splashes, viscous lava) ---
    public boolean dynamicsEnabled = true;
    /** Extra quadratic drag in water: fast entities are slowed hard, slow ones barely. */
    public double waterDrag = 0.35;
    public double lavaDrag = 0.30;
    /** Extra constant drag per tick in lava (thick liquid). */
    public double lavaViscosity = 0.10;
    /** Heavy items (ores, ingots, stone, tools) sink; wood, wool, leaves float. */
    public boolean densityEnabled = true;
    /** Big splash particles when something enters water fast. */
    public boolean splashEnabled = true;
    /** Water update interval in ticks (vanilla 5). Lower = livelier water. */
    public int waterTickRate = 4;
    /** Lava update interval multiplier (vanilla 1.0). Higher = slower, thicker lava. */
    public double lavaTickMultiplier = 2.0;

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
