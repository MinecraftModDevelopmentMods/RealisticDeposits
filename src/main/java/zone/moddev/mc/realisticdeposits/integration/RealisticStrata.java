package zone.moddev.mc.realisticdeposits.integration;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.util.ResourceLocation;
import zone.moddev.mc.orespawn.api.WorldgenProvider;

/** A fresh-world geology overlay, not a second terrain generator. */
public final class RealisticStrata {
	public static final ResourceLocation ID = new ResourceLocation("realisticdeposits", "realistic_strata");
	static final ResourceLocation ORIGINAL = new ResourceLocation("realisticdeposits", "original_strata");
	private static final String RESOURCE = "/assets/realisticdeposits/geology/realistic_strata.json";

	private RealisticStrata() { }

	static void addTemplate(WorldgenProvider.Builder provider) {
		provider.template(ID, template -> template.requiresMod("mineralogy")
				// A more specific pack template can still be the default.
				.autoSelect(true).autoSelectPriority(-100).preserveFormationOverrides(true).profile(loadProfile()));
		// OreSpawn requires a nonempty template profile. Set only the selection
		// metadata that OreSpawn itself writes when a template is applied.
		JsonObject original = new JsonObject();
		original.addProperty("selected_template", ORIGINAL.toString());
		provider.template(ORIGINAL, template -> template.profile(original));
	}

	static JsonObject loadProfile() {
		try (InputStream stream = RealisticStrata.class.getResourceAsStream(RESOURCE)) {
			if (stream == null) throw new IllegalStateException("Missing Realistic Strata profile: " + RESOURCE);
			try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
				return new JsonParser().parse(reader).getAsJsonObject();
			}
		} catch (IOException failure) {
			throw new IllegalStateException("Cannot read Realistic Strata profile", failure);
		}
	}
}
