# Solo Survival benchmark

**These are scenario estimates. No solo human launches have been recorded.** Use the model to compare routes and test balance assumptions. A scenario seed drives random encounters and resource searches. It does not generate a playable Minecraft world. There is no movement bot or full world simulation.

## Results for 0.4.24

I ran 1,000 starts per combination of vehicle, profile and route. The same 1,000 scenario seeds repeat across comparisons. Each start begins empty and aims for the first successful command on a separate vehicle route. Each warhead uses the default 3 kg in game. A MIRV carries three warheads to three targets. The clock stops at launch, before impact.

| Vehicle | Path | Profile | Mean | Active mean | P10 | Median | P90 | By 24h | By 96h | Deaths | Timeouts |
|---|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| missile | scratch | experienced | 11.9 | 10.8 | 8.0 | 11.3 | 16.4 | 99.2% | 100.0% | 2.13 | 0 |
| missile | scratch | new | 23.2 | 21.2 | 14.2 | 21.8 | 34.1 | 60.7% | 100.0% | 7.43 | 0 |
| missile | salvage | experienced | 8.1 | 7.4 | 5.3 | 7.5 | 11.4 | 100.0% | 100.0% | 1.46 | 0 |
| missile | salvage | new | 16.2 | 15.0 | 9.4 | 14.6 | 25.5 | 88.0% | 100.0% | 5.41 | 0 |
| ICBM | scratch | experienced | 14.8 | 13.4 | 10.1 | 14.1 | 20.2 | 96.2% | 100.0% | 2.65 | 0 |
| ICBM | scratch | new | 28.9 | 26.4 | 18.2 | 27.1 | 41.6 | 34.6% | 100.0% | 9.30 | 0 |
| ICBM | salvage | experienced | 11.4 | 10.4 | 7.8 | 10.9 | 15.7 | 99.6% | 100.0% | 2.09 | 0 |
| ICBM | salvage | new | 22.9 | 21.0 | 13.8 | 21.0 | 34.3 | 64.6% | 100.0% | 7.71 | 0 |
| MIRV | scratch | experienced | 24.6 | 22.3 | 16.8 | 23.4 | 33.1 | 52.6% | 100.0% | 4.87 | 0 |
| MIRV | scratch | new | 47.8 | 43.8 | 30.4 | 46.2 | 70.1 | 1.2% | 98.2% | 16.85 | 18 |
| MIRV | salvage | experienced | 21.0 | 19.2 | 14.3 | 20.1 | 29.0 | 71.9% | 100.0% | 4.25 | 0 |
| MIRV | salvage | new | 42.2 | 38.7 | 26.3 | 39.9 | 63.7 | 5.8% | 99.1% | 15.05 | 9 |

All times are hours since spawn except active hours, which exclude waits and breaks. Mean elapsed and mean active include finishes only. P10, median and P90 use all starts with a common 96-hour cutoff. A percentile stays blank if too few finish. The 24-hour column counts finishes within 24 modeled hours, including short breaks and no overnight gaps. Deaths are per start, including timeouts.

The first scratch warhead takes a median 7.2 hours for the experienced profile and 14.1 for the new profile. The first warhead is made before gathering the rest of the vehicle and pad materials. The scratch missile needs 261 iron ingots in the crafting chain, before tools. A standard launch consumes one Nether Star and a MIRV consumes three. The experienced scratch MIRV spends an average of 5.2 hours hunting Wither Skeletons alone. Only nine minutes are mandatory centrifuge waits in that run.

At 1 kg per head, the experienced scratch missile median falls from 11.3 to 10.5 hours. At 16 TPS with 3 kg it rises to 14.1 hours. This slowdown case stretches all in-game tasks uniformly and leaves breaks unchanged. It is a sensitivity check. Real latency affects tasks differently.

## Reproduce

Run from the repository root. Python alone is sufficient for the saved inputs. The default output is `build/survival`. Each command replaces the generated reports in its own output folder.

```sh
python tests/survival/benchmark.py --snapshot
python tests/survival/test_survival.py
python tests/survival/benchmark.py --snapshot --kg 1 --out build/survival/minimum
python tests/survival/benchmark.py --snapshot --tps 16 --out build/survival/slow
```

To test a new build, follow the repository build instructions, run `python bootstrap.py --test`, then `python tests/survival/benchmark.py` without `--snapshot`. The dedicated-server probe exports the loaded workshop recipes and observes the first machine deadline. The benchmark reads dependent vanilla recipes and unenchanted loot probabilities from that Minecraft version’s server jar. Rebuild after changing recipes. Check the version and inputs before comparing runs.

