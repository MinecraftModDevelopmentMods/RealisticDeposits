# Changelog

## 0.10.0.110021

- Add intrusion-related copper stockworks and sediment-hosted copper horizons
  using Base Metals' existing copper ore. Base Metals remains optional.
- Plan 200–600 ore blocks for small finds and 3,000–9,000 for large targets,
  with a 20% large-candidate chance before geological and terrain fitting.
- Keep 25% background copper through one shared hybrid policy, not a separate
  reduction for each copper style. Disabling both definitions restores ordinary
  copper generation.
- Fit enabled natural rocks exactly when Mineralogy strata are active; do not
  replace decorative blocks or fall back when the required hosts are absent.
- Add copper-only stepped starter workings that avoid planned ore and can reach
  multiple zones in a large find. New compact starters are checked and built
  completely inside one fresh chunk; unsafe layouts are skipped as a whole.
- Add read-only copper previews and `/realisticdeposits locate copper`.
- Plan new Copper finds one chunk at a time. Stockwork ribbons and sedimentary
  beds stop in unsuitable rock. Existing Copper worlds keep their saved
  placement algorithm, including when exploring further.
- Bound Copper-only starter searches and share read-only terrain predictions
  without reducing ore budgets. Capture the new workings revision only in new
  rules; retain earlier captured planners and saved layouts.
- Require the public OreSpawn 4.1.8.110021 release for shared natural-terrain
  prediction, with an exact file and checksum pin.
- Capture copper geometry in new-world profiles. Leave older profiles, generated
  chunks, previous deposit rules and saved mines unchanged.

## 0.9.0.110021 (local candidate)

- Add `/realisticdeposits locate [type|any] [radius]` for nearby recorded mine
  entrances and separately labelled deposit predictions. Searches are bounded,
  cancellable and read-only: no chunk generation, profile edits or changed ore
  generation. Saved entrance coordinates do not promise an intact doorway.
- Tune Mineralogy's new natural formations through Realistic Strata, including
  alkaline complexes, granite contacts, serpentinite, barren pipes and quartz
  veins, and parent- and climate-dependent weathering.
- Recognise enabled natural formation hosts without treating building pieces
  as ore hosts or relaxing marble-only lapis and schist-only emerald rules.
- Keep ore budgets, source policies, existing profiles and saved mines unchanged.
- Use OreSpawn 4.1.7's natural formation contract. This section describes the
  earlier local candidate, not a separate published release.

## 0.8.0.110021

- Use Realistic Strata by default for fresh Overworlds with Mineralogy.
  Players and packs can still keep the original strata or choose another template.
- Let inland basins and occasional volcanic provinces form under vanilla biomes.
  Favour limestone and chalk over salt on the open shelf.
- Show vein quartz in selected gold fractures and kimberlite in diamond pipes
  when Realistic Strata is selected and the updated Mineralogy rocks are installed.
- Leave existing profiles, saved mines and ordinary ore rules alone.

## 0.7.0.110021

- Keep more ordinary coal, iron and lapis between major finds in fresh worlds.
- Route new diamond starter workings around the pipe wall without changing
  the pipe or river placer rewards.
- Search nearby natural marble when a lapis site fails to fit.
- Give rich and large emerald sites a bounded search for suitable positions,
  without changing their ore budgets or ordinary emerald generation.
- Keep gold, saved ore rules, existing chunks and saved mine layouts unchanged.

## 0.6.0.110021

Beta for Minecraft 1.10.2.

- Require MMD OreSpawn 4.1.6.110021 or newer in the 4.x line.
- Add rare emerald pockets in mountain-belt geology, with natural schist
  when Mineralogy strata are active and natural vanilla stone otherwise.
- Keep all ordinary emerald generation by default, with vanilla drops,
  Fortune and Silk Touch.
- Small emerald finds contain 25–60 planned ore blocks. Rare larger finds
  can contain 70–120 across more pockets. A thin pale-rock trace helps you
  follow the trend between pockets without turning it into an ore seam.
- Keep a single short crosscut at small finds. Larger finds can have
  linked galleries leading to multiple pockets. Only build an entrance
  where the whole route is safe, without cutting into the emeralds.
- Add exceptional emerald mines with 260–420 planned ore blocks in four or
  five zones. Starter workings can expose two pockets, with pale rock traces
  to follow into unworked zones. Small and rich finds keep their previous layouts.
  Existing worlds and mine layouts are unchanged.

## 0.5.0.110021

Alpha for Minecraft 1.10.2.

- Add compact lapis lenses with pinching edges and connected richer pockets.
  Keep 15% ordinary background lapis, with native drops and Fortune behaviour.
- Fit lenses into natural marble when Mineralogy strata are active. Use natural
  vanilla stone variants otherwise, without adding rocks or replacing terrain.
- Attempt gradual entrances and short workings at suitable lapis districts,
  leaving most of the deposit available to mine.
- Keep lapis settings in a separate catalogue. Existing worlds retain their
  captured rules, background supply and saved workings; no retrogen is added.
- Add lapis previews, an isolated testing launch and packaged generation checks.

## 0.4.0.110021

Beta for Minecraft 1.10.2.

- Add steep gold veins with branches, pinching sections and richer ore shoots.
  Keep 15% ordinary background gold and leave existing iron, coal and diamond
  layouts unchanged.
