# 1.1.6+mc1.21.1 (2026-12-29)

Runtime checks PASS for SHA-256 `2d1865f2f4a23f213ccc3bac2842347f177eb3c25f30e328e18007c67174a447`. 609 controls (605 guarded switches, 4,988 fingerprints, each found
unchanged in the 1.21.1 classes and in the production files of NeoForge 21.1.252). 43 controls are new against 1.1.2.1+mc1.21.1; no other
control was added, removed or changed its default.

What the new switches keep or leave out was compared with the game's own answers, 0 different in every case:

- World generation: 3,527,239 biome answers looked up by column, 245,510 places for frosted fluid, and the tries for jigsaw structures that end at the biome (26 of 27 with
  Lithostitched and YUNG's Cave Biomes).
- Light: 3,485,383 answers of the light sections. Searches for beds, work places and portals: 7,209 chunk columns.
- Data packs: 444,090 dimension checks of selectors, of which 91,220 empty dimensions were left out, and 672,061 of 790,077 creatures spared by conditions that are asked first.
- Starting the game: a second start loaded 20,967 classes ahead with 0 failures, and a third start checked the choice of classes against what the mod loader itself does with them, 0 contradictions. The smaller copies of
  26,123 sprites, and more than 4 million block state answers of the block model index.
- Changing worlds with Iris 1.8.12 and a shader pack, from the Overworld to the Nether, the End and back: 979 finished shader texts, 16 kept textures and 5 block number maps.
- Every helper class of the mod was started once in these tests, so that a class that cannot start is found here and not in a game.

On a server, `vanilla_vertical_gradient_random` steps aside next to SuperChunk, which replaces the same method; `vanilla_chunk_load_marks_once` steps aside next to Bye Pregen.

Dedicated server, NeoForge 21.1.252:

- With nothing but Minecraft, the terrain of the Overworld, the Nether and the End is the same with the new switches on and off.
- With 183 mods, every check of this mod's own on: 3,104,552 comparisons, 0 mismatches. With 183 mods and every switch that ships off
  turned on: 4,381,057 comparisons, 0 mismatches.
- A data pack with 160 creatures and 30 command lines every tick gives the same 25 totals with the four data pack switches on, off, and
  with every answer compared with the game's own.
- Next to SuperChunk, SuperChunk with Distant Horizons, C2ME, Immersive Engineering and YUNG's Cave Biomes the server starts, makes its chunks and stops cleanly.

Client, NeoForge 21.1.252:

- Iris with a shader pack and Create, walking through the Overworld, the Nether and the End and back: first start, which writes the saved files: loads a world, runs 1,000 ticks and stops cleanly; 1,986,036,415 comparisons, 0 mismatches.
- The same walk, second start, which uses the saved shader texts and the saved class list: loads a world, runs 1,000 ticks and stops cleanly; 1,805,574,752 comparisons, 0 mismatches.
- The same walk, third start, with everything taken from the saved files compared with what the game makes itself: loads a world, runs 1,000 ticks and stops cleanly; 1,602,411,325 comparisons, 0 mismatches.
- Iris with a shader pack, Distant Horizons and the usual client test mods: loads a world, runs 600 ticks and stops cleanly; 776,264,028 comparisons, 0 mismatches.
- Embeddium without Iris, every hidden block drawn as shipped and checked: loads a world, runs 600 ticks and stops cleanly; 1,506,792,094 comparisons, 0 mismatches.
- Embeddium, chunk sections made with the hidden block switch off and on (no difference): loads a world, runs 600 ticks and stops cleanly; 1,554,687,339 comparisons, 0 mismatches.
- Moonrise with Moonrise Compats and Immersive Optimization: loads a world, runs 600 ticks and stops cleanly; 43,045,593 comparisons, 0 mismatches.
- JEI without the deferred recipes, leaving and joining the world again: loads a world, runs 600 ticks and stops cleanly; 2,283,004,921 comparisons, 0 mismatches.
- JEI with the deferred recipes, leaving and joining the world again: loads a world, runs 600 ticks and stops cleanly; 2,252,061,432 comparisons, 0 mismatches.
- 209 mods at once, almost every one this port has a switch for (Distant Horizons, JEI, Radium, Embeddium and Supplementaries are in the other clients): loads a world, runs 600 ticks and stops cleanly; 82,916,377 comparisons, 0 mismatches.
- The same mods with every switch off: loads a world, runs 600 ticks and stops cleanly; 0 comparisons, 0 mismatches.
- The same mods with every switch that ships off turned on: loads a world, runs 600 ticks and stops cleanly; 79,658,323 comparisons, 0 mismatches.
- Supplementaries on Embeddium: loads a world, runs 600 ticks and stops cleanly; 496,437,764 comparisons, 0 mismatches.
- Chunks Fade In on Embeddium (two switches step aside there): loads a world, runs 600 ticks and stops cleanly; 55,731,633 comparisons, 0 mismatches.
- A test mod that changes Embeddium's draw list (the draw list cache steps aside): loads a world, runs 600 ticks and stops cleanly; 1,400,391,437 comparisons, 0 mismatches.
- A test mod that changes it later, through MixinExtras (the draw list cache steps aside): loads a world, runs 600 ticks and stops cleanly; 1,131,917,679 comparisons, 0 mismatches.
- JEI shows the same anvil and grindstone recipes with `jei_join_recipe_deferral` on and off, also after leaving and joining the world again.

Static checks: 440 mod files read for patches that cannot run next to this mod, and 90 replaced methods checked for access: nothing found.

These are targeted tests, not a long multiplayer session, and no speed was measured on Minecraft 1.21.1.

# Historical: 1.1.2.1+mc1.21.1 (2026-12-28)

Runtime checks PASS for SHA-256 `6ec480d7a2c1ee5cf05dac375cf7ca34c1be8bff51959b6460ac4fb3746876e3`. A hotfix of 1.1.2+mc1.21.1: one repaired class, one switch removed, no new switch and
no changed default. 566 controls (562 guarded switches, 4,489 fingerprints, each found unchanged in the 1.21.1 classes).

- `simplyswords_incapacitated_lockfree`: reported on CurseForge on 26 December 2026. Simply Swords asks at every swing, block action and
  entity interaction whether the player is stunned, and Minecraft runs that question on the network thread first. When the server changed the
  player's effects at that moment, the check stopped with a ConcurrentModificationException and the player was disconnected. The check
  now starts again when that happens. After four tries it lets the packet through to the server thread, where Simply Swords asks again.
- `punchy_lazy_resource_scans` is no longer part of the mod.

The JAR differs from 1.1.2+mc1.21.1 in 7 files (the repaired class, the settings class and file, the guard table, the mod description, the
credits and the notices) and leaves out the 5 files of the removed switch. The other 2,318 files are the same, byte for byte, so the results of
1.1.2+mc1.21.1 below still apply to them.

Tested on this JAR, on a dedicated server with NeoForge 21.1.252 and Simply Swords 1.70.2. A second thread stands in for the network
thread: it asks Simply Swords' question directly and sends real swing packets while the server adds and removes harmless effects.

| | 1.1.2+mc1.21.1 | Simply Swords without this mod | 1.1.2.1+mc1.21.1 |
| --- | --- | --- | --- |
| Test connections | 20 | 10 | 20 |
| Cut off by the exception | 20 | 10 | 0 |
| Direct questions | 69,173,003 | 8,322,114 | 123,621,196 |
| Direct questions that ended in the exception | 4,218,426 | 2,106,114 | 0 |

- On the repaired version all 600,000 swing packets arrived. A stunned player sent 600,000 more, and none of them became a swing.
- With nothing changing, 2,048 questions (every mix of ten effects, before and after a second stunning effect is registered) got the same answers in all runs.
- With the switch's own comparison on, 46,029,673 answers were compared with the locked check: 0 different.
- A client with 80 mods (Embeddium without Iris, Simply Swords and the usual client test mods) loads a world, runs 600 ticks while effects come and
  go, and stops cleanly: 1,534,120,016 comparisons in all, 281,269 of them on this check, 0 mismatches.

These are targeted tests of the two changes, not a new full round and not a long multiplayer session.

# Historical: 1.1.2+mc1.21.1 (2026-12-11)

Runtime checks PASS for SHA-256 `b2ab89c03756e581a807f503bdaf83acbc6d80b070d3dd596704026301a67699`. Bons and Furious 1.1.2 for NeoForge: the 564 controls of 1.1.0+mc1.21.1, the three
controls of Forge 1.1.1 / 1.1.2 that have a Minecraft 1.21.1 target, the fixes of the bug hunt of 22 November 2026 that apply here,
two compatibility rows for ModernFix 5.28, and records for target builds released since 1.1.0+mc1.21.1. 567 controls
(563 guarded switches, 4,497 fingerprints taken from the 1.21.1 classes); of the 909 controls of
Bons and Furious 1.1.2, 165 are retired on this port, 175 have no author-published Minecraft 1.21.1 NeoForge
target, and 2 new in Forge 1.1.2 are not in this port.

The three new controls, as tested on this jar:
- `vanilla_density_add_scratch` (on by default): with the built-in check, which fills every borrowed array with a marker first,
  270,370 additions were filled with a borrowed array and no element was left unwritten. On the real path a vanilla server filled
  270,370 additions that way, and the blocks and biomes of three dimensions were identical with every control new since 1.0.47
  (this one included) on and off.
- `immersiveengineering_vein_overlap_grid` (on by default; Immersive Engineering 12.4.2-194): with the built-in check, which also runs Immersive
  Engineering's own scan of every vein and compares, 1,348 tests for a crossing vein while a server generated new chunks
  gave the same answer both ways. On the real path 1,348 tests looked at 5,231 veins where the scan
  goes through 102,113. A new world has few veins; the gain grows with the number of veins a world has.
- `distanthorizons_texture_registry_reads` (on by default; Distant Horizons 3.3.3, clients): with the built-in check, which also asks
  Distant Horizons for every answer, the Distant Horizons clients below read 44,183,703 face sets and 4,927 tile counts from the
  published copy, 0 different. Distant Horizons 3.4 replaced this registry; there the switch stands down.

The fixes of that bug hunt, as ported:
- `embeddium_draw_batch_cache`: the check whether another mod has changed Embeddium's fillCommandBuffer now also reads the other
  mods' MixinExtras injectors, which change the method only after that check ran. On a client where the test probe adds such an
  injector (a @WrapOperation in that method), the cache stood down for the session and named it; on the three Embeddium clients
  below the method was found as shipped.
- Version floors of compatibility rows: a placeholder version such as "0.0NONE" counts as unknown.
- `vanilla_density_zero_term_skip` leaves terms that can give NaN or an infinity (a gradient between two equal heights, Tectonic's Invert
  over a range that holds 0, huge noise scales) to the original fill. The test data pack's term still qualifies: 207,362 fills
  compared bit for bit, 0 different; 207,362 taken short on the real path; terrain identical with the switch on and off.
- `formations_structure_biome_first`: the column caches forget a stopped world (both Formations runs hooked the stop listener).
- Conflict rows: next to Vanilla Backport (both of its EntityMixin packages) `mob_tick_dimension_refresh_always_skip`, and next to
  tiefbau `vanilla_noise_column_cache`, step aside, each with one log line. Read in their NeoForge jars; not run.

ModernFix 5.28.0+mc1.21.1: two of its BETA features (architectury_event_dispatch, background_system_info) make the same change as
`architectury_event_dispatch` and `vanilla_system_report_hardware_reuse`. While ModernFix's copy is applied, ours steps aside, so one
copy runs. Read in ModernFix's NeoForge jar; not run.

Target builds released since 1.1.0+mc1.21.1 (checked 2026-12-10 and 12-11): ten switches whose patch is still
correct on a newer build of their target now apply there too (`amendments_idle_sway_packet_skip`, `distanthorizons_join_config_resend`, `distanthorizons_lod_biome_memo`, `distanthorizons_wrapper_air_flag`, `etf_stackless_property_exception`, `fancymenu_internet_probe_interval`, `fancymenu_screen_identity_memo`, `mowziesmobs_elokosa_blank_transform_skip`, `photon_particle_light_pos_reuse`, `supplementaries_sign_ink_sync_filter`; every new fingerprint recorded twice, by a reader of the class
files and by the build's own guard tool, identical); seventeen switches whose work the newer build now does itself
stand down there with a line that says so; the other switches whose target changed stand down there as before.

Also tested on this jar:
- Every one of the 4,497 fingerprints found in the 1.21.1 classes, and in Mojang's production classes.
- Dedicated server with 182 mods at once: boots, generates three dimensions, runs 401 ticks and stops cleanly.
  240 controls applied; 3,076,212 comparisons of the original answer with ours, 0 mismatches. With every
  switch that ships off turned on: 306 applied, 4,122,139 comparisons, 0 mismatches.
- The three controls of 1.1.0 again: `vanilla_density_zero_term_skip` as above; `formations_structure_biome_first` turned on with its check: 618
  attempts checked, none wrong; `distanthorizons_light_section_lock_skip` applies next to Distant Horizons 3.3.3 on a dedicated server; the
  Structurify row of `vanilla_structure_ring_search` applies below Structurify 2.0.36 and steps aside from it.
- The five controls added in 1.0.50: 162,401 flat cache column requests answered from tables and 256 answers compared bit for
  bit, 0 differences; the climate sampler check got its first sampler back (864 climate points match); ForgeEndertech's start
  compared 44 answers and files with the disk, 0 different; next to C2ME 0.4 and SuperChunk 0.6.1 the flat cache switch keeps
  the original code.
- World starts with SuperChunk 0.6.1, Lomka 0.7.0, C2ME 0.4 and SuperChunk 0.6.1 with Distant Horizons 3.3.3: clean.
- TerraBlender saved-layer regression: 510 checks, zero failures. Guard helper regression: 31 cases;
  131,072 exact noise samples; 252 ZIP listings.
- Clients: Iris with a shader pack, Embeddium without Iris (every block `embeddium_hidden_block_skip` would skip drawn as shipped and
  checked: 485,702 blocks, none wrong; 344,642 more next to Supplementaries), the section comparison (278 sections
  meshed with that switch off and on, 0 differences), one client with every client target mod (563
  controls checked), its controls-off twin and an all-switches-on run, Supplementaries on Embeddium, Chunks Fade In 3.0.26 on Embeddium
  (without Distant Horizons, as in 1.1.0+mc1.21.1), and the two probe clients of the draw batch cache. 14,181,798,492 comparisons in all, 0 mismatches.
- Sodium 0.8.13: the standard client mods without Iris load a world, run 600 ticks and stop cleanly. 1,509,908,554 comparisons, 0 mismatches (smoke test).
- Moonrise 0.1.0-beta.15 with Moonrise Compats, Immersive Optimization 0.2.0 and GeckoLib on a client: loads a world, runs
  600 ticks and stops cleanly; `immersiveoptimization_be_priority_front_cache` steps aside next to Moonrise Compats.
- JEI recipe deferral enabled and disabled: identical ordered recipe dumps after a real disconnect and rejoin (3278 anvil and 9717 grindstone recipes).
- Static checks over 439 jars: no crash-class conflicts. Overwrite access audit over 439 jars: 90 overwrites,
  all safe.

These are targeted tests, not comprehensive multiplayer or long-session modpack coverage. No Minecraft 1.21.1 speed benchmark was run for
this release; the measurements in the switch descriptions were taken on Forge 1.20.1.

# Historical: 1.1.0+mc1.21.1 (2026-11-21)

Runtime checks PASS for SHA-256 `91c242fafd0877ccb8091671853a8711b109f3911945e43c734ad843e4042f35`. Bons and Furious 1.1.0 for NeoForge: the 561 controls of 1.0.50.1+mc1.21.1, the three
controls of Forge 1.1.0 that have a Minecraft 1.21.1 target, and the fixes found in the bug hunt of 19 November 2026 that apply here.
564 controls (560 guarded switches, 4,474 fingerprints taken from the 1.21.1 classes); of the
901 controls of Bons and Furious 1.1.0, 163 are retired on this port and 174 have no author-published
Minecraft 1.21.1 NeoForge target.

The three new controls, as tested on this jar:
- `vanilla_density_zero_term_skip` (on by default): vanilla 1.21.1 has no density term multiplied by zero, so a test data pack gave the overworld's
  final density one (a noise multiplied by 0.0). With the built-in check every qualifying fill was also computed the short way
  and compared bit for bit: 207,362 fills, 0 different. On the real path 207,362 fills were taken short, and
  the blocks and biomes of three dimensions were identical with the switch on and off.
- `formations_structure_biome_first` (off by default; Formations 1.0.4 with Formations Nether 1.0.5b and Formations Overworld 1.0.5c): turned
  on with the built-in check, which never skips, 618 placement attempts were followed and 618 of them checked
  when the search returned: no stub outside the predicted column and heights, and none of the 309 attempts the switch
  would have ended early had a biome the structure allows. On the real path 309 of 618 attempts ended
  before the search.
- `distanthorizons_light_section_lock_skip` (off by default; Distant Horizons 3.3.3): turned on next to Distant Horizons on a dedicated server, it
  applies, and the server generates three dimensions and stops cleanly. No client with Distant Horizons ran with it on.

The fixes of that bug hunt, as ported:
- `embeddium_draw_batch_cache` (Embeddium 1.0.15, clients): after every mod's mixins are applied, it checks whether Embeddium's
  DefaultChunkRenderer.fillCommandBuffer is still as shipped; when another mod's mixin changed it, the cache stands down for the
  session with one log line and every fill runs as shipped. On the three Embeddium clients below the check found the method as
  shipped. On a client where the test probe adds a mixin of its own to that method, the cache stood down with that line. Next to
  Chunks Fade In 3.0.26 the cache and `embeddium_shader_source_memo` step aside, each with one log line.
- `forgeendertech_start_config_reads_once`: the start-time copies are dropped when the server has started or stopped, and the server is held only
  weakly. Both all-at-once servers hold ForgeEndertech: after their soak the probe found nothing kept.
- `embeddium_hidden_block_skip`: blocks with a block entity take the stock path.
- Twenty-eight conflict rows: next to Chunks Fade In, Chunk Animator, Structure Essentials, Gensokyo Legacy, History Stages, Better Selective Combat, Raven DnD Origins, Create: Chromeware, Apprentice's Codex, NoBroken, Goety Mastery of Magic, Better Inventory, Barehand Better Combat, Reverie Foundry, Exception Melee Animation, AnvilCraft, Basal, Better Cubic Chunks, JEI Rewired, Auto Hide HUD, Berk Dragon Academy, Witchery, Goldstein Wrench, EnigmaticLegacy+ and Android Optimizer, the switches that change the same
  methods step aside, each with one log line. Rows of that bug hunt for mods without an author-published Minecraft 1.21.1 NeoForge
  build, or whose 1.21.1 build does not change that method, are not part of this port.
- `vanilla_structure_ring_search` and Structurify: Structurify 2.0.36 is the first NeoForge 1.21.1 build whose mixin changes this search
  (53 earlier builds checked). The row now says so: with Structurify 2.0.35 the switch applies,
  with 2.0.36 it steps aside, and in both runs Structurify's mixin applies and a /locate of a village answers.

Also tested on this jar:
- Every one of the 4,474 fingerprints found in the 1.21.1 classes, and in Mojang's production classes. One new method,
  Minecraft's DensityFunctions$Ap2.fillArray, has a reviewed alternate fingerprint for its production instruction layout (the same
  calls, fields, comparisons and constants in the same order).
- Dedicated server with 182 mods at once (Formations 1.0.4 is new among them): boots, generates three dimensions, runs
  401 ticks and stops cleanly. 238 controls applied; 3,055,942 comparisons of the original
  answer with ours, 0 mismatches. With every switch that ships off turned on: 304 applied, 4,102,213
  comparisons, 0 mismatches.
- The five controls added in 1.0.50 on this jar: on a vanilla server 161,562 flat cache column requests were answered from tables
  and 256 answers compared bit for bit with the original evaluation, 0 differences; the climate sampler check got its first
  sampler back and its 864 climate points match a newly made sampler; ForgeEndertech's start compared 44 answers and
  files with the disk, 0 different; next to C2ME 0.4 and SuperChunk 0.6.1 the flat cache switch keeps the original code.
- Every control new since 1.0.47, the three of 1.1.0 included, off versus on: identical block and biome hashes in three dimensions.
- World starts with SuperChunk 0.6.1, Lomka 0.7.0, C2ME 0.4 and SuperChunk 0.6.1 with Distant Horizons 3.3.3: clean.
- TerraBlender saved-layer regression: 510 checks, zero failures. Guard helper regression: 31 cases;
  131,072 exact noise samples; 252 ZIP listings.
- Clients: Iris with a shader pack, Embeddium without Iris (every block `embeddium_hidden_block_skip` would skip drawn as shipped and
  checked: 403,386 blocks, none wrong; 324,873 more next to Supplementaries), the section comparison (283 sections
  meshed with that switch off and on, six rounds, 0 differences), one client with every client target mod (560
  controls checked), its controls-off twin and an all-switches-on run, Supplementaries on Embeddium, Chunks Fade In on Embeddium.
  11,770,830,431 comparisons in all, 0 mismatches.
- Sodium 0.8.13: the standard client mods without Iris load a world, run 600 ticks and stop cleanly. 1,286,118,105 comparisons, 0 mismatches (smoke test).
- Chunks Fade In 3.0.26 on Embeddium: the client loads a world, runs 600 ticks and stops cleanly; 55,012,135 comparisons,
  0 mismatches. This run leaves out Distant Horizons: next to Distant Horizons 3.3.3 one of Chunks Fade In's mixins into Distant Horizons
  fails to apply ("Critical injection failure", chunksfadein_dh.mixins.json), Distant Horizons cannot load its levels, and the game never
  finishes stopping. A run with that pair and every control of this mod off shows the same, so it is a clash of those two mods.
- Moonrise 0.1.0-beta.15 with Moonrise Compats 0.1.0-beta.15+2eae1b1.5, Immersive Optimization 0.2.0 and GeckoLib on a client: loads a
  world, runs 600 ticks and stops cleanly; `immersiveoptimization_be_priority_front_cache` steps aside next to Moonrise Compats.
- JEI recipe deferral enabled and disabled: identical ordered recipe dumps after a real disconnect and rejoin (3278 anvil and 9717 grindstone recipes).
- Static checks over 439 jars: no crash-class conflicts. Overwrite access audit over 439 jars: 90 overwrites,
  all safe.

These are targeted tests, not comprehensive multiplayer or long-session modpack coverage. No Minecraft 1.21.1 speed benchmark was run for
this release.

# Historical: 1.0.50.1+mc1.21.1 (2026-11-19)

Runtime checks PASS for SHA-256 `d75e43df586a30134662a6889f8abb61c7620115eeb29dadf7c2bc719b9f12a1`. A hotfix of 1.0.50+mc1.21.1: the same 561 controls (557 guarded switches) and the same
4,430 fingerprints, no new switch and no changed default. The release JAR differs from 1.0.50+mc1.21.1 in three files: the class of
`embeddium_shader_source_memo`, the version in neoforge.mods.toml and the header line of the default config.

What changed:
- `embeddium_shader_source_memo` (Embeddium 1.0.15, clients): before it keeps the first text of a chunk shader, it lists the mixins merged
  into Embeddium's ShaderLoader. When one of them belongs to another mod, it stands down for the session with one warning line and every
  shader is read as before, that mod's change included. Forge 1.0.50.1 has the same check: there the kept text stopped the game at world
  load next to Luxium: Let there be light, which hooks the loader and gives one shader another text for its water pass. Luxium has no
  NeoForge build, so this port carries the check without the two Luxium conflict rows of the Forge release.

Tested on this jar:
- The three Embeddium clients below (Embeddium alone, the section comparison, Supplementaries on Embeddium) each log
  "embeddium_shader_source_memo applies": this mod's own mixin is the only one merged into Embeddium's ShaderLoader there, and no
  stand-down line appears. No mod in these runs hooks that loader; the stand-down was tested on Forge 1.20.1 with Luxium 2.8.0 and 2.8.4
  and with Chunks Fade In 3.0.25.
- Every one of the 4,430 fingerprints found unchanged in the 1.21.1 classes; production fingerprints unchanged.
- Dedicated server with 181 mods at once: boots, generates three dimensions, runs 401 ticks and stops cleanly.
  237 controls applied; 3,300,278 comparisons of the original answer with ours, 0 mismatches. With every
  switch that ships off turned on: 302 applied, 4,291,797 comparisons, 0 mismatches.
- The five controls added in 1.0.50 on this jar: on a vanilla server 161,442 flat cache column requests were answered from tables
  and 256 answers compared bit for bit with the original evaluation, 0 differences; the climate sampler check got its first
  sampler back and its 864 climate points match a newly made sampler; ForgeEndertech's start compared 44 answers and
  files with the disk, 0 different; next to C2ME 0.4 and SuperChunk 0.6.1 the flat cache switch keeps the original code.
- Every control new since 1.0.47 off versus on: identical block and biome hashes in three dimensions.
- World starts with SuperChunk 0.6.1, Lomka 0.7.0, C2ME 0.4 and SuperChunk 0.6.1 with Distant Horizons 3.3.3: clean.
- TerraBlender saved-layer regression: 510 checks, zero failures. Guard helper regression: 31 cases;
  131,072 exact noise samples; 252 ZIP listings.
- Clients: Iris with a shader pack, Embeddium without Iris (every block `embeddium_hidden_block_skip` would skip drawn as shipped and
  checked: 530,258 blocks, none wrong; 400,339 more next to Supplementaries), the section comparison (278 sections
  meshed with that switch off and on, six rounds, 0 differences), one client with every client target mod (557
  controls checked), its controls-off twin and an all-switches-on run, Supplementaries on Embeddium. 11,415,212,696 comparisons in all, 0 mismatches.
- Sodium 0.8.13: the standard client mods without Iris load a world, run 600 ticks and stop cleanly. 1,611,453,980 comparisons, 0 mismatches (smoke test).
- Moonrise 0.1.0-beta.15 with Moonrise Compats 0.1.0-beta.15+2eae1b1.5, Immersive Optimization 0.2.0 and GeckoLib on a client: loads a
  world, runs 600 ticks and stops cleanly; `immersiveoptimization_be_priority_front_cache` steps aside next to Moonrise Compats.
- JEI recipe deferral enabled and disabled: identical ordered recipe dumps after a real disconnect and rejoin (3278 anvil and 9717 grindstone recipes).
- Static checks over 438 jars: no crash-class conflicts. Overwrite access audit over 438 jars: 90 overwrites,
  all safe.

These are targeted tests, not comprehensive multiplayer or long-session modpack coverage. No Minecraft 1.21.1 speed benchmark was run for
this hotfix.

# Historical: 1.0.50+mc1.21.1 (2026-11-13)

Runtime checks PASS for SHA-256 `f97d47d5d720d9f9622524c50659985cb9b30875713675490360ca701f09d151`. Bons and Furious 1.0.50 for NeoForge: the 556 controls of 1.0.49.2+mc1.21.1, the five
controls of Forge 1.0.50 that have a Minecraft 1.21.1 target, and the fixes found in the bug hunt of 12 and 13 November 2026.
561 controls (557 guarded switches, 4,430 fingerprints taken from the 1.21.1 classes); of the
894 controls of Bons and Furious 1.0.50, 162 are retired on this port and 171 have no author-published
Minecraft 1.21.1 NeoForge target.

The five new controls, as tested on this jar:
- `vanilla_flat_cache_outside_columns`: on a vanilla server 161,666 column requests were answered from 1,990 tables and
  35,468 computed; the built-in check compared 256 answers bit for bit with the original evaluation: 0 differences. Next
  to C2ME 0.4 and SuperChunk 0.6.1 it keeps the original code (their compiled density functions are not on its list of known functions),
  and both servers stop cleanly.
- `vanilla_chunk_climate_sampler_reuse`: vanilla asks each chunk for its climate sampler once (759 samplers made on that server),
  so a check asked one chunk twice: the second request got the first sampler back, and all 864 climate points it sampled match a
  newly made sampler.
- `embeddium_hidden_block_skip` with `fusion_hidden_block_models` (Embeddium 1.0.15): on an Embeddium client every block the switch would
  skip was drawn as shipped and asked for quads without a face, 773,837 blocks (573,611 more next to Supplementaries):
  none had one. In game, every loaded section around the player (283) was meshed with the switch off and on, alternating, six
  rounds: identical meshes (844 section meshes, 0 differences). A full rebuild of those sections took 125.33 ms instead
  of 152.41 ms (median of six, Core Ultra 9 285K with an RTX 4090, 960x540, vanilla resource pack); per pass 744,554 model blocks
  were skipped, 65,916 had a visible face and 3,582 have other models. The test world has no Fusion connected textures, which
  is where the Forge release measured its larger saving.
- `forgeendertech_start_config_reads_once` (ForgeEndertech 12.1.4.0): a dedicated server read 3 config files from disk and
  answered 11 later loads of them from memory while it started; a run that read every load from disk and compared found 0
  differences in 44 answers and files, and so did the server with every target mod (300 compared) and a client
  (332 compared).
- Every control new since 1.0.47, these five included, off versus on: identical block and biome hashes in three dimensions.

Also tested on this jar:
- Every one of the 4,430 fingerprints found in the 1.21.1 classes; production fingerprints unchanged.
- Dedicated server with 181 mods at once (ForgeEndertech 12.1.4.0 is new among them): boots, generates three dimensions, runs
  401 ticks and stops cleanly. 237 controls applied; 3,003,289 comparisons of the original
  answer with ours, 0 mismatches. With every switch that ships off turned on: 302 applied, 4,093,142
  comparisons, 0 mismatches.
- World starts with SuperChunk 0.6.1, Lomka 0.7.0, C2ME 0.4 and SuperChunk 0.6.1 with Distant Horizons 3.3.3: clean.
- TerraBlender saved-layer regression: 510 checks, zero failures. Guard helper regression: 31 cases;
  131,072 exact noise samples; 252 ZIP listings.
- Clients: Iris with a shader pack, Embeddium without Iris, one client with every client target mod (557 controls
  checked), its controls-off twin and an all-switches-on run, Supplementaries on Embeddium. 11,874,288,433 comparisons in all, 0 mismatches.
- Sodium 0.8.13: the standard client mods without Iris load a world, run 600 ticks and stop cleanly. 1,256,055,792 comparisons, 0 mismatches (smoke test).
- Moonrise 0.1.0-beta.15 with Moonrise Compats 0.1.0-beta.15+2eae1b1.5 and Immersive Optimization 0.2.0 on a client: loads a world, runs
  600 ticks and stops cleanly; `immersiveoptimization_be_priority_front_cache` steps aside next to Moonrise Compats, which
  changes the same method. (With the standard client mods of the other runs, Pehkui and Moonrise stop the game at launch by themselves, so this
  run used only those mods and GeckoLib next to this one.)
- JEI recipe deferral enabled and disabled: identical ordered recipe dumps after a real disconnect and rejoin (3278 anvil and 9717 grindstone recipes).
- Static checks over 438 jars: no crash-class conflicts. Overwrite access audit over 438 jars: 90 overwrites,
  all safe.

These are targeted tests, not comprehensive multiplayer or long-session modpack coverage. Apart from the meshing timing above, no Minecraft
1.21.1 speed benchmark was run; the switch descriptions carry no timings.

# Historical: 1.0.49.2+mc1.21.1 (2026-11-11)

Runtime checks PASS for SHA-256 `4927c8b15f801aeecf67746693dc84659c7fabd168b7284591b43550a25ddf23`. A hotfix of 1.0.49+mc1.21.1: the same 556 controls and the same 4,389 fingerprints, with
the fixes of the bug sweeps of 2026-11-10 and 2026-11-11 and no new switch.

What changed:
- Start-up crashes fixed: Moonrise 0.1.0-beta.15 (17 rows) and Afterburner 0.2.6 (one row): the switches whose code those mods replace now step aside
  next to them. SuperChunk 0.6.0 and 0.6.1 with Distant Horizons: distanthorizons_unlocked_byte_stream steps aside for SuperChunk's own copy of the change.
- Memory kept after a world was closed (single player), now released: fluidium_claim_lookup_memo, cataclysm tentacle light, immersive_optimization front
  caches, the four terrain tables (released when the server stops), subtle effects display tick plan, the sky and fog colour tick memos, emf_nbt_tick_memo,
  xaerominimap_hidden_radar_skip.
- client_class_warmup no longer stops when the first world is opened: it runs until 10 seconds after joining, as its description says, and its list
  leaves out the classes it defined itself.
- supplementaries_sign_ink_sync_filter: a capability provider that throws no longer fails inside the chunk packet.
- A config file written before 1.0.41+mc1.21.1 still said radium_experimental_tickets_spawning=true; it is switched off once, with a comment in the file.
- vanilla_block_state_air_flag, and goetydelight_log_scan_lean (ships off), no longer make a dedicated server log "invalid dist" errors for block and
  item classes with client-only methods (the all-switches-on server below logged 31 of them with 1.0.49+mc1.21.1, none now).
- Switches that turned themselves off next to common mods now act: vanilla_inventory_trigger_index (our own accessors and accessor-only mixins no longer
  count), forge_render_layer_memo (Iris's NeoForge hook, Sodium's two mixins, Embeddium's invoker and our Lionfish gate are known; it now acts in every
  client run below), legendary_monsters_shake_scan_presence_gate (the 1.21.1 class name of the zoom entity).

Tested on this jar:
- Every one of the 4,389 fingerprints found unchanged in the 1.21.1 classes; production fingerprints unchanged.
- Dedicated server with 180 mods at once: boots, generates three dimensions, runs 401 ticks and stops cleanly. 234 controls applied;
  3,071,479 comparisons of the original answer with ours, 0 mismatches. With every switch that ships off turned on: 299 applied,
  4,208,827 comparisons, 0 mismatches.
- Every control added since 1.0.47 off versus on: identical block and biome hashes in three dimensions.
- World starts with SuperChunk 0.6.1, Lomka 0.7.0 and SuperChunk 0.6.1 with Distant Horizons 3.3.3: clean.
- TerraBlender saved-layer regression: 510 checks, zero failures. Guard helper regression: 31 cases;
  131,072 exact noise samples; 252 ZIP listings.
- Clients: Iris with a shader pack, Embeddium without Iris, one client with every client target mod (552 controls checked), its
  controls-off twin and an all-switches-on run, Supplementaries on Embeddium. 7,809,383,594 comparisons in all, 0 mismatches.
- Sodium 0.8.13: the standard client mods without Iris load a world, run 600 ticks and stop cleanly. 783,019,356 comparisons, 0 mismatches (smoke test).
- JEI recipe deferral enabled and disabled: identical ordered recipe dumps after a real disconnect and rejoin (3278 anvil and 9717 grindstone recipes).
- Static checks over 437 jars (now also redirects whose targets are written differently): no crash-class conflicts. Overwrite access audit over
  437 jars: 90 overwrites, all safe.

These are targeted tests, not comprehensive multiplayer or long-session modpack coverage. No Minecraft 1.21.1 speed benchmark was run.

# Historical: 1.0.49+mc1.21.1 (2026-11-08)

Runtime checks PASS for SHA-256 `94974453d5084439f0ed5b378ada0fc93495218d8b2ae1a11fad977b2d2dda3c`.
The public source rebuild receipt is published separately and bound to the source archive hash.

- 556 controls: all 260 previous NeoForge controls retained, 296 added; 552 guarded controls and 4,389 fingerprints taken from the 1.21.1 classes. Fingerprints that differ between the development and production game were compared instruction by instruction before being accepted.
- Dedicated server with 180 mods at once, every server-side target of the port: boots, generates three dimensions, runs 401 ticks and stops cleanly. 234 controls applied, each applied control's target classes loaded; 2,811,362 comparisons of the original answer with ours, 0 mismatches. 5 controls stepped aside for another mod's copy of the change.
- The same server with every switch that ships off turned on: 299 controls applied, 4,137,954 comparisons, 0 mismatches.
- Every control added since 1.0.47 off versus on: identical block and biome hashes in three dimensions.
- World starts with SuperChunk 0.6.1 and Lomka 0.7.0 for NeoForge: clean. Both bundle or replace code the controls touch; the controls step aside for them.
- TerraBlender saved-layer regression: 510 checks, zero failures, 19,334,826 block positions.
- Guard helper regression: 31 cases, the full guard table loaded for all 552 guarded controls; 131,072 exact noise samples; 252 ZIP listing comparisons with 6 close/reopen indexes.
- Clients: Iris with a shader pack, Embeddium without Iris, and one client with every client target mod installed except the ones listed below (552 controls checked, its controls-off twin as the third-party baseline, and a run with every switch that ships off turned on; there, chunksending_solo_no_packet_cache runs its real path, since it only chooses between two existing branches of Chunk Sending and has nothing to compare). 6,736,298,069 comparisons in all, 0 mismatches.
- Supplementaries 4.0.2 on a client: its own run on Embeddium, because it refuses Sodium below 0.8.12-beta.1 and the Iris pairing above uses Sodium 0.6.13. It is part of the all-at-once server.
- Sodium 0.8.13, the current build for this game version: the standard client mods without Iris (no control targets Sodium itself) load a world, run 600 ticks and stop cleanly. 1,092,606,616 comparisons, 0 mismatches. This is a smoke test: the Iris controls are written for Iris 1.8.12 with Sodium 0.6.13 and stand aside on other Iris builds.
- JEI recipe deferral enabled and disabled: identical ordered recipe dumps after a real disconnect and rejoin (3278 anvil and 9717 grindstone recipes).
- Static checks over 430 jars: no crash-class conflicts. Overwrite access audit over 430 jars: 90 overwrites, all safe.
- Mods the all-at-once runs leave out, and why: Radium (Create 6 refuses it; Lithium was used), Distant Horizons (a world-generation clash with Celestisynth 1.3.9 that also happens with every control off), JEI (the pinned build is refused by FTB XMod Compat; it has its own tests above), More Relics (needs a newer Relics than the pinned one; tested on its own), Supplementaries on the client (see above), and Macabre on the server (its own server tick handler crashes dedicated servers).

These are targeted tests, not comprehensive multiplayer, every-species or long-session modpack coverage. Forge timings in switch descriptions were measured on Minecraft 1.20.1; no Minecraft 1.21.1 speed benchmark was run.

# Historical: 1.0.47+mc1.21.1 (2026-10-23)

Runtime checks PASS for SHA-256 `4c779d739d16ab8b7b48f28a0a14988946ca37bb4511da1ac441134af5c5c245`.
The public source rebuild receipt is published separately and bound to the source archive hash.

- 260 controls: all 211 previous NeoForge controls retained, 49 added; 256 guarded controls and 2,510 fingerprints.
- Native TerraBlender 4.1.0.8 with Biomes We've Gone 2.6.0: 510 saved-layer regression checks, zero failures, 19,334,826 block positions.
- All 49 additions disabled versus enabled: identical block and biome hashes in three dimensions.
- Guard helper regression: 31 cases, plus full 256-control table loading and an optional audited class with an empty descriptor.
- Active gradient optimization: 131,072 exact noise samples; ZIP listing comparisons: 252, with six close/reopen indexes.
- Additional target tests: 20,012 numeric grammar cases, 2,048 Ars stack operations, 570 Text Animator comparisons and 18 positive/empty/mutated basket queries. All compare original and optimized behavior.
- Each installed MCreator factory receives its expected mixin; 83 Born in Chaos and 39 Luminous entity branches were inspected for their required GeckoLib base type.
- JEI enabled/disabled ordered content matches after a real disconnect/rejoin: 3278 anvil and 9717 grindstone recipes. Two later-plugin marker recipes remain last; cancellation/reset assertions pass.
- Dedicated-server Ben's Sharks goal, listener, hand, feeding and spawn-residency checks pass.
- Embeddium without Iris and Iris with shaders render the test world. Enabled shadow comparisons report zero mismatches. Idle helpers are explicitly unexercised; these are not speed benchmarks.
- Static compatibility and overwrite-access checks pass; counts and per-gate receipts are in the published summary.

Known external combination issue: Celestisynth 1.3.9 with Distant Horizons 3.3.3 can generate Wintereis spikes below the DH world bounds. It was reproduced with every Bons and Furious control disabled. The expanded target behavior test runs without DH; the separate renderer tests include DH. This release does not fix or certify that combination.

These are targeted tests, not comprehensive multiplayer, every-species or long-session modpack coverage. Gradle test is NO-SOURCE; the separate native probes provide behavior checks. No Minecraft 1.21.1 speed claim is inferred from Forge results.

# Historical: 1.0.42+mc1.21.1 (2026-10-15)

Runtime gates PASS for SHA-256
`d3a821e635caafb90d05fa9f09b2f40ff350d47a6fc3172a2690a8ad4e84ad98`.
The release artifact is SHA-256
`ddc72a3ebb4954debb3440641e03470f7fadb486a23bd9661fd34a79fb387555`.
It adds only the JEI copyright and MIT permission notice: all 927 entries of
the runtime-tested artifact, including every class and configuration, are
byte-identical. It was rebuilt and passed fingerprint and naming checks.
The separate release receipt binds the final public source archive hash to
its independent rebuild; archive hashes are not embedded in the archive itself.

- Build and fingerprint verification pass; Gradle test has no source tests. Separate
  production-runtime probes provide the behavior evidence below.
- 3,072 direct goal comparisons (2,068 positive), 1,280 selector comparisons including
  live-target preemption and intermediate ticks; 24 Sharks mob layouts/19 merged groups.
- 52 guarded listener guardian-target comparisons, 3 Barracuda feeding comparisons,
  4 server hand-state and 2 client animation checks. Delayed/nested work matches on/off.
- Spawn preparation/repeat/restart passes with unchanged forced chunks and terrain;
  a distant preloaded chunk stays resident while its cow receives zero ticks over 101
  server ticks with vanilla spawn radius 0.
- JEI ordered content matches on/off: 662 anvil and 1,449 grindstone; with two late-plugin
  marker recipes 664/1,449. Actual disconnect/reopen observes 2 starts/1 stop/2 completions
  and unchanged recipe dumps. Cancellation/reset assertions pass.
- Embeddium 1,361,428,793 and Iris 1,412,298,376 shadow checks, zero mismatches.
  Idle helpers remain explicitly unexercised; these are not performance benchmarks.
- Static compatibility: 489 jars, zero unreadable/crash-class hits; access audit: 490 jars,
  88 overwrites, zero unsafe access verdicts. Static rules do not replace runtime tests.
- Isolated source snapshot rebuild with build cache disabled is byte-identical.

Not a comprehensive modpack, multiplayer, long-session, or every-species gameplay test.
No performance claim from Forge 1.20.1 is reused. Previous release evidence follows as
historical context, not evidence for this candidate's changed code.

# Historical: 1.0.41+mc1.21.1 (2026-10-12)

**PASS** for `bons_and_furious-neoforge-1.0.41+mc1.21.1.jar`, SHA-256
`5e271402cca9eae0fa640e1a5a79fa6b8954da2f37e70ef072af787d23181a5f`.

Built on the published 1.0.39+mc1.21.1 with what Forge 1.0.40 and 1.0.41 changed: `frame_pacing` queues its FPS
limiter call for the display update, so no method of this mod is on the stack while the limiter waits (the game
handles clicks and key presses during that wait), and `radium_experimental_tickets_spawning` ships off.
`valkyrien_packets_server_thread` (Forge 1.0.40) is not ported: Valkyrien Skies has no 1.21.1 build. Evidence is in
`../evidence/port-1.0.41/`.

| Check | Result |
| --- | --- |
| Build | The unchanged 1.0.39+mc1.21.1 source rebuilds to the published JAR byte for byte; this JAR differs from it in 4 entries (the two frame pacing classes, the default properties and the version) and adds 1 class |
| Static checks | Guards (Gradle build), name audit, crash-class check over 488 jars and access check over 489 jars: the same result as 1.0.39+mc1.21.1, no crash class |
| Dedicated server, base game | Terrain of every dimension and every probed switch decision equal to 1.0.39+mc1.21.1, apart from the Radium switch, now off |
| Dedicated server with Radium 0.13.1 | 1.0.39+mc1.21.1 switches Radium's experimental spawning on (14 of Radium's mixins); 1.0.41+mc1.21.1 leaves it off (none) and says so in one log line; with the key set to `true` it switches it on as before; the terrain is equal in all three |
| Frame pacing, title screen | With 1.0.41+mc1.21.1, 39 of 40 key presses were handled during the limiter wait (a frame with no time left skips the wait) and none of the 40 had a method of this mod on its stack; with 1.0.39+mc1.21.1, 40 of 40 handled during the wait had one. The wait now runs under `RenderSystem.replayQueue`, `flipFrame` and `Window.updateDisplay`. One limiter call per frame and "T: 60" in both |
| A key handler that throws during the wait | 1.0.39+mc1.21.1: the crash report's stack trace runs through our method `bonspure$beforeDisplay`; 1.0.41+mc1.21.1: no method of this mod in it (the report names the mod only in its list of installed mods) |
| Frame timing | Title screen (menu cap 60, vsync off): 1.0.39+mc1.21.1 59.7-59.8 FPS, p99 17.6-17.7 ms; 1.0.41+mc1.21.1 59.6 FPS, p99 17.6-17.7 ms. In a world at a 120 FPS cap: 118.0-118.1 and 117.8-118.2 FPS, p99 9.5-9.7 and 9.6-9.8 ms |
| Embeddium client without Iris or Sodium, 76 mods, shadow | World rendered; 1,704,070,326 shadow comparisons, 0 mismatches |
| Iris and Sodium client with Complementary shaders, 78 mods, shadow | World rendered; 1,518,042,481 shadow comparisons, 0 mismatches |