[Settings](results/settings.json) include the scenario seed, versions and code hashes. [Inputs](results/inputs.json) and [bills](results/bills.json) show dependencies and assembly order. [Summary](results/summary.csv), [minimum payload](results/minimum.csv) and [slow server](results/slow.csv) report minutes. [Individual runs](results/runs.zip) contains the 12,000 baseline rows. The other 24,000 rows can be regenerated with the commands above.

- `*_all_pXX` uses nearest ranks across all starts. Other milestone statistics use linear interpolation over reached milestones. Counts are explicit. `capped_mean` includes unfinished runs at 5,760 minutes and is a lower bound on the uncapped mean.
- `time_*` fields partition elapsed minutes. Summary stage durations are means over successful launches. `active` includes gathering, fights, crafting and recovery. `online` adds furnace and centrifuge waits. `elapsed` also includes breaks. `deaths` and `losses` in the CSV summary are totals.
- Scratch builds require a deployed pad. Salvage requires a receiver, a search and descent, then one recovered engine, frame, guidance unit and canister. The player returns to the existing pad. Firing a silo missile directly is excluded.

## What the estimates assume

The model uses Normal difficulty as its design target. Player experience, travel, hunger and danger are assumptions in [model.py](model.py). More trials reduce sampling noise but cannot verify these assumptions.

- The experienced profile has a median task multiplier of 1.0. New players have 1.52. The per-run log standard deviation is 0.20. Individual tasks also vary. Food gathering takes 2–5 base minutes per 24–42 work minutes. The player takes ten minutes off per two hours online.
- Starter time covers basic tools, shelter and four furnaces. The model charges for armour, picks, portal materials, fuel and Nether travel. It assumes no Looting, trading shortcuts, multiplayer help, automated farms or parallel processing. Machine waits use server ticks. Ore searches have one candidate per five chunks on average and assume an 80% chance for each of its two blocks to be deepslate.
- Work advances in segments of at most five minutes. At base risk, the chance of a hostile encounter is one minus exp(−minutes / 13). Fortress and boss phases increase risk. Each encounter has a 4.6% or 10.5% fatality chance by profile. A return over five minutes or a failed retrieval loses gear. Rebuilding costs 14–32 base minutes plus the unfinished segment. Previously completed segments are treated as banked. This abstracts inventory, item despawn, combat, routes and tool wear.
- There is no player access to future world draws. These are sampled task durations and drops. Real pathfinding, mob AI, hunger bars, biome layouts and server contention are absent. Do not treat an experience multiplier as a measured difference between players.

## Dedicated solo runs

Use a fresh disposable dedicated server per attempt. Get the participant’s consent first. Use Minecraft Java 26.4.1, Fabric Loader 0.20.1, matching Carpet, Normal Survival, default time and mob rules, view and simulation distance 6, no bonus chest and inventory loss on death. Use a random undisclosed world seed. Allow one non-operator. No commands that grant items, change time or teleport, no seed tools, no other players or prebuilt farms. Keep the server running through breaks.

1. After the regular build, run `python tests/survival/timer.py`. Install `build/ashfall/solo-timing.jar` in place of the release server mod on this test server only. Leave Carpet installed.
2. Add `-Ddf.profile=experienced -Ddf.route=missile` before the Java launcher’s `-jar`. Valid profiles are `new` and `experienced`. Routes are `missile`, `icbm` and `mirv`. Use new for a first-time builder and experienced for someone who has already completed the route. Assign scratch or one salvage run in advance.
3. Start empty. Use 3 kg per warhead. Stay in Survival. The timer starts on join and records milestones only after successful mod commands. It checks game mode, difficulty, one participant, empty initial inventory and signs of prior workshop use. It cannot detect every administrative change, seed lookup, cheated item or reused world. Verify compliance manually.
4. The timer stores `solo.json` locally. A mode violation or extra player invalidates the session. Server restarts interrupt the trial. A running record after shutdown is incomplete. Never reuse a report directory. Only collect reviewed, consented JSON summaries. Keep logs, saves, names, addresses and server configuration private.
5. Run `python tests/survival/compare.py <folder>` on a directory of reviewed reports, one JSON file per session. It compares median online times by route, profile and salvage status. It counts excluded records separately. It does not publish data. Report incomplete sessions alongside finishes. Active time is approximate, using movement, view changes and successful commands within 60 seconds. Online time excludes disconnects. Elapsed time includes offline breaks. Compare online time first.

`python tests/survival/timer.py --check` runs an isolated [clock control](results/clock-control.json) using a synthetic Carpet participant. It deliberately switches modes after timing to verify rejection. It measures tick delivery only. No human calibration has been performed.
