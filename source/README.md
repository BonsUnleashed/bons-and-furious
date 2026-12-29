# Bons and Furious for Minecraft 1.21.1 / NeoForge

This is Bons and Furious 1.1.6 for Minecraft 1.21.1 and NeoForge. The mod ID is `bons_and_furious`, the version is `1.1.6+mc1.21.1`, and it requires Java 21 and NeoForge 21.1.252 or newer. Minecraft is restricted to exactly 1.21.1. The tested loader is 21.1.252; later loaders are not automatically qualified.

1.1.6+mc1.21.1 builds on the published 1.1.2.1+mc1.21.1: the same controls, and 43 of the 70 controls that the Forge releases 1.1.2 to 1.1.6 added. Every one was written again against its Minecraft 1.21.1 target and has fingerprints taken from the 1.21.1 classes. 10 have nothing to do here, because NeoForge or the 1.21.1 build of the mod already does the work, and 17 belong to mods without an author-published Minecraft 1.21.1 NeoForge build. `ambientsounds_biome_match_cache` takes over its repair from Forge 1.1.3: an answer is kept only as long as the biome's tags are the same set. `create_idle_behaviour_tick_skip` steps aside next to StellarCreateOptimization 1.0.3 or newer, which makes a broader form of the same change. No default changed and no switch was removed. All new switches ship on. No newer builds of the target mods were checked for this version.

1.1.2.1+mc1.21.1 is a hotfix of 1.1.2+mc1.21.1. `simplyswords_incapacitated_lockfree` answers the question Simply Swords asks at every swing, block action and entity interaction: does this player have an effect that stops them? Minecraft asks it on the network thread first, and the old version stopped with a ConcurrentModificationException when the server changed the player's effects at that moment, which disconnected the player. The check now starts again when the effects change under it. After four such tries it lets the packet through to the server thread, where Simply Swords asks again and nothing can change in between. The switch `punchy_lazy_resource_scans` is no longer part of the mod. No new switch, no changed default.