These are dedicated-server runs and client runs; a singleplayer world runs the same server code. The rest of this
file is the qualification of 1.0.39+mc1.21.1 and earlier, which this build otherwise equals.

# Hotfix 1.0.39+mc1.21.1 (2026-10-10)

**PASS** for `bons_and_furious-neoforge-1.0.39+mc1.21.1.jar`, SHA-256
`0fdf2fb35e7791e1216fbb26605b12e0be0ccf1f9858f2950044189fbb1958ea`.

One change, the same as Forge 1.0.39: `vanilla_chunk_palette_direct_nbt` leaves chunk sections that another mod keeps
in its own block storage to the regular writer. Bye Pregen keeps chunks that are still being generated in its own
storage and writes them itself; 1.0.38+mc1.21.1 asked that storage for a step it refuses, so those chunks were not
saved whenever they reached the regular writer. Evidence is in `../evidence/hotfix-1.0.39/`.

| Check | Result |
| --- | --- |
| Build | The unchanged 1.0.38+mc1.21.1 source rebuilds to the published JAR byte for byte; the hotfix JAR differs from it only in 4 entries: the switch's class and its nested record, and the version text |
| Reproduced | 1.0.38+mc1.21.1 with Bye Pregen 1.1.3.1 and a mod that listens for chunk saves: 3,214 failed chunk saves; only 113 of 1,741 chunks reached the disk |
| Not affected by default | 1.0.38+mc1.21.1 with Bye Pregen alone: its own chunk saver stays on, no failed save |
| Workaround | The same mods with `vanilla_chunk_palette_direct_nbt=false`: no failed save, all 1,741 chunks saved |
| Fixed | Hotfix with Bye Pregen and the chunk-save listener: no failed save, all 1,741 chunks saved, one log line for Bye Pregen's storage; the terrain of every dimension equals 1.0.38+mc1.21.1 |
| Without Bye Pregen | Hotfix and 1.0.38+mc1.21.1 give identical terrain and identical decisions for every probed switch |
| Static checks | Guards (Gradle build), name audit, crash-class check over 488 jars and access check over 489 jars: the same result as 1.0.38+mc1.21.1, no crashing kind |
| Client | The Embeddium client without Iris (76 mods) loaded a world and rendered it; 919,326,310 shadow comparisons, 0 mismatches |

