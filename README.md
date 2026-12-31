# DoomsdayFoundry

A late-game survival mod for Minecraft Java 26.4.1. Mine uranium, build missiles or salvage hidden silos. Receivers skip known empty silos across server restarts. Shockwaves can kill exposed livestock and throw players back as they pass. Shockwaves can break glass and soft blocks when unloaded chunks return. Blasts scorch the ground, snap trees and slow regrowth. Mountains can shelter the far side while low hills let the wave pass. Survival players need a full hazmat suit to enter irradiated areas. The combined Geiger counter and dosimeter shows local dose rate in sieverts per hour and personal dose in sieverts. Severe sickness temporarily reduces maximum health. Craftable medicine reduces accumulated exposure. Ash drifts far beyond the radioactive zone. Vanilla clients can join and accept the optional resource pack for custom veins, raw uranium, equipment, machines and missiles. The optional FX mod darkens the surroundings during the flash, briefly lights up terrain at night, casts shadows, keeps the scorch effect visible while terrain updates arrive and dims the sky as ash drifts in. With Distant Horizons, the glow and scorch marks follow distant slopes and ridges can hide the blast.

## Build

Use Python 3.12+ and JDK 25. Set `JAVA_HOME` or let the build download Temurin. Review the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you agree, run the following from the repository root.

```sh
python bootstrap.py --accept-eula --test
```

For the optional client, launch Minecraft 26.4.1 once and set `MINECRAFT_HOME` to the game directory if outside the standard Windows location. Run `python bootstrap.py --client`. Both jars, `DoomsdayFoundry-resources.zip` and its SHA-1 land in `build/ashfall/`.

## Install

1. Back up the world and stop the dedicated server. Blasts permanently damage builds and produce intense flashes.
2. Use Java 25, Fabric Loader 0.20.1 and Fabric Carpet for 26.4.1. Put `ashfall.jar` in the server’s `mods` folder and restart.
3. For the sickness icon, progressive distortion and blast effects, put `ashfallfx.jar` in the matching Fabric client’s `mods` folder. For extended views, add Distant Horizons 3.5.0 and Fabric API for 26.4.1 on both ends.

### Workshop textures, Geiger clicks and heartbeat

Use server mod 0.4.20 or newer for the new sounds. Add these lines to `server.properties`, restart and accept the pack when joining. No client mod is needed. If you already serve a pack, merge the assets and use your own ZIP URL and SHA-1.

```properties
resource-pack=https://raw.githubusercontent.com/justcallmekoko/DoomsdayFoundry/f6ddf609ba349c976192426ff424d94c51e7d5cd/packs/foundry.zip
resource-pack-sha1=05a9248ce699a426403547aef6af8e2fb7c1dbe7
```

Add `require-resource-pack=true` to enable the worn hazmat suit. This requires everyone to accept the pack to join. With an optional pack, the suit has custom inventory icons and looks like leather when worn.
