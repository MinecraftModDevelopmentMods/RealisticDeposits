package zone.moddev.mc.realisticdeposits.config;

import java.io.Reader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import zone.moddev.mc.realisticdeposits.model.AlignmentMode;
import zone.moddev.mc.realisticdeposits.model.AbandonedMineSettings;
import zone.moddev.mc.realisticdeposits.model.DepositDefinition;
import zone.moddev.mc.realisticdeposits.model.DepositShapeSettings;
import zone.moddev.mc.realisticdeposits.model.CoalMeasuresSettings;
import zone.moddev.mc.realisticdeposits.model.DiamondPipeSettings;
import zone.moddev.mc.realisticdeposits.model.DiamondPlacerSettings;
import zone.moddev.mc.realisticdeposits.model.GoldLodeSettings;
import zone.moddev.mc.realisticdeposits.model.GoldPlacerSettings;
import zone.moddev.mc.realisticdeposits.model.LapisLensSettings;
import zone.moddev.mc.realisticdeposits.model.EmeraldPocketSettings;
import zone.moddev.mc.realisticdeposits.model.CopperSettings;
import zone.moddev.mc.realisticdeposits.model.IntRange;
import zone.moddev.mc.realisticdeposits.model.InteractionPolicy;
import zone.moddev.mc.realisticdeposits.model.StratiformSeamSettings;
import zone.moddev.mc.orespawn.api.GeologyFamily;

/** Strict parser for schema 1 with deterministic forward-key diagnostics. */
public final class DepositCatalogLoader {
	private static final Set<String> ROOT_KEYS = keys("schema_version", "catalog", "deposits");
	private static final Set<String> DEPOSIT_KEYS = keys("id", "enabled", "resource", "alignment",
			"interaction", "dimensions", "hosts", "min_y", "max_y", "region_spacing_chunks",
			"selection_chance", "salt", "shape", "geomes", "rock_families", "biome_ids",
			"excluded_biome_ids", "biome_dictionary", "excluded_biome_dictionary",
			"background_generation_scale", "abandoned_mine");
	private static final Set<String> MINE_KEYS = keys("enabled", "chance");
	private static final Set<String> SHAPE_KEYS = keys("type", "strike_length", "down_dip_width",
			"thickness", "dip_degrees", "bend_amplitude", "bend_wavelength",
			"fold_amplitude", "fold_wavelength", "density", "edge_falloff");

	private DepositCatalogLoader() { }

	/** Parses one definition embedded in an OreSpawn pattern setting. */
	public static DepositDefinition loadDefinition(JsonObject json, String source) {
		return definition(json, source, new ArrayList<>());
	}