These are dedicated-server runs and one client run; a singleplayer world runs the same server code. The rest of this
file is the qualification of 1.0.38+mc1.21.1, which this hotfix otherwise equals.

# Qualification (2026-10-10)

**PASS** for `bons_and_furious-neoforge-1.0.38+mc1.21.1.jar`.

SHA-256: `e5b600a0008c1abadb81e99182873072d8fd0afddca403e4e44e8adcb3edaec9` (1,630,806 bytes)

Tested with Minecraft 1.21.1, NeoForge 21.1.252 and Temurin Java 21.0.12.1. The same packaged JAR was used in all
16 production runs below and in the 3 Sable runs. The development probe is a separate mod
and is absent from the release JAR. Evidence is in `../evidence/qualification.json` in the source bundle.

The JAR was built and every run took place on one test PC (AMD Ryzen 9 3900X, RTX 3080); each stage receipt in the qualification
receipt names it. This version brings the port to Bons and Furious 1.0.38: the switches Forge 1.0.36 added, Forge
1.0.38's MixinSquared cancellation check, and the fix for Sable (below). Compared with the published 1.0.35+mc1.21.1
(SHA-256 `9c846abbf874ee01…`), the JAR adds 144 entries (the new switches' mixins, helpers and
mixin configurations), changes 39 (the guard classes, the groups whose Forge 1.0.36 changes were merged,
`META-INF/neoforge.mods.toml`, the default properties, the guard table, the notices and the credits) and removes none;
every other entry is byte-identical (`../evidence/jar-diff-1036.json`).

