# DoomsdayFoundry

A late-game survival mod for Minecraft Java 26.4.1. Craft equipment and missile parts at a vanilla crafting table. Each recipe uses one item per ingredient slot and supports the recipe book. Load a missile onto a hand-built pad and link a launch computer directly or by redstone. The computer shows missile type, range and payload alongside an interactive seed-based terrain and biome map with estimated blast and ash zones. Mine uranium, process batches in a shared centrifuge with labeled inputs and a live countdown or salvage hidden silos. Rockets lift off vertically, trail fire and smoke through the climb and coast after engine cutoff. Receivers sound a bell and count down to impact without revealing the target. Silo scans skip known empty silos across server restarts. Shockwaves can kill exposed livestock and throw players back as they pass. Shockwaves can break glass and soft blocks when unloaded chunks return. Supported stone and iron walls withstand more damage than planks. Large blasts release salvage in stacks as players approach. Terrain work slows when the server is busy. Items from destroyed chests resist fire and explosions and stay until collected. Scorched ground slopes away from surviving foundations. Blasts scorch the ground, snap trees and slow regrowth. Mountains can shelter the far side while low hills let the wave pass. Radiation hurts animals and prevents passive mobs from spawning naturally until the area recovers. Each target accepts an exact height or a payload-scaled airburst preset. Extreme airbursts briefly disrupt electronics and redstone torches. Underground detonations can collapse tunnels, vent through openings or break through the surface. Sealed fallout shelters can keep players, crops, livestock and water safe. Survival players need a full hazmat suit to enter the main radiation zone. Falling and settled ash can harm players and livestock, spoil meat and slow crops far beyond it. Contaminated water can carry fallout downstream, spoil crops and make fish inedible. A reusable purifier cleans water by the bucket. The combined Geiger counter and dosimeter shows local dose rate in sieverts per hour and personal dose in sieverts. Mild sickness clears naturally. Moderate sickness takes longer. Severe sickness reduces maximum health and requires craftable medicine. Larger strikes can scorch kilometers of terrain and leave longer-lived radiation. Ash settles in a single layer in windblown patches that thin toward the edge of the plume. Vanilla clients can join and accept the optional resource pack for custom veins, raw uranium and worn, patched-up equipment, machines and missiles. The FX mod adds Creative inventory search for custom items. It darkens the surroundings during the flash, briefly lights up terrain at night, casts shadows, estimates ridge cover as the ground burns and dims the sky as ash drifts in. The FX client draws a slowly dispersing mushroom cloud visible beyond the terrain render distance. With Distant Horizons, ridges can hide the fireball while the surrounding glow extends across nearby and distant terrain.

## Build

Use Python 3.12+ and JDK 25. Set `JAVA_HOME` or let the build download Temurin. Review the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you agree, run the following from the repository root.

```sh
python bootstrap.py --accept-eula --test
```

For the optional client, launch Minecraft 26.4.1 once and set `MINECRAFT_HOME` to the game directory if outside the standard Windows location. Run `python bootstrap.py --client`. Both jars, `DoomsdayFoundry-resources.zip` and its SHA-1 land in `build/ashfall/`. For a release with the published textures, copy `packs/foundry.zip` to `build/ashfall/DoomsdayFoundry-resources.zip` so the pack matches the server hash even if PNG compression varies. Run `python ashfall/client/modpack.py` to build the player `.mrpack` in the same folder.

For a dedicated Survival timing build, run `python tests/survival/timer.py` after the server tests. Install `build/ashfall/solo-timing.jar` in place of `ashfall.jar` only on a disposable benchmark server.

## Install

### Player modpack

1. Download [DoomsdayFoundry Client 0.4.42](https://github.com/justcallmekoko/DoomsdayFoundry/raw/refs/heads/main/packs/DoomsdayFoundry-Client-0.4.42.mrpack). Leave the file intact.
2. In Prism Launcher choose **Add Instance → Import**, select the file and create a fresh instance. Use Java 25. The first install needs internet access.
3. Launch the instance, finish Minecraft setup and join the server. Accept its resource pack if prompted. Blasts include bright flashes and camera shake.

The pack sets up Minecraft Java 26.4.1, Fabric Loader 0.20.1, Fabric API 0.170.1, Distant Horizons 3.5.0, Thermal FX and the textures and sounds. The profile uses OpenGL and a Distant Horizons radius of 256 chunks. Minecraft manages regular render distance separately. Distant terrain fills in over time and depends on server support. Lower the radius in Distant Horizons settings if performance drops.

Install server 0.4.55 for paced terrain updates and debris collection. The 0.4.45 resource pack is unchanged. Update both resource pack settings below for the detailed map, machine screens and textures. Vanilla clients can join without a mod. Players can accept the pack in vanilla Minecraft. Without the updated pack the machine uses a standard container grid. Install FX 0.4.42 for surface terrain, live map dragging, wheel zoom and Creative search.

### Server and manual installation

1. Back up the world and stop the dedicated server. Blasts permanently damage builds and produce intense flashes.
2. Use Java 25, Fabric Loader 0.20.1 and Fabric Carpet for 26.4.1. Put `ashfall.jar` in the server’s `mods` folder and restart.
3. For camera tremors, blast rendering and sickness effects, install Fabric Loader 0.20.1 for Minecraft 26.4.1 on the client. Place `ashfallfx.jar` in that profile’s `mods` folder, then restart with the Fabric profile. The server can offer textures and sound but cannot install client mods. For extended views, add Distant Horizons 3.5.0 and Fabric API for 26.4.1 on both ends.

### Server textures and sounds

Use server mod 0.4.34 or newer for underground rumble. Add these lines to `server.properties`, restart and accept the pack when joining. No client mod is needed. If you already serve a pack, merge the assets and use your own ZIP URL and SHA-1.

```properties
resource-pack=https://raw.githubusercontent.com/justcallmekoko/DoomsdayFoundry/25b9800e40de42c73108d208ff36c76e7b9d463a/packs/foundry.zip
resource-pack-sha1=975412923481c384b0bb47ed7c6a91e2ab02681a
```

Add `require-resource-pack=true` to enable the worn hazmat suit. This requires everyone to accept the pack to join. With an optional pack, the suit has custom inventory icons and looks like leather when worn.
