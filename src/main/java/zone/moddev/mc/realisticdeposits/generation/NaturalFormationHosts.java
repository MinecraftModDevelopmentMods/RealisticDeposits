package zone.moddev.mc.realisticdeposits.generation;

import com.google.gson.*;
import java.util.*;

/** Enabled natural declarations only; building variants are never inferred from an ID prefix. */
final class NaturalFormationHosts {
    private NaturalFormationHosts() { }
    static List<JsonObject> materials(JsonObject profile) {
        List<JsonObject> result = new ArrayList<>();
        JsonObject rules = profile.getAsJsonObject("rock_formations");
        if (rules == null) return result;
        for (Map.Entry<String, JsonElement> entry : rules.entrySet()) {
            if (!entry.getValue().isJsonObject()) continue;
            JsonObject rule = entry.getValue().getAsJsonObject();
            if (rule.has("enabled") && !rule.get("enabled").getAsBoolean()) continue;
            JsonObject materials = rule.getAsJsonObject("materials");
            if (materials == null) continue;
            for (Map.Entry<String, JsonElement> value : materials.entrySet()) {
                if (value.getValue().isJsonObject()) result.add(value.getValue().getAsJsonObject());
            }
        }
        return result;
    }
}