It was reconciled with the frozen Forge 1.0.36 release (SHA-256 `96ec1b62d1c109cf6e24326ca4f1f50d4ee77d4ed715751bcad204ee17adf88c`) and with Forge
1.0.38 (SHA-256 `4e78bd0684f99cdbda8cf060e52e00f1196eba07057610f44e677748d5c0cba6`), which has the same switches and defaults plus the cancellation
check this port carries: every one of their 306 controls is accounted
for in PORT-COVERAGE.md, and every switch this port ships has the Forge release's default value.

| Check | Result |
| --- | --- |
| Gradle build and pinned guard verification | Pass: 201 guarded switches, 1,726 method/class-shape checks, 311 guarded mixins (315 mixin classes in all), 65 foreign mixins cancelled where a switch replaces them, 68 foreign patches stepped aside for |
| Original Forge and NeoForge name audits | Both pass; a deliberately wrong mod ID is rejected |
| Static mixin signature audit | 553 checks over 315 mixin classes; the 3 known raw-class gaps are Embeddium's runtime-added methods, verified in its client run |
| Production fingerprints (installed 21.1.252 server and client jars) | No guard differs; 41 guard entries with reviewed layout variants (below) |
| Mixin crash-class sweep over 488 mod jars, Sable 2.0.6 and Create Aeronautics 1.3.2 included | No crash class: 25 overlaps, all allowed (lower-priority overwrites, stand-downs) or overwrite warnings. Differences from 1.0.35+mc1.21.1: 2 rows, all naming this version's new or changed switches and all allowed; the published 1.0.35+mc1.21.1 shows the Sable crash class, this JAR does not |
| Overwrite access audit over 489 mod jars (the Biolith crash class) | 88 overwrites; none is narrower than another mod's access transformer |
| MixinSquared canceller census over 488 mod jars | 1 foreign canceller (`GAMixinCanceller`); none names a mixin that a switch here changes |
| Fields added to record classes | 9 instance fields on 4 record types, all transient: none is visible to Gson (4,496 records known in the tested mods and game jars); the same fields as 1.0.35+mc1.21.1 |
| Sable 2.0.6 + Storage Drawers 13.11.4, dedicated server | Starts and runs; one line says `storagedrawers_count_sync_holders` leaves Sable's `PlayerList.broadcast` alone (the published 1.0.35+mc1.21.1 stops here) |
| Create Aeronautics 1.3.2 stack (Sable, Create 6.0.10) + Storage Drawers, dedicated server with the probe | Starts and runs; the same single line; probe passed |
| The reported case: Create Aeronautics + Storage Drawers in singleplayer | World loads and runs; drawer count updates and block events go through Sable's broadcast; every scripted command succeeded |
| Production dedicated server, base game, switches on vs off | Identical blocks and biome hashes across 3,670,016 blocks in the Overworld, Nether and End |
| Production server, 56 target mods without C2ME and Dynamic Trees (TerraBlender, Oh The Biomes We've Gone and others), on vs off | Identical blocks and biome hashes in all three dimensions |
| Base-game server, shadow mode, 1,200-tick scripted soak | Pass; 0 shadow mismatches |
| Server with 60 optional target mods incl. C2ME, shadow, 1,200-tick soak | Pass; 0 shadow mismatches; the C2ME step-asides logged as designed |
| Server with 57 target mods without C2ME, shadow, 2,400-tick soak | Pass; 0 shadow mismatches |
| Production server with ServerCore 1.5.19 | Starts and runs; `vanilla_spawn_gate_visibility_memo` steps aside because ServerCore redirects the same call |
| Production server with Generator Accelerator 1.6.2 | Starts and runs; the switches whose methods Generator Accelerator overwrites step aside; `terrain_final_density_reuse` stands down at its hook on the same NoiseChunk call; terrain identical with the switches on and off. Generator Accelerator stopped by itself in 2 of 4 runs (below) |
| Production server with Bye Pregen 1.1.3.0 | Starts and runs; the terrain switches keep working next to it, and `vanilla_climate_last_result_weak` steps aside because Bye Pregen keeps its own search state in the same field; terrain identical with the switches on and off |
| Production Iris client, 76 mods, Complementary Reimagined r5.9.3, shadow, 600 world ticks with scripted entities (glowing on and off, Cataclysm bosses), drawers and block entities | World loaded and rendered with shaders; 0 shadow mismatches |
| Production Embeddium client without Iris or Sodium, 74 mods, shadow, 600 world ticks | World loaded and rendered; 0 shadow mismatches |
| Production Iris client with Accelerated Rendering 1.0.14 and shaders, 77 mods, shadow, 600 world ticks | World and text rendered with shaders; 0 shadow mismatches |
| Production Iris client with Jaden's Nether Expansion 2.4.1 and Aquaculture 2.7.21, 80 mods, shadow, their custom-rendered items in the hotbar | World loaded and rendered; 0 shadow mismatches |
| Mob class warm-up (`vanilla_mob_class_warmup`) | Applied in all 12 runs with the switches on: 1,290 to 3,020 classes loaded and linked per run in 306 to 1,305 ms on a background thread; no WARN or ERROR line on its thread; absent in the 4 runs with every switch off |
| Distant Horizons join fix (`distanthorizons_join_config_resend`) | Applied in all 4 client runs; singleplayer is left alone as designed (no resend) |
| GeckoLib easing and Iris vertex outputs | Hashes identical to the qualified 1.0.27 port |
| JEI tooltip words (differential test on this JAR) | 200,000 random strings: the helper gives the same words in the same order as JEI 19.51's own split, and the same text as Minecraft's formatting removal |
| Target coverage | Every guarded switch obtains an APPLY decision in at least one production run, the 34 new ones included |

## New in this version

- Forge 1.0.36 added 51 switches: 34 are ported here, on by default as in Forge;
  13 were retired because their 1.21.1 target changed or was fixed upstream, and
  4 target mods have no NeoForge 1.21.1 build. PORT-COVERAGE.md gives every reason. The ported
  ones cover L_Ender's Cataclysm 3.33 (attack-area and beam scans, leg solvers, coral swimming checks, the Monstrous
  Helm scan, boss block breaking, idle animations, pose-hand events, shield layer poses and two client leaks), Lionfish
  API 3.1 models (part lists, animator transforms), item renderers built once per item for Aquaculture and Jaden's
  Nether Expansion, Distant Horizons 3.3.3 (LOD output streams, tint neighbour lookups), Entity Model Features 3.3.9
  (variable defaults, anger map), and Minecraft itself: the entity outline pass while nothing is outlined, chunk saving
  (block state codecs, biome codec, palettes), inventory advancement triggers, entity selectors by type and by tag,
  terrain noise columns, cells and corners, the climate search, basalt columns, the nearest-structure search and the
  structure template cache.
