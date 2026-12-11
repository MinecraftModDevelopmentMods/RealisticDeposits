# Copper deposits

Version 0.10 adds copper to Realistic Deposits when Base Metals is
installed. It generates `basemetals:copper_ore`, not a new block or a second kind
of copper. Existing drops, smelting, tools and recipes remain Base Metals' own.
Mineralogy is optional.

## What to look for

Intrusion-related finds form irregular veins and stockwork ribbons in mountain
belts and volcanic arcs. With physical strata, the centre must fit natural
granite or diorite. Mineralisation can extend through suitable natural andesite,
basalt, hornfels and vein quartz nearby.

Sediment-hosted finds form uneven, roughly parallel horizons in sedimentary
basins, coastal shelves and arid basins. With physical strata, they require a
sandstone and shale/siltstone relationship, rather than treating every
sedimentary rock as an interchangeable copper host. Sandstone must be its
natural raw form, not cut or smooth sandstone.

These are simplified geological settings, not surface-biome promises. Search
underground at Y8–96. Deposits need at least eight blocks of natural cover.
Neither style depends on rare serpentinite or weathering materials.

Without physical strata, natural vanilla stone, granite, diorite and andesite
provide a simplified host setting; natural sandstone can also host the
sedimentary style. Missing or disabled suitable hosts in **active** strata do
not trigger this fallback. Original Strata lacks the necessary mountain/basin
classification, so it does not acquire guessed geological copper deposits.

## Size and workings

A small candidate plans 200–600 ore blocks. A large candidate plans 3,000–9,000
across several ribbons or horizons. The large roll is 20% **before** host
fitting: this is not a promise that one in five realised mines is large.

New revision-3 rules apportion the target along the strike of the find. A
stockwork branches into separate ribbons; sediment-hosted copper follows
roughly parallel beds. In mapped Mineralogy strata, the mineralised core is
richer and the ends get leaner; the overall target stays the same. Each
chunk checks its own positions against natural
host rock and cover. A ribbon can pinch out at a contact: a 3,000-block target
is not a guarantee of 3,000 mineable blocks. Caves, structures and existing ore
can reduce the yield further. The generator never makes up a shortfall by
replacing protected blocks. Captured revisions 1 and 2 retain their older
whole-body fitting and exact ore coordinates, including in unexplored chunks.

Where safe, copper gets stepped abandoned access and a short worked section
beside the ore. Large starter layouts must expose more than one planned zone.
They do not excavate the whole deposit or remove planned copper. New starters
fit inside one fresh chunk, with a fixed preferred chunk chosen from predicted
terrain. Alternatives can be tried inside that chunk, but the whole route must
pass actual terrain and reachable-ore checks before any of it is built. Water,
structures, infested stone, existing chunks and other unsafe blocks can leave
workings absent without cancelling the copper deposit. Earlier captured copper
rules and saved multi-chunk workings are not automatically converted.

## Background copper and configuration

Fresh defaults use the existing hybrid policy and retain 25% of ordinary
copper generation. Both styles share that policy; the background is not
quartered twice. Packs can use the existing additive/replacement controls.
The redistribution measurements apply to the default classified geology and
the ordinary vanilla-host fallback. An intentionally hostless profile or
unclassified Original Strata cannot fit these deposits, while its chosen
hybrid policy still retains only the configured background fraction. Packs
using those modes should select additive copper if they want ordinary supply
without a geological replacement; the mod does not override that policy.
When Base Metals copper is absent, neither a copper generator nor its
background controller is registered. Disabling both copper definitions leaves
ordinary copper generation alone.

The catalogue is `config/realisticdeposits/deposits/copper.json`. Defaults are
copied only when the file is absent. If the installation already has a
revision-2 catalogue, fresh worlds using that file will still capture revision
2. Updating the mod does not overwrite a pack's catalogue or a world's saved
rules. Shape settings include ore budgets, strike
lengths, widths, large chance, surface cover and candidate density.
`candidate_sites` is the number of deterministic attempts within an eight-chunk
region, **not** a count of guaranteed mines. In revision 3 the two regional
limits bound qualifying anchors in seed order; the rest of each body is not
sampled to determine its priority. In earlier revisions `maximum_fitted_sites`
bounds accepted finds in a region, so extra attempts can help a poor fit without
stacking every successful candidate in already favourable ground. Capped
searches spread their early attempts across the region. Optional
`maximum_fit_attempts` bounds the expensive full-body fits after the cheap
geological-anchor check. Neither limit downgrades a large find or increases
an individual ore budget. Optional
`unstratified_candidate_sites` lets the much more permissive vanilla-host case
use fewer attempts. A barren site does not get a different rock type or a new
tier roll.

Geometry, density and source-policy changes require a restart. New worlds
capture their own definitions and algorithm revision. Older worlds do not gain
copper rules automatically, even in later-explored chunks; there is no retrogen
or automatic migration. Earlier captured copper revisions also retain their
original positions and saved mine layouts.

New defaults capture `workings_revision: 2` alongside `compact_workings: true`.
This bounds Copper-only starter searches and caches relative stair footprints.
Omitting the revision (or using 1) retains the previous compact planner for
that captured rule. Neither setting changes Copper's ore positions or budgets.
The complete route still needs safe terrain and actual reachable ore faces;
an unsafe starter is skipped without cancelling the deposit.

## Operator diagnostics

`/realisticdeposits locate copper` searches for recorded entrances and separately
labelled, unverified deposit predictions. It is read-only and requires operator
permission. Use a smaller radius if a broad search reaches a resource guard.

`/realisticdeposits preview <regionX> <regionZ> realisticdeposits:overworld_copper_stockworks`
and the equivalent `realisticdeposits:overworld_copper_stratabound` command use
the world's captured geometry. A preview reports the first fitted candidate,
not the region's total ore or a confirmed tunnel. Neither command generates
chunks or creates mine plans.
