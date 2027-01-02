# Tests

Run `python bootstrap.py --test` after initial setup. The field and restart checks use the same disposable world. The last boot checks the release jar without probes. Set `TEST_COMPANION` to a local compatibility jar to include it on the last boot. Reports stay in `build/ashfall`.

The field and restart tests check material stacking, broken glass, fallen timber, named items, custom gear, double and trapped chests, inventory recovery after a crater and the `minecraft:block_drops` rule.

The field test leaves a remote glass and wool structure unloaded and saves mid-wave. The restart test loads it, then checks exposed blocks, a pane behind a stone wall in another chunk and a protected window.

The receiver checks launch from one silo and salvage another. They verify signal selection after unloading and restarting, including failed launches, pad repairs, missing missiles and seed predictions without chunk loads.

The terrain cover test uses the same 40 kg payload and target columns for open ground, a seven-block hill and a 36-block ridge. It checks ground and tree damage, snow-covered trees, a higher burst, missing chunks and saved terrain profiles. The field log reports the number of block changes at each target. The 256-chunk survey compares two 5×5 plots on the rim and floor of a ravine. All 25 rim columns should change and all 25 sheltered columns should survive.

Ash checks cover deposition beyond the old 80-block boundary, late visits, decay, removal, square patch repair and preservation of ordinary snow.

Meter checks cover dose rate, SI prefix boundaries, low readings, existing saves and suit protection. Recovery checks cover mild and moderate decay, severe sickness in clean air, blocked healing, and treatment across the severity thresholds. Medicine checks cover crafting, interrupted use, bottle returns, cooldowns, healthy players and four doses at maximum exposure.

The radiation boundary tests exercise the server movement handler, minecart entry, Geiger counter activation in either hand, absolute and relative teleports, partial and full suits, residual dose, emergency exits, overlapping zones and decay.

## Sickness recording

Use `ASH_SCENE=sickness` and `ASH_FULL=10` with `python ashfall/client/playtest.py`. The disposable Survival world uses Peaceful difficulty. The test adds a field around the player and removes it after 72 seconds of exposure. Temporary absorption hearts keep the observer alive through the prolonged exposure and expire before the first drink finishes. The client holds Use for three drinks with the combined meter in the offhand. OpenAL Soft records only game sound to the report directory with music disabled.

Run `python ashfall/client/recovery.py <report-directory>` to verify stage changes, health caps, empty bottles, sound playback and recovery, then render the annotated video.

Use `ASH_SCENE=meter` with the same commands for a 56-second comparison of seven field strengths. The test holds each level for seven seconds and returns to background. The captions give long-run game averages. The audio comes directly from the game.

