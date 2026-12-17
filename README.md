# AAA Fluid Physics (Fabric 1.21.1, server + client)

- **Smooth flow** - mass-conserving water: lowest neighbour first, small steps every 2 ticks, more spray. Full cells are calm sources (boats float on them).
- **Ocean waves** - big swell (`waveAmplitude`), drawn by the mod itself so it shows with **any shader pack or none**. Speed drifts now and then (`waveSpeedVariation`). Waves fade out near shores.
- **12x12 rule** - a water body only gets waves when it covers more than `waveMinAreaBlocks` (144 = 12x12) surface blocks. Big water bodies never drain.
- **Ripples** - expanding rings when a boat, player, mob or item moves in or falls into water (`ripplesEnabled`).
- **Boats** - ride the waves, tilt with them, no more sinking (`boatBuoyancy`).
- **Currents** - only near a shore (`currentShoreOnly`, `currentShoreRange`).
- Momentum, gravity collapse and explosion debris as before.

Config: `config/aaa_fluid_physics.json` (an old config is renamed to `.old` once and replaced by the new defaults).

## Build
JDK 21 + internet: `cd 1.21.1 && gradle wrapper --gradle-version 8.10.2 && ./gradlew build`
Jar: `build/libs/aaa_fluid_physics-1.0.0.jar` (Fabric API 0.105.0+1.21.1).

## Status
Source only. NOT compiled or tested in-game (no Minecraft toolchain in the authoring environment): expect to fix a few Yarn name mismatches on first build.
