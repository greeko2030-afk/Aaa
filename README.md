# AAA Fluid Physics (Fabric 1.20.1, server + client)

- **Momentum** - flowing water pushes players, mobs, items and falling blocks harder (`currentPush`).
- **Gravity** - mine a block and any small chunk of stone/dirt/sand/... that lost all support falls (`maxComponent`, `maxFallingPerEvent`).
- **Destruction** - blocks destroyed by explosions are thrown out as falling debris that hurts on impact (`maxDebrisPerExplosion`, `debrisSpeed`).

## Build
JDK 17 + internet:

    gradle wrapper --gradle-version 8.6     (once, if there is no gradlew)
    ./gradlew build                          -> build/libs/aaa_fluid_physics-1.0.0.jar

Install the jar (server and client) with Fabric API 0.92.2+1.20.1.

## Config: `config/aaa_fluid_physics.json`
Every feature can be switched off; `collapsibleTags` / `collapsibleBlocks` control which blocks can fall. Add Conquest Reforged blocks there.

## Status
Source only. NOT compiled or tested in-game (no Minecraft toolchain in the authoring environment).
The `ExplosionMixin` shadows `world,x,y,z` of `net.minecraft.world.explosion.Explosion` (yarn 1.20.1+build.10).