	public static DepositCatalog load(Reader reader, String source) {
		try {
			JsonElement parsed = new JsonParser().parse(reader);
			if (!parsed.isJsonObject()) throw invalid(source, "document must be a JSON object");
			JsonObject root = parsed.getAsJsonObject();
			List<String> warnings = new ArrayList<>();
			unknownKeys(root, ROOT_KEYS, source, warnings);
			int schema = integer(root, "schema_version", source);
			if (schema != DepositCatalog.SCHEMA_VERSION) {
				throw invalid(source, "unsupported schema_version " + schema);
			}
			String catalogId = DepositDefinition.identifier(string(root, "catalog", source), "catalog id");
			JsonArray entries = array(root, "deposits", source);
			List<DepositDefinition> definitions = new ArrayList<>();
			Set<String> ids = new LinkedHashSet<>();
			for (int i = 0; i < entries.size(); i++) {
				String path = source + " deposits[" + i + "]";
				if (!entries.get(i).isJsonObject()) throw invalid(path, "entry must be an object");
				DepositDefinition definition = definition(entries.get(i).getAsJsonObject(), path, warnings);
				if (!ids.add(definition.id())) throw invalid(path, "duplicate deposit id " + definition.id());
				definitions.add(definition);
			}
			if (definitions.isEmpty()) throw invalid(source, "catalog has no deposit definitions");
			return new DepositCatalog(catalogId, definitions, warnings);
		} catch (IllegalArgumentException e) {
			if (e.getMessage() != null && e.getMessage().startsWith(source + ":")) throw e;
			throw invalid(source, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), e);
		} catch (RuntimeException e) {
			throw invalid(source, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), e);
		}
	}

	private static DepositDefinition definition(JsonObject json, String path, List<String> warnings) {
		unknownKeys(json, DEPOSIT_KEYS, path, warnings);
		JsonObject shape = object(json, "shape", path);
		DepositShapeSettings settings = shape(shape, path, warnings);
		AbandonedMineSettings mine = AbandonedMineSettings.DISABLED;
		if (json.has("abandoned_mine")) {
			JsonObject mineJson = object(json, "abandoned_mine", path);
			unknownKeys(mineJson, MINE_KEYS, path + " abandoned_mine", warnings);
			mine = new AbandonedMineSettings(bool(mineJson, "enabled", false, path),
					mineJson.has("chance") ? number(mineJson, "chance", path)
							: AbandonedMineSettings.DEFAULT_CHANCE);
		}

		return new DepositDefinition(
				string(json, "id", path), bool(json, "enabled", true, path),
				string(json, "resource", path),
				AlignmentMode.parse(string(json, "alignment", path)),
				InteractionPolicy.parse(string(json, "interaction", path)),
				strings(json, "dimensions", path), strings(json, "hosts", path),
				optionalStrings(json, "geomes", path), families(json, "rock_families", path),
				optionalStrings(json, "biome_ids", path),
				optionalStrings(json, "excluded_biome_ids", path),
				optionalStrings(json, "biome_dictionary", path),
				optionalStrings(json, "excluded_biome_dictionary", path),
				optionalNumber(json, "background_generation_scale", path),
				integer(json, "min_y", path), integer(json, "max_y", path),
				integer(json, "region_spacing_chunks", path),
				number(json, "selection_chance", path), longNumber(json, "salt", path), settings, mine);
	}

	private static DepositShapeSettings shape(JsonObject shape, String path, List<String> warnings) {
		String type = string(shape, "type", path + " shape");
		if ("copper_stockwork".equals(type) || "copper_stratabound".equals(type)) {
			unknownKeys(shape, keys("type", "algorithm_revision", "candidate_sites", "unstratified_candidate_sites", "maximum_fitted_sites", "maximum_fit_attempts", "compact_workings", "workings_revision", "small_ore_blocks", "large_ore_blocks",
					"small_strike_length", "large_strike_length", "small_width", "large_width", "large_chance", "surface_cover"), path + " shape", warnings);
			return new CopperSettings(type, integerRange(shape,"small_ore_blocks",path), integerRange(shape,"large_ore_blocks",path),
					integerRange(shape,"small_strike_length",path),integerRange(shape,"large_strike_length",path),
					integerRange(shape,"small_width",path),integerRange(shape,"large_width",path),number(shape,"large_chance",path),
					integer(shape,"surface_cover",path),integer(shape,"algorithm_revision",path),
					shape.has("candidate_sites") ? integer(shape,"candidate_sites",path) : 1,
					shape.has("unstratified_candidate_sites") ? integer(shape,"unstratified_candidate_sites",path) : null,
					shape.has("maximum_fitted_sites") ? integer(shape,"maximum_fitted_sites",path) : null,
					shape.has("maximum_fit_attempts") ? integer(shape,"maximum_fit_attempts",path) : null,
					shape.has("compact_workings") ? bool(shape,"compact_workings",false,path) : null,
					shape.has("workings_revision") ? integer(shape,"workings_revision",path) : null);
		}
		if ("emerald_pockets".equals(type)) {
			unknownKeys(shape, keys("type", "pockets", "strike_length", "ore_blocks", "surface_cover", "rich_find", "vein_trace", "large_mine"),
					path + " shape", warnings);
			EmeraldPocketSettings.RichFind rich = null;
			if (shape.has("rich_find")) {
				JsonObject spec = object(shape, "rich_find", path);
				String richPath = path + " rich_find";
				unknownKeys(spec, keys("chance", "pockets", "strike_length", "ore_blocks", "workings", "fit_attempts"), richPath, warnings);
				rich = new EmeraldPocketSettings.RichFind(number(spec, "chance", richPath),
						integerRange(spec, "pockets", richPath), integerRange(spec, "strike_length", richPath),
						integerRange(spec, "ore_blocks", richPath), bool(spec, "workings", false, richPath),
						spec.has("fit_attempts") ? integer(spec, "fit_attempts", richPath) : 1);
			}
			EmeraldPocketSettings.LargeMine large = null;
			if (shape.has("large_mine")) {
				String largePath = path + " large_mine";
				JsonObject spec = object(shape, "large_mine", path);
				unknownKeys(spec, keys("chance", "zones", "strike_length", "ore_blocks", "fit_attempts"), largePath, warnings);
				large = new EmeraldPocketSettings.LargeMine(number(spec, "chance", largePath),
						integerRange(spec, "zones", largePath), integerRange(spec, "strike_length", largePath),
						integerRange(spec, "ore_blocks", largePath),
						spec.has("fit_attempts") ? integer(spec, "fit_attempts", largePath) : 1);
			}
			return new EmeraldPocketSettings(integerRange(shape, "pockets", path),
					integerRange(shape, "strike_length", path), integerRange(shape, "ore_blocks", path),
					integerRange(shape, "surface_cover", path), rich, bool(shape, "vein_trace", false, path), large);
		}

		if ("lapis_lens".equals(type)) {
			unknownKeys(shape, keys("type", "lenses", "strike_length", "width", "thickness",
					"surface_cover", "legacy_selection_scale", "marble_search_radius"), path + " shape", warnings);

			return new LapisLensSettings(integerRange(shape, "lenses", path),
					integerRange(shape, "strike_length", path), integerRange(shape, "width", path),
					integerRange(shape, "thickness", path), integerRange(shape, "surface_cover", path),
					number(shape, "legacy_selection_scale", path),
					shape.has("marble_search_radius") ? integer(shape, "marble_search_radius", path) : 0);
		}

		if ("gold_lode".equals(type)) {
			unknownKeys(shape, keys("type", "veins", "strike_length", "thickness", "surface_cover",
					"dip_degrees", "legacy_selection_scale"), path + " shape", warnings);
			double[] dip = doubleRange(shape, "dip_degrees", path);
			return new GoldLodeSettings(integerRange(shape, "veins", path),
					integerRange(shape, "strike_length", path), integerRange(shape, "thickness", path),
					integerRange(shape, "surface_cover", path), dip[0], dip[1],
					number(shape, "legacy_selection_scale", path));
		}

		if ("gold_placer".equals(type)) {
			unknownKeys(shape, keys("type", "source_deposit", "maximum_source_distance", "thickness",
					"coverage"), path + " shape", warnings);
			return new GoldPlacerSettings(string(shape, "source_deposit", path),
					integer(shape, "maximum_source_distance", path), integerRange(shape, "thickness", path),
					number(shape, "coverage", path));
		}

		if ("diamond_pipe".equals(type)) {
			unknownKeys(shape, keys("type", "pipes", "upper_diameter", "root_y", "surface_cover",
					"district_radius", "ore_density", "legacy_selection_scale", "rim_workings"), path + " shape", warnings);
			return new DiamondPipeSettings(integerRange(shape, "pipes", path),
					integerRange(shape, "upper_diameter", path), integerRange(shape, "root_y", path),
					integerRange(shape, "surface_cover", path), integer(shape, "district_radius", path),
					number(shape, "ore_density", path), number(shape, "legacy_selection_scale", path),
					bool(shape, "rim_workings", false, path));
		}

		if ("diamond_placer".equals(type)) {
			unknownKeys(shape, keys("type", "source_deposit", "maximum_source_distance", "thickness",
					"coverage"), path + " shape", warnings);
			return new DiamondPlacerSettings(string(shape, "source_deposit", path),
					integer(shape, "maximum_source_distance", path), integerRange(shape, "thickness", path),
					number(shape, "coverage", path));
		}

		if ("coal_measures".equals(type)) {
			unknownKeys(shape, keys("type", "strike_length", "down_dip_width", "beds", "thickness",
					"rock_interval", "maximum_dip_degrees", "fold_amplitude", "maximum_fault_throw"),
					path + " shape", warnings);
			return new CoalMeasuresSettings(integerRange(shape, "strike_length", path),
					integerRange(shape, "down_dip_width", path), integerRange(shape, "beds", path),
					integerRange(shape, "thickness", path), integerRange(shape, "rock_interval", path),
					number(shape, "maximum_dip_degrees", path), number(shape, "fold_amplitude", path),
					integer(shape, "maximum_fault_throw", path));
		}

		if (!"stratiform_seam".equals(type)) throw invalid(path, "unsupported shape type " + type);
		unknownKeys(shape, SHAPE_KEYS, path + " shape", warnings);
		double[] thickness = doubleRange(shape, "thickness", path);
		double[] dip = doubleRange(shape, "dip_degrees", path);
		return new StratiformSeamSettings(integerRange(shape, "strike_length", path),
				integerRange(shape, "down_dip_width", path), thickness[0], thickness[1], dip[0], dip[1],
				number(shape, "bend_amplitude", path), number(shape, "bend_wavelength", path),
				number(shape, "fold_amplitude", path), number(shape, "fold_wavelength", path),
				number(shape, "density", path), number(shape, "edge_falloff", path));
	}

	private static void unknownKeys(JsonObject json, Set<String> allowed, String path,
			List<String> warnings) {
		for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
			if (!allowed.contains(entry.getKey())) warnings.add(path + ": ignored unknown key " + entry.getKey());
		}
	}

	private static JsonObject object(JsonObject json, String key, String path) {
		JsonElement value = required(json, key, path);
		if (!value.isJsonObject()) throw invalid(path, key + " must be an object");
		return value.getAsJsonObject();
	}

	private static JsonArray array(JsonObject json, String key, String path) {
		JsonElement value = required(json, key, path);
		if (!value.isJsonArray()) throw invalid(path, key + " must be an array");
		return value.getAsJsonArray();
	}

	private static String string(JsonObject json, String key, String path) {
		JsonElement value = required(json, key, path);
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			throw invalid(path, key + " must be a string");
		}
		return value.getAsString();
	}

	private static int integer(JsonObject json, String key, String path) {
		double value = number(json, key, path);
		if (value != Math.rint(value) || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
			throw invalid(path, key + " must be an integer");
		}
		return (int) value;
	}

	private static long longNumber(JsonObject json, String key, String path) {
		JsonElement value = required(json, key, path);
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw invalid(path, key + " must be an integer");
		}
		try {
			return new BigDecimal(value.getAsString()).longValueExact();
		} catch (RuntimeException e) {
			throw invalid(path, key + " must be an integer", e);
		}
	}

	private static double number(JsonObject json, String key, String path) {
		JsonElement value = required(json, key, path);
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw invalid(path, key + " must be numeric");
		}
		try {
			double result = value.getAsDouble();
			if (!Double.isFinite(result)) throw invalid(path, key + " must be finite");
			return result;
		} catch (NumberFormatException | ClassCastException e) {
			throw invalid(path, key + " must be numeric", e);
		}
	}

	private static boolean bool(JsonObject json, String key, boolean fallback, String path) {
		if (!json.has(key)) return fallback;
		JsonElement value = json.get(key);
		if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
			throw invalid(path, key + " must be boolean");
		}
		try {
			return value.getAsBoolean();
		} catch (RuntimeException e) {
			throw invalid(path, key + " must be boolean", e);
		}
	}

	private static List<String> strings(JsonObject json, String key, String path) {
		JsonArray values = array(json, key, path);
		List<String> result = new ArrayList<>();
		for (int i = 0; i < values.size(); i++) {
			if (!values.get(i).isJsonPrimitive() || !values.get(i).getAsJsonPrimitive().isString()) {
				throw invalid(path, key + "[" + i + "] must be a string");
			}
			result.add(values.get(i).getAsString());
		}
		return result;
	}

	private static List<String> optionalStrings(JsonObject json, String key, String path) {
		return json.has(key) ? strings(json, key, path) : new ArrayList<>();
	}

	private static List<GeologyFamily> families(JsonObject json, String key, String path) {
		List<GeologyFamily> result = new ArrayList<>();
		for (String value : optionalStrings(json, key, path)) {
			try {
				result.add(GeologyFamily.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT)));
			} catch (IllegalArgumentException exception) {
				throw invalid(path, "unknown rock family " + value, exception);
			}
		}
		return result;
	}

	private static Double optionalNumber(JsonObject json, String key, String path) {
		return json.has(key) ? Double.valueOf(number(json, key, path)) : null;
	}

	private static IntRange integerRange(JsonObject json, String key, String path) {
		JsonArray range = array(json, key, path);
		if (range.size() != 2) throw invalid(path, key + " must contain [minimum, maximum]");
		JsonObject holder = new JsonObject();
		holder.add("minimum", range.get(0));
		holder.add("maximum", range.get(1));
		return new IntRange(integer(holder, "minimum", path + " " + key),
				integer(holder, "maximum", path + " " + key));
	}

	private static double[] doubleRange(JsonObject json, String key, String path) {
		JsonArray range = array(json, key, path);
		if (range.size() != 2) throw invalid(path, key + " must contain [minimum, maximum]");
		JsonObject holder = new JsonObject();
		holder.add("minimum", range.get(0));
		holder.add("maximum", range.get(1));
		return new double[] { number(holder, "minimum", path + " " + key),
				number(holder, "maximum", path + " " + key) };
	}

	private static JsonElement required(JsonObject json, String key, String path) {
		if (!json.has(key) || json.get(key).isJsonNull()) throw invalid(path, "missing " + key);
		return json.get(key);
	}

	private static IllegalArgumentException invalid(String path, String message) {
		return new IllegalArgumentException(path + ": " + message);
	}

	private static IllegalArgumentException invalid(String path, String message, Throwable cause) {
		return new IllegalArgumentException(path + ": " + message, cause);
	}

	private static Set<String> keys(String... values) {
		return new HashSet<>(Arrays.asList(values));
	}
}