The pack includes two heartbeat cues and 48 variations of one to eight Geiger clicks. Run `python ashfall/symptom_sounds.py` with NumPy and FFmpeg to rebuild the heartbeat. To extract and shape the clicks, supply the [CC0 Eberline E-120 recording by cookies+policy](https://freesound.org/people/cookies%2Bpolicy/sounds/555923/) as the input argument. The checked-in clips use the 48 kHz high-quality MP3 preview.

## Visual tests

Use Windows x64 with a GPU and a local Minecraft install. Install Pillow, NumPy and SciPy for survey analysis and FFmpeg with libass for video. Run from the repository root. Use `python tests/run.py` to run the gameplay, normal, reduced effects and terrain survey checks together once the dependencies below are installed. The capture uses a temporary profile and a loopback server.

Build the optional client with `python ashfall/client/build.py` using the installed Minecraft 26.4.1 JAR and libraries. Run `python ashfall/client/playtest.py` to start an isolated loopback server and a hidden test client. The harness injects its capture code only into a temporary copy. Set ASH_BACKEND to opengl or vulkan and ASH_SCENE to single, low (four simultaneous blasts and reduced effects), or movie. Use ASH_U235_KG for the payload mass, ASH_FULL for normal chunks, ASH_DH=1 with ASH_LOD=256 for the optional horizon, and ASH_REMOTE=1 to observe from 1,200 blocks. The DH harness expects .tools/DistantHorizons-3.5.0-26.4.1.jar and .tools/ashfall-fabric-api.jar. The remote fixture loads the crafting chunk during setup and releases it after arming. The offline test profile cannot use Realms. Login warnings for those online services are expected.

### Long-range lighting check

Run the movie harness with ASH_DH=1, ASH_LOD=256, ASH_U235_KG=200 and ASH_REMOTE=1. Use ASH_FULL=12 for the sunset view. For the original forest viewpoint set ASH_WIDE=1 and ASH_FULL=20. Use `python ashfall/client/compare_light.py <original-survey-directory> <wide-directory>` to align the first rendered flashes. A single directory argument exports the long view. The captures are silent. The comparison retains the original survey camera, seed and time of day. Normal render distance and distant terrain caches differ.

### Forest film

Use ASH_SCENE=survey, ASH_U235_KG=200, ASH_DH=1, ASH_LOD=256, ASH_FULL=20 in the disposable visual harness. The survey reads the top block and height for every column within 240 blocks on each axis, twice. The test accelerates game ticks between shots to finish the surface sweep. The overhead views share the same time and coordinates. Run `python ashfall/client/measure.py <survey-directory>` to group the original surface by biome with diagonal adjacency. A group touching the survey edge is excluded. Counts exclude original fluid surfaces. A change means the height or top block type changed. This measures the surface only.

For the second angle, use ASH_SCENE=movie with ASH_CLOSE=1, ASH_REMOTE=1, ASH_FULL=18 and the same payload and horizon values. Run `python ashfall/client/edit.py <survey-directory> <close-directory>` with FFmpeg on PATH to assemble the two captures. The test instrumentation is separate from both release JARs.

For a single 200 kg survey with 256 distant chunks, run `python ashfall/client/edit.py <survey-directory>` after measurement. This keeps the full cloud sequence and includes the flyover.

### Wind and lighting

Use the survey settings with `ASH_SCENE=wind`. The camera starts 775 blocks from impact, moves 200 chunks east to check ash arrival and returns to the northern edge of the damage. The test checks the glow on both sides of the crater and the first ash packet against the game clock. Use `python ashfall/client/edit.py <capture-directory> --wind` for a short cut.

### Forest floor

Use the wind settings with `ASH_SCENE=forest`. The spectator stands 402 blocks east of impact. The server counts logs and leaves in a fixed 30 × 33 plot as the wave passes. The client checks ash timing and compares sky brightness before and after. Run `python ashfall/client/edit.py <capture-directory> --forest` to include a quarter-speed replay.

### Mob damage

Use the forest settings with `ASH_WARMUP=17`. Run once with `ASH_SCENE=mobs` and again with `ASH_SCENE=side`. Each run stages a cow, sheep, pig and two bees in a cleared plot. They resume movement just before the wave arrives. The test checks that all five mobs die on wave arrival with outward velocity above 1.7 blocks per tick and visible displacement.

Run `python ashfall/client/mob_film.py <mobs-directory> <side-directory>` to combine the two runs with slow replays. Health labels show values before and immediately after impact.

### Effect borders

Repeat the mob settings with `ASH_SCENE=hurt` and `ASH_SCENE=clear`. The plots are about 450 and 510 blocks from impact. The second test samples the full ash cycle at 6,063 and 6,081 blocks east. Install opencv-python and run the following with five capture directories in order.

```sh
python ashfall/client/borders.py <survey> <wind> <mobs> <hurt> <clear>
```

The output is `Effect-Borders.mp4`. The overhead rings assume flat ground near sea level. The animal labels hold the last sampled health after the wave passes.

### Outside the ash zone

Use the mob test settings with `ASH_SCENE=outside` or `ASH_SCENE=telephoto`. Both cameras face west from 6,081 blocks east of impact. The telephoto view uses a 30-degree field of view. The test checks for a complete effect lifetime without local ash or overcast.

Run `python ashfall/client/outside.py <capture-directory> outside` or substitute `telephoto` for the last argument. This writes the silent, normal-speed MP4 in the capture directory.

Set `ASH_NIGHT=1` with either scene for fixed midnight lighting. For a half-speed comparison, run `python ashfall/client/flash_comparison.py <night-capture-directory>` with OpenCV, Pillow and NumPy installed. The left frame stays fixed one second before impact. The bars report average Rec. 709 luma across the bottom third of each frame, including glare. This measures the final image, not Minecraft block light levels.

### Distant shadows

Repeat the midnight wide shot with `ASH_SCENE=shadow_control`. This short capture disables only the local shadow trace in a temporary client jar. Run `python ashfall/client/check_flash.py <outside-directory> <shadow-control-directory>` to compare the same game tick. The check measures foreground brightness and verifies that some surfaces darken while others remain exposed.

### Uranium display and ore counts

Run `ashfall/client/playtest.py` with `ASH_SCENE=gallery` and `ASH_FULL=8` for a labeled view of both uranium items. Run with `ASH_PACK=1` to serve the built resource ZIP over loopback, then with `ASH_PACK=0` for the vanilla control. The temporary client loads capture tools without the FX renderer. Frame 90 shows uranium, frame 142 switches the models to ordinary emeralds, and frame 330 shows a registered deposit beside vanilla ore in a staged cave. Run `python ashfall/client/check_gallery.py <packed-directory> <vanilla-directory>` to check the differences.

Set `ASH_CENSUS=1` during the shadow control to count ore blocks in loaded Overworld chunks around the distant camera. The CENSUS entry in server.log combines normal and deepslate variants. It uses registered deposits to distinguish uranium from emerald ore. Results depend on the seed and local biomes.

Run `ashfall/client/playtest.py` with `ASH_SCENE=catalog`, `ASH_FULL=8` and `ASH_PACK=1`. Check frames 90, 142 and 235 for all item models, 330 for the silo and suits, and 470 for the machine and pad.

### Workshop walkthrough

Run `python ashfall/client/playtest.py` with `ASH_SCENE=workshop` and `ASH_FULL=8`. Run `python ashfall/client/workshop_film.py <capture-directory>` with FFmpeg on PATH and Segoe UI and Consolas installed. The edit checks the command order and elapsed batch time, then adds captions and sound effects. The test client accepts the server pack automatically.

This is a staged Survival test on Peaceful. The fixture exposes registered veins, stocks vanilla ingredients, moves between locations and invokes the same command handlers as a player. The centrifuge runs for the full minute. The camera switches to spectator after launch. Do not use this recording to estimate fresh-start completion times.

### Delayed terrain

Set `ASH_SCENE=backlog`, `ASH_U235_KG=200` and `ASH_FULL=20`, then run `python ashfall/client/playtest.py`. Only the temporary server copy pauses the terrain queue after 360 chunks until 135 ticks after cloud expiry. The camera looks down on the ground 257 blocks west of the impact. The test compares the wave crossing, client cue, server completion radius and sampled grass color on both sides of cloud expiry. Results are under `build/ashfall/backlog-*`.

For a saved capture run `python ashfall/client/check_backlog.py <capture-directory>` to repeat the checks and export a short comparison clip with FFmpeg. The clip contains an intense flash.

The terrain tests also check a tree rooted at the scorch line, grass beneath a supported roof and grass loss at two distances beyond the burn. With Distant Horizons 3.5 installed, check the server log for `SCALE refresh` before `SCALE complete`. The first number counts submitted refresh requests. The second is the server tick when the damage queues and refresh queue are empty. Allow time for distant meshes to rebuild before comparing the saved world.

### Airburst lighting

Run `python tests/cloud_profiles.py` with ModernGL, NumPy and Pillow. The flat terrain check uses the 200 kg high airburst at 224 blocks of clearance, 2.5 seconds after the flash. It checks for a sudden brightness step across the foreground and across a simulated Distant Horizons depth boundary. A separate check verifies that foreground depth can hide the cloud.

### Distant ridge

Run `python ashfall/client/playtest.py` with `ASH_SCENE=ridge`, `ASH_FULL=8`, `ASH_DH=1`, `ASH_LOD=256`, `ASH_U235_KG=200` and `ASH_WARMUP=40`. The camera flies toward a stone ridge and rises above it. The temporary test shader records the centre ray distance and terrain source in the bottom left pixel. The test checks the slope, the switch to local terrain, cover and the view above the crest.

Run `python ashfall/client/ridge_film.py <before-directory> <after-directory> <output.mp4>` with FFmpeg, Segoe UI and Consolas installed to compare two captures. The video contains an intense flash.

Add `--exposure` to the ridge film command for the 0.4.9 and 0.4.10 comparison. Use `--halo` for the original 0.4.9 lighting against 0.4.11. Run `python ashfall/client/build.py --test` to check flash timing, viewing angle, recovery and frame rate independence.

### Structural damage

The server suite compares four-block columns on dirt inside a 100-block test sweep. Each cell shows blocks removed from oak planks, stone bricks and iron blocks, in that order. Heights are relative to the wall top.

| Horizontal distance | Level burst | 56 blocks above |
|---|---|---|
| 20 | 4 / 2 / 1 | 2 / 1 / 0 |
| 60 | 2 / 1 / 0 | 1 / 0 / 0 |
| 92 | 0 / 0 / 0 | Outside sweep |

The suite also checks that a gap under an iron wall allows collapse without damaging the obsidian below. A stone brick span survives over a room on a stone foundation above a cave. Cutting the span brings it down and leaves bedrock intact. At a chunk edge, the test checks that missing support data preserves the roof and leaves the neighboring chunk unloaded.

Additional cases cover broken stair roofs, exposed terracotta, shielded beams, level and sloped foundations, log walls, giant trunks and branches.

Install opencv-python alongside the visual test dependencies. Use `ASH_SCENE=structures` and `ASH_FULL=10` with `python ashfall/client/playtest.py`. Run `python ashfall/client/building_film.py <report-directory>` to render the four takes. The full blast uses the regular effects. The other takes advance only the nearby surface sweep at one twelfth speed. Each building starts with 198 blocks including glass. Counts measure occupied spaces excluding fire above the foundation after 240 ticks. Distances are horizontal offsets to the center of the row.

## Solo Survival timing

Run `python tests/survival/benchmark.py` after the server tests to use the current recipes. See [the benchmark](survival/README.md) for published scenarios, assumptions and separate dedicated-server timing instructions.

## Footprints and ash

Use `ASH_SCENE=single`, `ASH_U235_KG=64`, `ASH_FULL=20` and `ASH_COMPACT=false` with `python ashfall/client/playtest.py` to smoke-test the large footprint. This captures the opening seconds. Field tests check the 2,034-block radius, saved flight size, outer bands, missile limits, half-lives, ash layers and restart behavior. Older fixed-camera scenes and the 40 kg cover fixture use compact distances for comparison with prior recordings.

Set `ASH_SCENE=ash` and `ASH_FULL=8` to capture the 3 kg weather test. Run `python ashfall/client/ash_film.py <report-directory>` for the video. The deposition clock runs at 60x. The white strip is ordinary snow. The last shot returns to the same spot after unloading the chunks.

## Distant Horizons comparison

Run `python ashfall/client/playtest.py` once per payload with `ASH_SCENE=scale`, `ASH_DH=1`, `ASH_LOD=256`, `ASH_COMPACT=false` and `ASH_U235_KG` set to 1, 10 and 20 respectively. Set `ASH_FULL` to 18, 20 and 24 for those shots. Capture at Y 90 on the same seed in a new world each time. The overhead shot waits for the crater, terrain, wave and deferred block queues to empty. The server can sprint between takes.

Run `python ashfall/client/scale_film.py <first-report> <second-report> <third-report>` to validate the Distant Horizons setting, cache and completion times, then render the comparison. The video includes intense flashes. Ash tests also check repeated deposition, legacy drift cleanup and preservation of ordinary snow.

### Full 64 kg capture

Set `ASH_SCENE=scale`, `ASH_DH=1`, `ASH_LOD=256`, `ASH_COMPACT=false`, `ASH_U235_KG=64` and `ASH_FULL=24`. Run `python ashfall/client/playtest.py`, then `python ashfall/client/scale_film.py <report>`. With a single report the editor retains the entire cloud sequence at 20 ticks per second. The video contains bright flashes.

The test queues the same stationary flight used for a loose warhead. The spectator stays 2,200 blocks away during ignition. The disposable server preloads up to 160 upcoming chunks and can sprint while the camera waits. It logs `SCALE complete` only after crater, surface, wave and deferred block work has drained. The capture includes both overhead heights, a flyover and a closer look at the center. The setting controls maximum viewing distance. It can take time for distant meshes to refresh.

For a nighttime comparison use `ASH_SCENE=scale`, `ASH_NIGHT=1`, `ASH_U235_KG=64`, `ASH_DH=1`, `ASH_LOD=256`, `ASH_FULL=24` and `ASH_COMPACT=false`. Run `python ashfall/client/playtest.py` once per `ASH_VIEW` value of 500, 1200, 2200 and 3600. These horizontal distances use the same camera angle. Each run ends after the cloud disperses. Pass the four report directories in that order to `python ashfall/client/night_views.py` to render the individual videos, synchronized grid, slow-motion flash and lighting comparison. Clear `ASH_VIEW` and `ASH_NIGHT` before running a daytime terrain survey.

For a second 64 kg view, set `ASH_CLOSE_REPLAY=1` with the same settings. This records the full blast from 1,200 blocks and ends before the terrain survey. Run the same editor on that report alone to make the closer clip.

Use `python ashfall/client/glow_comparison.py <old-report> <new-report>` with 20 kg scale reports from the same 750-block camera. The check samples the foreground color change and writes the two views side by side. Run the ridge test separately to verify nearby shadows and exposure recovery.

To recapture the terrain with Distant Horizons fog disabled, set `ASH_KEEP_WORLD=1` on the original scale run. This saves a disposable test world in the report. For the aerial run, unset that option and set `ASH_REVISIT` to the original report's `saved` directory. Run the same 64 kg playtest again. No new detonation occurs. Keep `ASH_REVISIT` set, set `ASH_AERIAL_REPORT` to the second report and pass the original report to `scale_film.py`. The editor checks that both runs refer to the same blast before using the new overhead footage. Use dedicated test worlds only.

## Cloud profiles

From the repository root, run `python tests/cloud_profiles.py` with ModernGL, NumPy, Pillow, a desktop OpenGL driver and either Segoe UI or DejaVu Sans. The test renders the post-process with synthetic vanilla and Distant Horizons depth buffers, checks occlusion and expiry, then measures the cloud silhouettes against a shared scale. It writes three side views under `build/ashfall`. Each panel uses the same growth stage, so elapsed time varies by payload.

## Wildlife

The field suite checks natural and generated animal spawn rules, passive categories, deliberate spawning, overlapping fallout, the recovery threshold and distance-dependent animal damage. Run `python bootstrap.py --test` from the repository root.

## Fallout shelters

The field suite builds a farm inside an active zone. It checks player dose and entry, growth, livestock damage, food, water, different wall materials, roof depth, breaches, repairs, hatches, interior partitions, an airlock and unloaded terrain. Run `python bootstrap.py --test`.

## Underground comparison

Build both jars and the resource pack first. Set `ASH_SCENE=burial`, `ASH_U235_KG=64`, `ASH_DH=1`, `ASH_LOD=256`, `ASH_FULL=20` and `ASH_COMPACT=false`. Run `python ashfall/client/playtest.py` once for each `ASH_BURIAL` value from 1 through 3. The fixture builds an observation gallery in each disposable world. It verifies the server selected the expected outcome. Set `ASH_WAIT_FOR_FADE=1` for the last run to delay inspection until after the cloud fades.

Run `python ashfall/client/buried_film.py <contained> <vented> <breakthrough>` with the three report directories. The editor checks the Distant Horizons cache and shader, matches the captured audio to the rumble and exports an MP4 under `build/ashfall`. It needs FFmpeg, NumPy, SciPy, Pillow, OpenCV and Segoe UI. The footage includes flashes, camera movement and loud sounds.

## Client modpack

After building the client and server, run `python tests/client_pack.py` to assemble the pack, download the pinned mods from Modrinth, check both hashes and inspect the instance in a temporary directory. Add `--launch` to open a disposable game client and connect to a loopback server. This skips first-run screens in the test instance only. It uses the local Minecraft installation and server test libraries.

## Airburst comparison

Use the underground setup with `ASH_BURIAL` set to 4, 5 and 6 for the low, high and extreme airburst fixtures. Keep `ASH_U235_KG=64`, `ASH_DH=1`, `ASH_LOD=256`, `ASH_FULL=20` and `ASH_COMPACT=false`. Run `python ashfall/client/buried_film.py --air <low> <high> <extreme>` with the three report folders. The comparison expects X=0, Z=365 and a surface at Y=63. It verifies the server outcome, height and renderer for each take and ends with synchronized crops.

### Ash exposure capture

Run `python ashfall/client/playtest.py` with `ASH_SCENE=ash_meter`, `ASH_FULL=12` and `ASH_COMPACT=false` after the client build. Pass the printed capture directory to `python ashfall/client/ash_meter_film.py`.

The Survival fixture places the observer 400 blocks downwind of a 96-block field. It accelerates settlement, advances the storm and deposits by 17,630 ticks, then clears rows automatically. The editor checks the original field, airborne exposure, settled exposure, dose and cleanup in the server log. It checks both phases against the recorded Geiger sound.

### Wiki recipe screenshots

After the client build, run `python ashfall/client/playtest.py` with `ASH_SCENE=recipes`. The disposable server supplies ingredients in Survival. A capture-only client clicks them into a real table, takes each output and waits for server confirmation. The counter uses shift-click. Set `ASH_PACK=0` to test without the pack. The centrifuge batch is tested separately on the server.

Run `python ashfall/client/recipe_panels.py <capture-directory>` on the printed directory. Review the PNGs in `panels` for overlays and correct stack counts before copying them to the wiki root. Keep the test at 1280 × 720 and GUI scale 3.

### Recipe book

Use `ASH_SCENE=book` with the same capture command. The test client opens the vanilla book, enters `doomsday`, waits for each result to become craftable and calls the vanilla recipe selection handler. The server verifies all 19 outputs. The full-screen images in `frames` include the book. Run with `ASH_PACK=0` and `ASH_PACK=1`. Server tests also cover both extra actions, missing supplies and a full inventory.

### Centrifuge

Run the capture command with `ASH_SCENE=spin` and `ASH_FULL=6`. The capture client opens the standard container, shift-clicks all three ingredients, waits a full minute and collects the canister. The server checks delivery and the empty output. The frames folder contains idle, busy and ready screenshots. The suite runs with the resource pack enabled and disabled.

### Launch pad

Use `ASH_SCENE=panel` and `ASH_FULL=6` for the launch dialog test. It installs a controller and computer, shift-clicks an ICBM into the loader, zooms in and out, pans, marks a cell, checks the target field, edits it and confirms the launch. The server checks that the pad empties and the flight carries the expected payloads. Use `ASH_SCENE=panel_mirv` for three different payloads in target order. Set `ASH_DRAG=1` to wait for seed terrain at the 1,024-block scale and check FX pointer-anchored wheel zoom, button zoom, pointer stability and map updates during a held drag. The dialog test also submits an invalid height, checks that the coordinates survive and corrects the input. The suite runs with and without the resource pack. Server tests cover the dust limit, repeater direction, interrupted connections, changes to the mounted missile and restart persistence.

## Creative search

Set `ASH_SCENE=creative` and run `python ashfall/client/playtest.py` after building both modules. The disposable client accepts the server pack, checks one result for `geiger` and 22 single items for `doomsday`, then captures `frames/creative.png`. Set `ASH_DH=1` and `ASH_LOD=256` to include Distant Horizons with the local test dependencies.

## Recipe previews

Run the client playtest with `ASH_SCENE=preview` after building both modules. The client selects uncraftable recipes with an empty inventory. Check Guidance, Frame and Engine for nine individual ingredient icons with no stack numbers.

## Launch animation

Run `python ashfall/client/playtest.py` with `ASH_SCENE=liftoff` and `ASH_FULL=8`. The disposable world shows a parked rocket, then tracks it through engine cutoff. Check the nozzle alignment, spreading pad smoke and turn. The field suite checks the mounted starting point, vertical climb, coast, separation and arrival.

## Concurrent blast stress test

Build with `python bootstrap.py`, then run `python ashfall/stress.py`. The runner uses the prepared Fabric lab, a disposable world on loopback, a 12 GiB heap limit, view distance 32 and simulation distance 5. Set `STRESS_DH=1` to use the Distant Horizons and Fabric API jars from the visual test setup. Set `STRESS_TICKS=3600` for a three-minute run at 20 TPS. The default is 2,000 ticks.

Three 64 kg low airbursts occur 20 ticks apart above loaded impact points. A Creative test player moves among them. The log in `build/ashfall` records live items and loaded chunks every 100 ticks, tick intervals, queue sizes, uncompressed save length and sweep progress. The test checks crater completion, progress and queue limits. It stops with distant terrain work still pending. Keep the server watchdog enabled.