- Use suitable existing rocks when Mineralogy strata are active, or natural
  vanilla stone otherwise. Add no quartz carrier rock or terrain replacement.
- Add linked river pockets of gold-bearing gravel. Mining leaves spent gravel
  and has a one-in-four nugget chance, with Fortune increasing successful drops.
  Silk Touch and falling preserve the rich block.
- Attempt safe gradual workings at goldfields. Leave river placers untouched
  and preserve previously saved mine plans.
- Keep gold settings in their own catalogue. Existing world profiles and
  terrain do not gain gold rules or lose background gold automatically.
- Add gold previews and separate packaged-server and manual-testing profiles.
- Require OreSpawn 4.1.5.110021 so Mesa's extra gold follows the same background
  controls as ordinary gold, without changing saved settings or existing chunks.

## 0.3.0.110021

Beta for Minecraft 1.10.2.

- Add rare, irregular diamond pipes and linked river placers. Keep the existing
  iron and coal deposit shapes and ore settings.
- Add diamond-bearing gravel with a vanilla gravel background and subtle mineral
  flecks. Mining leaves ordinary gravel and has a 1-in-16 diamond chance; Fortune
  increases successful drops. Silk Touch and falling preserve the rich block.
- Keep diamond settings in their own catalogue. Preserve existing world profiles,
  background generation and terrain rather than adding new rules to old saves.
- Keep 15% ordinary background diamonds and the 1-in-16 gravel roll. Tune pipes
  to supply most diamonds, with river pockets as an occasional bonus.
- Honour explicit world-rule switches even when their catalogue default is off.
- Add separate diamond previews, packaged-server checks and an isolated test launch.
- Attempt abandoned workings at every new iron formation, coalfield and diamond
  pipe where safe. Stepped access tunnels lead to short underground crosscuts;
  river placers stay untouched. Keep existing world settings and opt-outs unchanged.
- Let workings pass through the natural rock blocks declared by Mineralogy's
  OreSpawn profile, without confusing rock-definition names with block names.
- Replace long ladder shafts in new workings with winding stair runs, level
  turning landings, timber supports and entrance guardrails. Keep already saved
  mine layouts intact, including their unfinished sections.

## 0.2.0.110021

Beta for Minecraft 1.10.2.

- Add large coalfields with two to four thin beds, shared folds and faults,
  gradual thinning and local rock partings. Keep 15% background coal for early
  play and retain vanilla coal drops and Fortune behaviour.
- Fit coal beds to suitable existing sedimentary rocks when Mineralogy geology
  is active. Use plain stone otherwise, without adding rocks or enabling
  terrain replacement. Keep granite, diorite, andesite and unsuitable hosts out.
- Keep the coal catalogue separate from iron. Preserve existing settings,
  world profiles, legacy coal layers and previously generated terrain.
- Require OreSpawn 4.1.4.110021 so coal replaces only the intended rock variants.
  Download and check the release automatically.

- Add optional abandoned workings to deposits: a surface shaft, ladder access,
  short seam-following galleries, timber supports, broken rails, cobwebs and
  small rubble piles. Mines are off by default, with a separate chance for each
  deposit definition.
- Keep mine layouts stable through reloads and later exploration. Protect old
  chunks, and finish only the unbuilt sections of an already accepted plan.
- Skip unsafe sites and leave obstructions sealed rather than cutting into
  liquids or another structure. Mines do not reroll deposit selection or
  produce item drops while carving.
- Add a separate Eclipse mine-testing profile without changing ordinary saves
  or configuration.

## 0.1.1.110021

- Let pack authors define deposits in JSON, starting with a supplied iron
  formation. Other resources can be added through custom definitions.
- Add deterministic, chunk-order-independent region selection and a large,
  folded stratiform iron district with irregular splays, subparallel lenses,
  short fault gaps and offsets, and sparse halo clues suitable for long-lived
  mine and rail networks.
- Add status, reload and preview commands plus a read-only Forge configuration
  screen.
- Require OreSpawn 4.1.3.110021, including its fixes for imported placement
  rules, hybrid/replacement limits and the Ore Sources editor.
  Download and map the release automatically, checking its official checksum.
- Generate each deposit consistently across chunk boundaries, without
  changing chunks that have already been generated.
- Add massive-and-rare, centre-geome and per-block rock-family alignment.
- Add additive, hybrid and replacement interaction policies. The experimental
  iron district retains 15% background generation for early-game supply.
- Add packaged-server checks for all interaction policies, legacy imports,
  saved overrides, reloads and chunks generated later.
- Add biome filters and clear warnings when a definition needs unavailable
  geology. Keep structural configuration changes pending until restart.
- Add the Realistic Deposits action to OreSpawn's World Settings screen.
- Keep generation limited to new chunks; the major-district experiment adds no
  retrogen or existing-world rewrite.
- Add automated builds, CodeQL, wrapper checks and a guarded release action.
  Build and checksum the jars before publishing the same files to Maven,
  CurseForge and GitHub. CurseForge releases remain marked as alpha.

## 0.1.0.110021

- Establish the first runnable Forge 1.10.2 alpha, with catalog validation,
  deterministic deposit planning and diagnostic commands.
