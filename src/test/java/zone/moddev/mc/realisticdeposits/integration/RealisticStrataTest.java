package zone.moddev.mc.realisticdeposits.integration;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import zone.moddev.mc.orespawn.api.WorldgenProvider;

class RealisticStrataTest {
	@Test
	void templateDefaultsWithMineralogyWithoutOwningTerrainOrOreRules() {
		WorldgenProvider.Builder builder = WorldgenProvider.builder("realisticdeposits", 1)
				.mergeNewEntriesIntoExistingWorlds(false);
		RealisticStrata.addTemplate(builder);
		JsonObject root = builder.build().toJson();
		JsonObject template = root.getAsJsonObject("templates")
				.getAsJsonObject(RealisticStrata.ID.toString());
		assertFalse(root.get("merge_new_entries_into_existing_worlds").getAsBoolean());
		assertTrue(template.get("auto_select").getAsBoolean());
		assertTrue(template.get("auto_select_priority").getAsInt() < 0);
		assertEquals(1, template.getAsJsonArray("required_mods").size());
		assertEquals("mineralogy", template.getAsJsonArray("required_mods").get(0).getAsString());
		JsonObject profile = template.getAsJsonObject("profile");
		assertEquals(new HashSet<>(Arrays.asList("geology_mode", "formations", "geomes", "biomes", "rocks", "rock_formations")),
				keys(profile));
		assertEquals(Collections.singleton("algorithm"), keys(profile.getAsJsonObject("formations")));
		for (String id : keys(profile.getAsJsonObject("rocks"))) {
			assertTrue(id.startsWith("mineralogy:rock/"), id);
			assertTrue(Arrays.asList("depth_peak", "depth_spread", "weight", "geomes")
					.containsAll(keys(profile.getAsJsonObject("rocks").getAsJsonObject(id))), id);
		}
		for (String id : keys(profile.getAsJsonObject("geomes"))) {
			assertEquals(Collections.singleton("families"),
					keys(profile.getAsJsonObject("geomes").getAsJsonObject(id)), id);
		}
	}

	@Test
	void adjustsOnlySelectedLegacyVanillaBiomesAndKeepsShelfSaltBelowAridSalt() {
		JsonObject profile = RealisticStrata.loadProfile();
		JsonObject biomes = profile.getAsJsonObject("biomes");
		assertEquals(new HashSet<>(Arrays.asList("minecraft:plains", "minecraft:mutated_plains",
				"minecraft:birch_forest", "minecraft:mutated_birch_forest", "minecraft:mushroom_island")),
				keys(biomes));
		assertTrue(biomes.getAsJsonObject("minecraft:plains").has("sedimentary_basin"));
		assertTrue(biomes.getAsJsonObject("minecraft:birch_forest").has("volcanic_arc"));
		// Mountain classification is also a deposit-host contract for emeralds.
		assertFalse(biomes.has("minecraft:extreme_hills"));
		assertFalse(biomes.has("minecraft:extreme_hills_with_trees"));
		JsonObject rocks = profile.getAsJsonObject("rocks");
		for (String name : Arrays.asList("rock_salt", "gypsum")) {
			JsonObject weights = rocks.getAsJsonObject("mineralogy:rock/mineralogy/" + name)
					.getAsJsonObject("geomes");
			assertTrue(weights.get("coastal_shelf").getAsDouble() < 0.1 * weights.get("arid_basin").getAsDouble());
		}
	}

	@Test
	void originalStrataIsAnExplicitOptOutForPlayersAndPacks() {
		WorldgenProvider.Builder builder = WorldgenProvider.builder("realisticdeposits", 1);
		RealisticStrata.addTemplate(builder);
		JsonObject original = builder.build().toJson().getAsJsonObject("templates")
				.getAsJsonObject(RealisticStrata.ORIGINAL.toString());
		assertFalse(original.get("auto_select").getAsBoolean());
		assertEquals(0, original.getAsJsonArray("required_mods").size());
		JsonObject profile = original.getAsJsonObject("profile");
		assertEquals(Collections.singleton("selected_template"), keys(profile));
		assertEquals(RealisticStrata.ORIGINAL.toString(), profile.get("selected_template").getAsString());
	}

	private static HashSet<String> keys(JsonObject json) {
		HashSet<String> keys = new HashSet<>();
		json.entrySet().forEach(entry -> keys.add(entry.getKey()));
		return keys;
	}
}
