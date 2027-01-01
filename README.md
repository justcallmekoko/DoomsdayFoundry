# DoomsdayFoundry

A late-game survival mod for Minecraft Java 26.4.1. Mine uranium, build missiles or salvage hidden silos. Receivers skip known empty silos across server restarts. Shockwaves can kill exposed livestock and throw players back as they pass. Shockwaves can break glass and soft blocks when unloaded chunks return. Supported stone and iron walls withstand more damage than planks. Destroyed blocks drop salvage. Items from destroyed chests resist fire and explosions and stay until collected. Scorched ground slopes away from surviving foundations. Blasts scorch the ground, snap trees and slow regrowth. Mountains can shelter the far side while low hills let the wave pass. Radiation hurts animals and prevents passive mobs from spawning naturally until the area recovers. Sealed fallout shelters can keep players, crops, livestock and water safe. Survival players need a full hazmat suit to enter contaminated areas. The combined Geiger counter and dosimeter shows local dose rate in sieverts per hour and personal dose in sieverts. Mild sickness clears naturally. Moderate sickness takes longer. Severe sickness reduces maximum health and requires craftable medicine. Larger strikes can scorch kilometers of terrain and leave longer-lived radiation. Ash drifts downwind and settles in a single, even layer. Vanilla clients can join and accept the optional resource pack for custom veins, raw uranium, equipment, machines and missiles. The optional FX mod darkens the surroundings during the flash, briefly lights up terrain at night, casts shadows, estimates ridge cover as the ground burns and dims the sky as ash drifts in. The FX client draws a slowly dispersing mushroom cloud visible beyond the terrain render distance. With Distant Horizons, ridges can hide the fireball while the surrounding glow extends across nearby and distant terrain.

## Build

Use Python 3.12+ and JDK 25. Set `JAVA_HOME` or let the build download Temurin. Review the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you agree, run the following from the repository root.

```sh
python bootstrap.py --accept-eula --test
```

For the optional client, launch Minecraft 26.4.1 once and set `MINECRAFT_HOME` to the game directory if outside the standard Windows location. Run `python bootstrap.py --client`. Both jars, `DoomsdayFoundry-resources.zip` and its SHA-1 land in `build/ashfall/`.

For a dedicated Survival timing build, run `python tests/survival/timer.py` after the server tests. Install `build/ashfall/solo-timing.jar` in place of `ashfall.jar` only on a disposable benchmark server.

## Install

1. Back up the world and stop the dedicated server. Blasts permanently damage builds and produce intense flashes.
2. Use Java 25, Fabric Loader 0.20.1 and Fabric Carpet for 26.4.1. Put `ashfall.jar` in the server’s `mods` folder and restart.
3. For the sickness icon, progressive distortion and blast effects, put `ashfallfx.jar` in the matching Fabric client’s `mods` folder. For extended views, add Distant Horizons 3.5.0 and Fabric API for 26.4.1 on both ends.

### Workshop textures, Geiger clicks and heartbeat

Use server mod 0.4.21 or newer for the new sounds. Add these lines to `server.properties`, restart and accept the pack when joining. No client mod is needed. If you already serve a pack, merge the assets and use your own ZIP URL and SHA-1.

```properties
resource-pack=https://raw.githubusercontent.com/justcallmekoko/DoomsdayFoundry/1f2cc62d3192bad729828e1a838ef2e5d8530e67/packs/foundry.zip
resource-pack-sha1=ac3c96c6abcba819642fd7d52462814d161301d3
```

Add `require-resource-pack=true` to enable the worn hazmat suit. This requires everyone to accept the pack to join. With an optional pack, the suit has custom inventory icons and looks like leather when worn.