- Sable 2.0.6 (the physics library of Create Aeronautics): with Storage Drawers installed, every port since
  1.0.30+mc1.21.1 stopped while a world started, because Mixin refused our `PlayerList.broadcast` hook inside Sable's
  replacement of that method. The hook now runs at a higher priority and steps aside, with one log line, when another
  mod replaces the method; Sable's method stays as it ships.
- From Forge 1.0.38: a switch that changes another mod's mixin steps aside, with one log line, when a third mod cancels
  that mixin through MixinSquared, instead of stopping the game at start.
- A mod whose own patch cannot be checked is now left as it ships: the switch that would replace that patch steps
  aside and nothing of that mod is cancelled.
- Forge 1.0.36's changes to existing switches are merged (entity selector type index, terrain, beardifier bounds).

## In-game shadow comparisons

With a switch's `-Dbons_and_furious.<name>.shadow=true` property set, its helper also computes the original answer
for every call and counts disagreements. Totals over the shadow runs (all mismatches 0):

| Helper (package) | Comparisons |
| --- | ---: |
| BlockStateAirFlag (mesh_air) | 1,577,776,913 |
| AdjacentFaceSkip (dh_loader) | 596,452,146 |
| TintColumns (distanthorizons_tint) | 537,419,408 |
| BiomeBlendMemo (distanthorizons) | 460,147,163 |
| WrapperAirFlag (dh_loader) | 266,354,376 |
| NamespaceRuleMemo (terrablender) | 229,738,611 |
| LodBiomeMemo (distanthorizons) | 149,905,617 |
| AquiferCandidates (worldgen_aquifer) | 114,733,021 |
| TagIds (tag_ids) | 76,323,100 |
| BeardifierBounds (worldgen_beardifier_bounds) | 39,026,688 |
| LazyNamespaceRules (terrablender) | 28,867,081 |
| WeakLastResult (climate_last_result) | 20,983,582 |
| TickingChunkMemo (chunk_tick) | 12,967,138 |
| PooledStringIndex (dh_loader) | 7,721,912 |
| SpawnGate (spawn_gate) | 1,755,105 |
| TickerGate (ticker_gate) | 1,552,874 |
| GoalFlags (vanilla_goal_flags) | 1,478,464 |
| PaletteDirectNbt (vanilla_chunk_codecs) | 1,355,693 |
| SingleTypeTest (datapack_selectors) | 891,627 |
| TagIndex (datapack_selectors) | 869,753 |
| SeaLifeWaterlogged (state_memo) | 690,009 |
| CuriosTagKeys (curios_tooltip) | 613,296 |
| StructureTemplateHits (vanilla_structure_templates) | 572,752 |
| BlockScans (vanilla_entity) | 561,083 |
| ArtifactsTickOrder (artifacts) | 381,572 |
| EmptyBeardifiers (beardifier) | 283,392 |
| GameEventRegistries (vanilla_game_events) | 231,930 |
| LionfishFluidWalk (fluidwalk_c2) | 225,758 |
| PartEntityCollisions (radium_fixes) | 185,235 |
| SpriteFrameTimes (embeddium_sprites) | 142,682 |
| ColumnCellFill (vanilla_cellfill) | 110,515 |
| ListenerIndex (vanilla_inventory_index) | 84,618 |
| StateCodecMemo (vanilla_chunk_codecs) | 70,990 |
| QuadSortKeys (dh_loader) | 55,558 |
| StripFormatting (vanilla_text) | 29,092 |
| DrawBatchCache (embeddium_draw) | 26,584 |
| LionfishModelParts (lionfish_models) | 25,005 |
| CataclysmPoseHand (cataclysm_client) | 22,140 |
| CitadelPoseHand (cataclysm_client) | 22,140 |
| MergedDraws (embeddium_draw) | 21,874 |
| UnlockedOutputStream (distanthorizons_streams) | 17,256 |
| CountLabels (storagedrawers) | 11,979 |
| EntityClassCounts (crittersandcompanions_c2) | 11,908 |
| EmptyShoulderSkip (mutantmonsters_c2) | 8,326 |
| ShieldLayerPose (cataclysm_client) | 7,775 |
| CornerShare (vanilla_corner_table) | 4,850 |
| QuadKeySort (embeddium_sorting) | 4,489 |
| BasaltGuards (basalt_guards) | 3,871 |
| OutlineSkip (vanilla_outline_skip) | 3,813 |
| LongJumpPicks (vanilla_long_jump) | 3,391 |
| ClipFast (vanilla_raycast) | 3,234 |
| DhSqlScriptLookup (module_resources) | 2,964 |
| DuplicateGroups (almostunified) | 2,464 |
| ItemRendererReuse (item_renderers) | 2,204 |
| MergeCandidates (vanilla_item_merge) | 1,207 |
| SelectorPrefilter (datapack_selectors) | 1,132 |
| CheckMemo (structurify_c2) | 636 |
| SunBurnOrder (mob_sunburn) | 303 |
| BiomeCodecMemo (vanilla_chunk_codecs) | 176 |
| TurtleEggSearch (vanilla_search) | 63 |
| ColumnSummary (terrain) | 60 |
| RepellentSearch (vanilla_search) | 17 |
| BackgroundGrams (jei_search) | 4 |
| SortKeys (jei_search) | 4 |

