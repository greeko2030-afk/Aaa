package aaa.refabriced.fluid;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** config/aaa_fluid_physics.json */
public class PhysicsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static PhysicsConfig INSTANCE = new PhysicsConfig();

    /** Old configs without this key are backed up (.old) and replaced by the new defaults. */
    public int configVersion = 5;

    // --- momentum (fluids) ---
    public boolean currentsEnabled = true;
    public double currentPush = 1.6;
    public int currentRadius = 24;
    public double currentLavaPush = 0.25;
    public double currentSmoothing = 0.12;
    /** Currents only push things near a shore (open water / deep ocean has no current). */
    public boolean currentShoreOnly = true;
    /** "Near a shore" = land or air within this many blocks horizontally. */
    public int currentShoreRange = 6;

    // --- mass-conserving fluid simulation (replaces vanilla water/lava spreading) ---
    public boolean fluidSimEnabled = true;
    public boolean infiniteSources = false;
    /** Big water bodies (see waveMinAreaBlocks) never drain: the ocean stays full like vanilla. */
    public boolean largeBodiesInfinite = true;
    public int simRadiusChunks = 8;
    public int waterMinSpread = 3;
    public int lavaMinSpread = 4;
    public double evaporationChance = 0.02;
    public double lavaCoolChance = 0.03;
    public boolean sprayEnabled = true;
    public int simBudgetPerTick = 3000;

    // --- real-life fluid dynamics ---
    public boolean dynamicsEnabled = true;
    public double waterDrag = 0.35;
    public double lavaDrag = 0.30;
    public double lavaViscosity = 0.10;
    public boolean densityEnabled = true;
    public boolean splashEnabled = true;
    /** Water update interval in ticks (vanilla 5). 2 = smoother, livelier flow. */
    public int waterTickRate = 2;
    public double lavaTickMultiplier = 2.0;

    // --- ocean waves (drawn by the mod itself, so they show with ANY shader pack) ---
    public boolean wavesEnabled = true;
    /** Draw the mod's own wave mesh (client): crests rise out of the water, blended with sky reflection. */
    public boolean waveRender = true;
    /** Crest height in blocks (vanilla-flat sea level is the base). 1.5 = big ocean swell. */
    public double waveAmplitude = 1.5;
    /**
     * A still water body only gets waves when it is bigger than this many surface blocks.
     * 144 = 12x12: a pit of 12x12 or less stays calm, 13x13 and up gets waves.
     */
    public int waveMinAreaBlocks = 144;
    /** Waves fade out towards the shore over this many blocks. */
    public double waveShoreFade = 10.0;
    /** 0 = constant wave speed, 1 = speed drifts between about 0.4x and 1.6x now and then. */
    public double waveSpeedVariation = 1.0;
    /** Wave colour: 1 = vanilla biome water, lower = darker (closer to most shader packs' deep water). */
    public double waveDarken = 0.55;
    /** Opacity of the wave crests (0..1). */
    public double waveAlpha = 0.9;
    /** How much sky colour shows on the waves at grazing angles (0 = none). */
    public double waveSkyReflect = 1.0;
    /** Natural undulation of every water surface, in blocks (0 = flat like vanilla). */
    public double surfaceAmplitude = 0.05;
    /** Base opacity of the reflective surface layer (the shader water stays visible under it). */
    public double surfaceAlpha = 0.16;
    /** Reflection of sky / horizon (0 = none). */
    public double reflection = 1.0;
    /** Sun / moon glitter on the surface (0 = none). */
    public double sunSpecular = 1.0;
    /** Surface deformation along flowing water (0 = none). */
    public double flowDeform = 1.0;
    /** Detailed surface around you (blocks), sampled every block. */
    public int surfaceNearRadius = 32;
    public int waveRenderRadius = 112;
    public int waveGridStep = 3;
    /** Boats slide down wave slopes. */
    public double waveDrift = 0.015;
    public boolean tiltEnabled = true;
    public double waveTiltScale = 1.0;
    /** Boat wave size when waveRender is off (shader waves are not the mod's waves). */
    public double boatWaveScale = 0.3;
    /** Crest splash particles (needs waveRender). */
    public boolean foamEnabled = false;
    // bubbles and splashes (particles)
    public boolean bubblesEnabled = true;
    public int bubbleFlowPerTick = 3;
    // white water drawn on top of any shader water: rapids, waterfall bases, banks and rocks
    public boolean foamSurfaceEnabled = false;
    public int foamSurfaceRadius = 36;
    public double foamSurfaceStrength = 1.0;
    public int foamPerTick = 2;
    public int foamRadius = 20;
    /** Fixes boats sinking (flowing water has no buoyancy in vanilla). */
    public boolean boatBuoyancy = true;

    // --- ripples ---
    /** Expanding rings when a boat, player, mob or item moves in / falls into water (client). */
    public boolean ripplesEnabled = false;
    public int rippleMax = 20;

    /** Only needed if you ship your own wave shader. The mod draws waves itself now. */
    public boolean installShader = false;

    // --- gravity (collapse) ---
    public boolean collapseEnabled = true;
    public int maxComponent = 192;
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
                JsonObject o = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (!o.has("configVersion") || o.get("configVersion").getAsInt() < 5) {
                    Files.move(p, p.resolveSibling("aaa_fluid_physics.json.old"), StandardCopyOption.REPLACE_EXISTING);
                    Files.writeString(p, GSON.toJson(INSTANCE));
                    return;
                }
                PhysicsConfig c = GSON.fromJson(o, PhysicsConfig.class);
                if (c != null) INSTANCE = c;
                Files.writeString(p, GSON.toJson(INSTANCE)); // adds keys that are new
            } else {
                Files.writeString(p, GSON.toJson(INSTANCE));
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[AAA Fluid Physics] config error, using defaults: " + e);
        }
    }
}
