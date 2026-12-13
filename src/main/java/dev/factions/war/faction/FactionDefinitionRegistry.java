package dev.factions.war.faction;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;

import javax.annotation.Nullable;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads faction presets from {@code data/factionswar/factions/*.json} through the
 * server ResourceManager, so datapacks can add or override presets without code
 * changes (spec 36). Loaded once on server start.
 */
public final class FactionDefinitionRegistry {

    private static final Gson GSON = new Gson();
    private static final Map<String, FactionDefinition> DEFINITIONS = new HashMap<>();

    private FactionDefinitionRegistry() {
    }

    public static void clear() {
        DEFINITIONS.clear();
    }

    @Nullable
    public static FactionDefinition get(String id) {
        return DEFINITIONS.get(id);
    }

    public static Map<String, FactionDefinition> all() {
        return Map.copyOf(DEFINITIONS);
    }

    public static void loadFromServer(MinecraftServer server) {
        clear();
        try {
            Map<ResourceLocation, Resource> resources = server.getResourceManager()
                    .listResources("factions",
                            rl -> "factionswar".equals(rl.getNamespace())
                                    && rl.getPath().startsWith("factions/")
                                    && rl.getPath().endsWith(".json"));
            for (Map.Entry<ResourceLocation, Resource> e : resources.entrySet()) {
                try (InputStreamReader reader = new InputStreamReader(
                        e.getValue().open(), StandardCharsets.UTF_8)) {
                    JsonElement parsed = JsonParser.parseReader(reader);
                    FactionDefinition def = parse(parsed.getAsJsonObject());
                    if (def != null) {
                        DEFINITIONS.put(def.id(), def);
                    }
                } catch (Exception ex) {
                    System.err.println("[factionswar] Failed to parse faction preset "
                            + e.getKey() + ": " + ex.getMessage());
                }
            }
        } catch (Exception ex) {
            System.err.println("[factionswar] Failed to list faction presets: " + ex.getMessage());
        }
        System.out.println("[factionswar] Loaded " + DEFINITIONS.size() + " faction presets");
    }

    @Nullable
    public static FactionDefinition parse(JsonObject json) {
        if (!json.has("id")) {
            return null;
        }
        try {
            Map<String, Integer> defaultRelations = new HashMap<>();
            if (json.has("defaultRelations")) {
                JsonObject rel = json.getAsJsonObject("defaultRelations");
                for (Map.Entry<String, JsonElement> e : rel.entrySet()) {
                    defaultRelations.put(e.getKey(), e.getValue().getAsInt());
                }
            }
            Map<String, Integer> mobWeights = new HashMap<>();
            if (json.has("mobWeights")) {
                JsonObject mobs = json.getAsJsonObject("mobWeights");
                for (Map.Entry<String, JsonElement> e : mobs.entrySet()) {
                    mobWeights.put(e.getKey(), e.getValue().getAsInt());
                }
            }
            return new FactionDefinition(
                    json.get("id").getAsString(),
                    json.has("name") ? json.get("name").getAsString() : json.get("id").getAsString(),
                    json.has("description") ? json.get("description").getAsString() : "",
                    json.has("color") ? Integer.parseInt(json.get("color").getAsString().replace("#", ""), 16) : 0xCCCCCC,
                    defaultRelations,
                    mobWeights);
        } catch (Exception ex) {
            System.err.println("[factionswar] Bad faction definition: " + ex.getMessage());
            return null;
        }
    }
}