Total: 4,130,768,623 comparisons, 0 mismatches.

10 helpers had no work in any run, although their mods were installed: nothing in the scripted scenes reached
their code. They are BakeLocations, CubeBakeMemo, CucumberTileDispatch, EmptyFilters, FramedMaps, RedPandaGate, SearchReplay, SortedConnections, SpawnerPresence, StructureRing. Their switches are guarded and applied where installed, and rest
on static and code-comparison evidence.

## Reviewed fingerprint variants

The production (Mojang) and NeoForm development versions of these methods have equivalent code with different
return, branch, temporary-local or constant-pool layouts. Their bytecode was inspected and one extra fingerprint is
accepted for each (41 guard entries in all): `Aquifer$NoiseBasedAquifer.calculatePressure`, `Aquifer$NoiseBasedAquifer.computeSubstance`, `BasaltColumnsFeature.canPlaceAt`, `BlockEntityWithoutLevelRenderer.renderByItem`, `BlockPos$3.computeNext`, `ByteBufferBuilder$Result.close`, `ClassInstanceMultiMap.iterator`, `Climate$Parameter.distance`, `CubicSampler.gaussianSampleVec3`, `EntityGetter.getNearestEntity`, `EntityLookup.add`, `EntitySelectorOptions.lambda$bootStrap$46`, `EuclideanGameEventListenerRegistry.visitInRangeListeners`, `InventoryChangeTrigger$TriggerInstance$Slots.matches`, `InventoryChangeTrigger$TriggerInstance.matches`, `LongJumpToPreferredBlock.getJumpCandidate`, `LongJumpToRandomPos.pickCandidate`, `MapItemSavedData.tickCarriedBy`, `Mth.clampedLerp`, `NbtOps$NbtRecordBuilder.build`, `NoiseChunk$CacheAllInCell.compute`, `NoiseChunk$CacheOnce.fillArray`, `NoiseChunk$FlatCache.compute`, `NoiseChunk$NoiseInterpolator.compute`, `NoiseChunk$NoiseInterpolator.fillArray`, `NoiseChunk.wrapNew`, `PiglinSpecificSensor.isValidRepellent`, `Shapes.create`, `SimpleCriterionTrigger.trigger`, `SingleValuePalette.idFor`, `StateHolder.lambda$codec$2`, `StructureTemplateManager.save`, `VertexBuffer.upload`. The comparisons are in
`../evidence/variant-review/`, `../evidence/*-bytecode-diff.txt` and, for the methods new in this version,
`../evidence/round6-prod-variants-bytecode-diff.txt` and `../evidence/round6-worldgen-prod-fingerprints.json`.

