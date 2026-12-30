# DoomsdayFoundry

A late-game survival mod for Minecraft Java 26.4.1. Mine uranium, build missiles or salvage hidden silos. Shockwaves can kill exposed livestock and throw players back as they pass. Blasts scorch the ground, snap trees and slow regrowth. Ash drifts far beyond the radioactive zone. Vanilla clients can join and accept the optional resource pack for uranium ore and crystals. The optional FX mod briefly lights up terrain at night, casts shadows and dims the sky as ash drifts in.

## Build

Use Python 3.12+ and JDK 25. Set `JAVA_HOME` or let the build download Temurin. Review the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you agree, run the following from the repository root.

```sh
python bootstrap.py --accept-eula --test
```

For the optional client, launch Minecraft 26.4.1 once and set `MINECRAFT_HOME` to the game directory if outside the standard Windows location. Run `python bootstrap.py --client`. Both jars, `DoomsdayFoundry-resources.zip` and its SHA-1 land in `build/ashfall/`.

## Install

1. Back up the world and stop the dedicated server. Blasts permanently damage builds and produce intense flashes.
2. Use Java 25, Fabric Loader 0.20.1 and Fabric Carpet for 26.4.1. Put `ashfall.jar` in the server’s `mods` folder and restart.
3. For custom effects, put `ashfallfx.jar` in the matching Fabric client’s `mods` folder. For extended views, add Distant Horizons 3.5.0 and Fabric API for 26.4.1 on both ends.

### Optional uranium textures

Use the 0.4.6 server mod or newer. Set these two lines in `server.properties`, restart and accept the pack when joining. No client mod is required for the textures. If the server already distributes a pack, merge the assets and publish the combined ZIP with its own URL and SHA-1.

```properties
resource-pack=https://raw.githubusercontent.com/justcallmekoko/DoomsdayFoundry/01d34c44619c22a66255cd019caf9888b863f1d0/packs/uranium.zip
resource-pack-sha1=80ddeca6ae67eb47b4007eb7926e823791b0e2a0
```
