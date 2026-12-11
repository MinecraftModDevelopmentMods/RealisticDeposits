# Realistic Strata

Realistic Strata is the default geology template for a **new** Minecraft
1.10.2 Overworld with Mineralogy. Create a world normally to use it; no
extra setup is required. Without Mineralogy, Realistic Deposits still works
without adding physical strata.

Mineralogy still supplies the natural rocks and OreSpawn still places the
strata. The template favours sedimentary rocks in basins and makes volcanic
rocks more typical of volcanic provinces. Inland plains can sit over either
a sedimentary basin or older crystalline rock. Some lowland forest areas and rare
mushroom islands can have volcanic bedrock without changing the surface biome.
Open shelves favour carbonate rocks such as limestone and chalk over salt;
salt and gypsum remain more typical of dry basins.

The template keeps the existing geome IDs, layer geometry and mountain-belt
host rules. The changed province map means fresh-world deposit coordinates can
differ from earlier tests, even with the same seed.
Depths are preferences for a game-sized column, not a model of the original
burial depth of each rock. The template does not turn on terrain replacement,
change ordinary ore settings or affect the Nether or End by default.

If the updated Mineralogy blocks are installed and the world has physical
geome strata, some gold fractures contain pale vein quartz. Diamond pipes
contain olive-gray kimberlite between the ore pockets. These blocks fill
only verified natural rock in fresh chunks after ores and workings, and do
not add ore, drops of precious minerals, or a second terrain generator.
The 0.9 candidate also tunes Mineralogy 6.1's independent, often barren
formations: alkaline intrusions, granite contacts, ultramafic alteration,
pipes, fractures and weathering profiles. OreSpawn places and predicts them
through one evaluator before ores. These bodies are not additional ore budgets.
Natural formation materials can host suitable deposits; decorative forms cannot.
Lapis still requires marble and emerald still requires schist.

In **Create World → OreSpawn… → Template**, choose **Original Strata** to
keep the pack's rock settings without Realistic Strata. For a server or
modpack, set `"default_template": "realisticdeposits:original_strata"` in
`config/orespawn-worldgen.json`. An explicit pack template or a
higher-priority automatic template wins over Realistic Strata.

OreSpawn applies the template over the pack's initial configuration before
world-creation edits. Fields it touches can therefore override individual
pack values. For natural formation definitions specifically, only untouched
packaged defaults are tuned: authored edits, disabled/removed rules and an
authoritative external Mineralogy provider remain untouched.
Existing worlds do not automatically adopt the template, even
in newly explored chunks. Back up a world before upgrading the mods.