## Crash fixes checked in production

- Sable with Storage Drawers: see the table (server, server with the whole Create Aeronautics stack, and the reported
  singleplayer case); the crash-class sweep shows the published 1.0.35+mc1.21.1's refusal and none for this JAR.
- Dragon Mounts Remastered: checked in game on 1.0.34+mc1.21.1; the record fields involved are unchanged.
- Generator Accelerator, Accelerated Rendering with Iris, Embeddium without Iris, Bye Pregen and ServerCore: the fixes
  of the earlier ports stay in place, and their runs above pass again with this JAR.

## Integration decisions

- The published 1.0.35+mc1.21.1 is the starting point. The Forge 1.0.35 to 1.0.36 changes were merged in Mojang names;
  the files with no counterpart in the port were ported by comparing the 1.20.1 and 1.21.1 target code. The Forge
  sources were not changed.
- In all: 205 controls ported, 55 retired on 1.21.1,
  46 without a 1.21.1 NeoForge build of their mod (PORT-COVERAGE.md gives each reason).
- `vanilla_structure_ring_search` steps aside next to Structurify 2.0.42, whose own mixin wraps the same search loop:
  it applied in 5 runs without Structurify and stepped aside in 7 runs with it.
- `citadel_pose_hand_events` skips Citadel's event only while nothing listens to it: the two listeners the Forge
  version recognises (Alex's Caves, Alex's Mobs) have no NeoForge 1.21.1 build.