1.1.2+mc1.21.1 builds on the published 1.1.0+mc1.21.1: the same controls, and the three controls of Forge 1.1.1 / 1.1.2 that have a Minecraft 1.21.1 target: additions in the terrain graph borrow their work array instead of allocating it; Immersive Engineering's test for a crossing mineral vein asks a grid of the veins near the new chunk instead of every vein of the dimension; Distant Horizons looks up LOD textures in a published copy instead of waiting for the registry's lock. It also carries the fixes of the 2026-11-22 bug sweep that apply to this port (the check that another mod has changed a method a switch replays now also sees MixinExtras injectors; placeholder versions such as "0.0NONE" count as unknown for the compatibility rows' version floors; the zero-term switch leaves terms that can give NaN or an infinity to the original fill; the Formations column caches forget a stopped world), compatibility rows for Vanilla Backport, tiefbau and ModernFix 5.28 (two of its BETA features make the same change as a switch of ours), and records for target builds released since 1.1.0+mc1.21.1: switches whose patch is still correct on a newer build apply there too, and switches whose work the newer build now does itself say so when they stand down. The other three controls of Forge 1.1.1 have no 1.21.1 target or nothing to do there, and the two controls new in Forge 1.1.2 are not in this port (PORT-COVERAGE.md).

1.1.0+mc1.21.1 builds on the published 1.0.50.1+mc1.21.1: the same controls, the three controls of Forge 1.1.0 that have a Minecraft 1.21.1 target (a density term multiplied by zero is computed only where it can change the sum; Distant Horizons' light sections without their thread-check lock, off by default; Formations structures that look at their biome before they search for a place, off by default), and the fixes of the 2026-11-19 bug sweep that apply to this port: the Embeddium draw batch cache stands down when another mod changes the fill it replays (Chunks Fade In advances its fade there), ForgeEndertech's start-time copies are dropped once the server has started or stopped, walled-in blocks with a block entity keep Embeddium's model step, the Structurify row of the structure ring search starts at Structurify 2.0.36 (the first build that hooks that search), and compatibility rows for other mods whose code a switch would skip. The other four controls of Forge 1.1.0 have no 1.21.1 target or nothing to do there (PORT-COVERAGE.md).

1.0.50.1+mc1.21.1 is a hotfix of 1.0.50+mc1.21.1: the same controls and no new switch. Before `embeddium_shader_source_memo` keeps the first text of a shader, it lists the mixins merged into Embeddium's shader loader; when one of them is another mod's, the switch stands down for the session with one log line and every shader is read as before. This is the fix of the Forge 1.0.50.1 release, where the old memo stopped the game at world load next to Luxium: Let there be light (a Forge 1.20.1 mod without a NeoForge build).

1.0.50+mc1.21.1 builds on the published 1.0.49.2+mc1.21.1: the same controls, the fixes of the 2026-11-12 bug sweep, and the five controls of Forge 1.0.50 that have a Minecraft 1.21.1 target (one climate sampler per chunk, flat caches that remember columns outside their chunk, Embeddium's hidden block skip with Fusion's models, ForgeEndertech's config files read once per server start). The other four controls of Forge 1.0.50 have no 1.21.1 target or nothing to do there (PORT-COVERAGE.md).

1.0.49.2+mc1.21.1 is a hotfix of 1.0.49+mc1.21.1: the same controls, with the fixes of two bug sweeps (memory kept after a world was closed, a start-up crash next to Moonrise, Afterburner or SuperChunk with Distant Horizons, switches that turned themselves off next to common mods, an old config line that kept a switch on after its default became off) and no new switch.

The 1.0.49 port builds on the published 1.0.47 port and adds 296 controls from the Forge releases through 1.0.49, each adapted to the actual 1.21.1 target and given fingerprints taken from the 1.21.1 classes. See PORT-COVERAGE.md for every Forge control and QUALIFICATION.md for what was tested.

Historical baseline: 1.0.41 builds on the published 1.0.39+mc1.21.1 (SHA-256
`0fdf2fb35e7791e1216fbb26605b12e0be0ccf1f9858f2950044189fbb1958ea`) and adds what Forge 1.0.40 and 1.0.41 changed, taken
from the Forge 1.0.41 release (SHA-256 `6106736007d8ac7811d54e21f7182f7da846ec186c2b136e1504c8e989c42c46`), which
includes 1.0.40. 1.0.39+mc1.21.1 was 1.0.38+mc1.21.1 with the one fix of the Forge 1.0.39 release. 1.0.38+mc1.21.1
built on the published 1.0.35+mc1.21.1 (SHA-256
`9c846abbf874ee01a7df2500b13363737afa4faa81f1800c6f0ca23275ce481a`) and added what 1.0.36 changed on Forge 1.20.1,
taken from the Forge 1.0.36 release (SHA-256
`96ec1b62d1c109cf6e24326ca4f1f50d4ee77d4ed715751bcad204ee17adf88c`), and the one change of the Forge 1.0.38 release
(SHA-256 `4e78bd0684f99cdbda8cf060e52e00f1196eba07057610f44e677748d5c0cba6`), which has the same switches. The earlier
ports are the qualified 1.0.27 port (`1.0.27+mc1.21.1`, SHA-256
`04d25a1bbed6f8d3eb40e8c5de71195f0847d886db37b48459c4d6818147ab82`), 1.0.30+mc1.21.1, which added what 1.0.28 to
1.0.30 added, 1.0.33+mc1.21.1, which added what 1.0.31 to 1.0.33 added, 1.0.34+mc1.21.1 and 1.0.35+mc1.21.1, which
added what 1.0.34 and 1.0.35 changed. This port has its own artifact name and does not replace the Forge 1.20.1
release.

## Install

Put `bons_and_furious-neoforge-1.1.6+mc1.21.1.jar` in the `mods` folder of a Minecraft 1.21.1 NeoForge instance.
Optional target mods are not required; their patches only apply when the relevant targets and method fingerprints
match. MixinSquared is bundled; NeoForge supplies MixinExtras.

The first launch creates `config/bons_and_furious.properties`. Set a switch to `false` and restart to disable it.
Existing JVM disable flags remain supported. Client rendering patches only run on clients. The same JAR works on
dedicated servers, where client-only target mods should not be installed.

## Coverage and compatibility

The port ships **609 controls**: 605 guarded switches, three legacy mixin controls and the Scorched function fix. Bons and Furious 1.1.6 for Forge has 975 controls; 174 were retired during porting because the target changed or already does the work, and 192 have no matching target build. [PORT-COVERAGE.md](PORT-COVERAGE.md) accounts for all of them. No NeoForge control was removed in this version.

Of the 121 switches that 1.0.28 to 1.0.30 added, 83 are ported, 28 are retired (most because the 1.21.1 build of the
target already does it: Create 6.0.10, NeoForge's background SavedData writes, Minecraft 1.21.1's own network flush
batching, and others) and 10 have no 1.21.1 target. Of the five that 1.0.31 to 1.0.33 added, four are ported: the
three JEI start-up switches (`jei_brewing_lookup`, `jei_tooltip_words`, `jei_hidden_menu_sync`, adapted to JEI 19.51)
and `vanilla_climate_sample_xz_parts`. `forge_custom_payload_heap_copy` is retired: Minecraft 1.21.1 decodes custom
payloads before that code, so there is nothing to copy. The one control that 1.0.34 added,
`distanthorizons_join_config_resend`, is ported, and so is the one that 1.0.35 added, `vanilla_mob_class_warmup`.
Of the 51 that 1.0.36 added, 34 are ported, 13 are retired (their 1.21.1 target changed or was fixed upstream) and
4 have no 1.21.1 target (Rats, Alex's Caves, Alex's Mobs and Timeless and Classics Zero have no NeoForge 1.21.1
build by their authors). The one control that 1.0.40 added, `valkyrien_packets_server_thread`, has no 1.21.1 target
either: Valkyrien Skies has no Minecraft 1.21.1 build. 1.0.37 to 1.0.39 and 1.0.41 added none.

Nine crash fixes are included; the newest is described under 1.0.39+mc1.21.1 below, the two before it under 1.0.38+mc1.21.1. `oculus_entity_vertex_reuse` (Iris) runs at priority 999 so Accelerated Rendering's
offset changes apply to it (1.0.27+mc1.21.1 crashes with Accelerated Rendering and Iris). `vanilla_model_bone_lookup`
stands down inside a mod's own overwrite of that method (Embeddium without Iris). A switch that replaces another mod's
mixin steps aside while a third mod refines that mixin through MixinSquared. `terrain_final_density_reuse` overwrites
`MarkerOrMarked.mapAll` at priority 499, so Bye Pregen's injector into that method is accepted and both run.
`vanilla_climate_rtree_flat_bounds` declares its overwrite of `Climate.RTree.Node.distance` public, as Biolith (also
bundled in Quark) needs. New in 1.0.33+mc1.21.1: Generator Accelerator 1.6.2 replaces `Beardifier.compute` and
`Climate.Sampler.sample`; `vanilla_beardifier_influence_bounds` and `vanilla_climate_sample_xz_parts` step aside for it
(1.0.30+mc1.21.1 and 1.0.30.1+mc1.21.1 stop at the first world load next to it).

Also new in 1.0.33+mc1.21.1: `terrain_density_memo`, `terrain_final_density_reuse` and `vanilla_noise_wrap_presize`
check at start-up whether another mod hooks the NoiseChunk calls they prepare, and stand down if one does (C2ME's
density-function compiler does); and `distanthorizons_sql_script_lookup_index` is active again, after a version check
kept it off in 1.0.30+mc1.21.1 and 1.0.30.1+mc1.21.1.

New in 1.0.34+mc1.21.1, from the Forge 1.0.34 release:
- `distanthorizons_join_config_resend` (client): when a client joins a server, Distant Horizons 3.3.3 drops the
  server's reply to its session config if the reply arrives before its message threads exist, and then never asks the
  server for distant terrain. The client now sends the config again once those threads exist. Singleplayer is not
  affected.
- The fields our switches add to record classes (`TagKey`, `Climate.Sampler`, TerraBlender's surface rules and
  Fusion's connection keys) are transient, so Gson skips them. Before, with Dragon Mounts Remastered and a data-pack
  dragon breed, joining a world stopped at 0 %.
- `distanthorizons_world_change_biome_reset` no longer loads Distant Horizons classes while a world starts.
- A switch that also needs a second mod stays off quietly when that mod is not installed, instead of reporting a
  changed method.
- `embeddium_weighted_pick_table` skips its change, instead of failing, where another mod has replaced those methods.
- Hostile Villages' pending chunk queue is emptied when the server stops, and checks that read another mod's classes
  now catch every error, so a class that cannot load on a dedicated server can no longer stop it.

New in 1.0.35+mc1.21.1, from the Forge 1.0.35 release:
- `vanilla_mob_class_warmup` (both sides; it acts wherever a server runs, including the singleplayer world's own
  server): the first time each kind of mob spawns in a session, the server thread loads and checks that mob's classes
  and the classes of its behaviour, and when night falls many kinds spawn for the first time within seconds. Once a
  server has started, a background thread now loads and links those classes ahead of time: the entity classes the
  registered entity types create, mod classes built on Minecraft's goal, behaviour, sensor, navigation and control
  types, and Minecraft's own entity and path-finding classes. Nothing is created and no static initializer runs.
  The effect on the first night's lag spikes was measured on Forge 1.20.1; this port was checked for correctness, and
  the timing was not repeated on 1.21.1.

New in 1.0.38+mc1.21.1, from the Forge 1.0.36 and 1.0.38 releases:
- 34 of the 51 switches Forge 1.0.36 added, on by default as in Forge: L_Ender's Cataclysm 3.33 (attack-area and
  beam scans, leg solvers, coral swimming checks, the Monstrous Helm scan, boss block breaking, idle animations,
  pose-hand events, shield layer poses and two client leaks), Lionfish API 3.1 models, item renderers built once per
  item for Aquaculture and Jaden's Nether Expansion, Distant Horizons 3.3.3 (LOD output streams, tint lookups), Entity
  Model Features 3.3.9, and Minecraft's entity outline pass, chunk saving, inventory advancement triggers, entity
  selectors by type and by tag, terrain noise columns, the climate search, basalt columns, the nearest-structure
  search and the structure template cache. Their 1.20.1 measurements are not repeated for this port.
- Sable 2.0.6 (Create Aeronautics' physics library) with Storage Drawers: every port since 1.0.30+mc1.21.1 stopped while
  a world started, because Mixin refused our `PlayerList.broadcast` hook inside Sable's replacement of that method.
  `storagedrawers_count_sync_holders` now runs at a higher priority and steps aside, with one log line, when another
  mod replaces the method; Sable's method stays as it ships.
- From Forge 1.0.38: a switch that changes another mod's mixin steps aside, with one log line, when a third mod cancels
  that mixin through MixinSquared, instead of stopping the game at start.
- A mod whose own patch cannot be checked is now left as it ships: the switch that would replace that patch steps
  aside, and nothing of that mod is cancelled.
- `citadel_pose_hand_events` skips Citadel's pose-hand event only while nothing listens to it (the two listeners the
  Forge version recognises, Alex's Caves and Alex's Mobs, have no NeoForge 1.21.1 build).

New in 1.0.39+mc1.21.1, the same fix as Forge 1.0.39:
- `vanilla_chunk_palette_direct_nbt` leaves chunk sections that another mod keeps in its own block storage to the
  regular writer. Bye Pregen 1.1.3.1 keeps chunks that are still being generated that way. When its own chunk saver
  is off (it turns itself off when another mod listens for chunk saves), 1.0.38+mc1.21.1 did not save those
  chunks: the log shows `Failed to save chunk` with `UnsupportedOperationException`, and NeoForge writes a report
  for each one, which made stopping the server slow. With Bye Pregen's own saver on, it was not affected.

New in 1.0.41+mc1.21.1, from the Forge 1.0.40 and 1.0.41 releases:
- `frame_pacing` queues its one FPS limiter call for the display update, which runs it just before the buffer swap,
  instead of making the call from its own method. Minecraft handles mouse clicks and key presses while the limiter
  waits, so a crash in a menu click or key press had a Bons and Furious method in its stack trace even when another
  mod or a data pack caused it. Now no method of this mod is on that stack. The pacing itself is unchanged: one
  limiter call per frame, before the swap.
- `radium_experimental_tickets_spawning` is off by default, as in Forge 1.0.40. It switches on Radium's experimental
  mob-cap count, which walks the entity sections lazily; on Forge 1.20.1 that walk crashed a server ("this.wrapped"
  is null) when another mod moved players off the server thread. A config file written by an earlier version keeps
  its value; set the key to `false` there to follow the new default.
- `valkyrien_packets_server_thread`, new in Forge 1.0.40, is not ported (see above).

The Oculus-prefixed switches target Iris. The tested Iris pairing is Iris 1.8.12 with Sodium 0.6.13. Embeddium 1.0.15
is tested separately; do not combine Embeddium with Sodium/Iris. Embeddium owns model bone lookup when installed.
Native Lithium owns block-entity state and POI indexing when installed. The Radium compatibility paths apply to
Radium 0.13.1, not native Lithium.

Switches that step aside on purpose, because another mod replaces the same code:
- with C2ME 0.4 (`0.4.0-alpha.0.122+1.21.1`, the reviewed build): `vanilla_ticking_chunk_memo`,
  `worldgen_empty_beardifier_marker`, `terrablender_lazy_namespace_rules`, `vanilla_aquifer_candidate_cache` and
  `vanilla_beardifier_influence_bounds` (C2ME's vanilla worldgen module overwrites Beardifier.compute), and
  `vanilla_noise_column_cell_fill` and `vanilla_noise_corner_share` (its density-function compiler rewrites the
  NoiseChunk cell and slice code);
- with Radium 0.13.1 at its defaults: `vanilla_long_jump_weighted_pick` and `vanilla_raycast_fluid_none`; with its
  optional modules on: `vanilla_game_event_registry_lookup`, `vanilla_item_merge_candidates`;
- with native Lithium's game-event dispatch: `vanilla_game_event_registry_lookup`;
- with ServerCore 1.5.19, which redirects the same call in `ServerChunkCache.tickChunks`: `vanilla_spawn_gate_visibility_memo`;
- with Generator Accelerator 1.6.2, which replaces the same methods: `vanilla_beardifier_influence_bounds`,
  `vanilla_climate_sample_xz_parts`, `vanilla_noise_column_summary`, `vanilla_noise_column_cell_fill`,
  `vanilla_noise_corner_share` and `vanilla_structure_template_hits`;
- with Structurify 2.0.42, whose own mixin wraps the same search loop: `vanilla_structure_ring_search`;
- with Bye Pregen 1.1.3.0, whose climate search keeps its own state in the same field: `vanilla_climate_last_result_weak`;
- with any mod that hooks the same NoiseChunk calls (C2ME 0.4's density-function compiler, Generator Accelerator's
  final-density hook): `terrain_density_memo`, `terrain_final_density_reuse` and `vanilla_noise_wrap_presize`, each
  for the call that mod hooks;
- `worldgen_empty_beardifier_marker` also steps aside when any other mod adds code to Beardifier;
- `vanilla_raycast_fluid_none` steps aside when any other mixin is merged into `BlockGetter.clip`.

Distant Horizons direct reads stay disabled when C2ME's replacement chunk IO is active. Restoring ModernFix's
stronghold cache still respects its user options. `artifacts_living_tick_order` keeps Artifacts' own order when
Accessories is installed, and with Curios 9.5.1 rests on one documented assumption (see PORT-COVERAGE.md).
`pipez_empty_filter_fast_path` covers item and fluid pipes; gas pipes keep Pipez's own check.

The foreign-patch coordination mechanism reads NeoForge's `[[mixins]]` metadata, including side lists and
`requiredMods`. Its Collections Of Optimizations rules are retained for matching declared mixins; no 1.21.1 NeoForge
build of that mod exists to test them against. Missing, changed or unknown targets stay unpatched.

Exact dependency versions, authors, licenses and hashes are in [upstream-credits.json](upstream-credits.json). They
describe development targets, including targets inspected and then retired, not required installation lists.

## Validation

See [QUALIFICATION.md](QUALIFICATION.md) and the accompanying qualification receipt for the exact tested artifact and
runtime results. The checks cover production server loading, optional mod integrations, in-world client rendering,
deterministic enabled/disabled comparisons and in-game shadow comparisons. They are not a comprehensive modpack or
long-session test. No 1.20.1 performance claim is reused for this port.

## Build

Use Python 3.11+ and a Java 21 JDK:

```text
python fetch_targets.py
gradlew.bat build
```

On Unix, use `./gradlew build`. The wrapper pins Gradle 9.2.1 and the build pins ModDevGradle 2.0.148 and NeoForge
21.1.252. The first build needs network access. `fetch_targets.py` verifies publisher SHA-1 values from
`targets.lock.json` and extracts nested compile targets. It writes into sibling `targets` and `targets-nested`
directories. It does not install those mods into a game.

`build` checks all fingerprints against the pinned targets and refuses a stale guard table. Do not refresh fingerprints
merely to silence a mismatch: review the target's behavior first. Explicitly reviewed alternate
fingerprints cover equivalent NeoForm development and Mojang production instruction layouts.
No wildcard hashes are accepted.

The output is in `build/libs/`. `src/probe` is a separate qualification mod; `gradlew.bat probeJar` builds it
separately. It is excluded from the release JAR. The archive order, timestamps and compression are deterministic.

License: GPL-3.0-only; see [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). Optional target JARs, Minecraft, shader
packs, game worlds and local account data are not included in the source archive.