- `vanilla_climate_last_result_weak` steps aside next to Bye Pregen 1.1.3.0. A first build of this version replaced the
  climate search field that Bye Pregen also uses, and its Bye Pregen run stopped at the first chunk; this JAR yields to
  Bye Pregen's mixin, and all runs above were made again with it.

## Limits and unrelated upstream messages

These are smoke tests, deterministic on/off comparisons and in-game shadow comparisons. They do not establish every
gameplay path, every option combination, long-session stability or a speed improvement.

- The switches new in this version were ported by comparing the 1.20.1 and 1.21.1 target code. Their in-game checks
  here are that every guarded switch applies with its target installed, that shadow modes report no mismatch where the
  scenes reach them, and that the terrain stays identical. Their 1.20.1 measurements are not repeated on 1.21.1.
- `distanthorizons_join_config_resend` acts only when a client joins a dedicated server. These client runs are
  singleplayer, so on 1.21.1 the hook was shown to apply and to leave singleplayer alone.
- Dragon Mounts Remastered was run in game with 1.0.34+mc1.21.1, not again with this JAR.
- Switches without a shadow mode rest on the 1.20.1 proofs, the 1.21.1 code comparisons made for the port, the terrain
  comparisons, the differential test and clean in-game behaviour.
- The Collections Of Optimizations step-aside rules are kept; no build of that mod exists for 1.21.1 NeoForge to test
  them against.
- Generator Accelerator 1.6.2 stopped generating chunks by itself in 2 of the 4 runs with it
  here (spawn preparation never finished and nothing was logged until the time limit); the earlier ports' tests showed
  the same with Generator Accelerator alone. The Generator Accelerator results above come from the runs that completed.
- The scripted client scene summons hostile mobs next to a survival player; they killed the probe player in
  3 of 4 client runs. The probe, its checks and the shadow comparisons
  ran to the end in every run.
- The optional test setups show upstream warnings that also appear with the switches off, as in earlier versions.

## Test environment

All runtime tests used isolated, disposable game instances and worlds created for this qualification.
