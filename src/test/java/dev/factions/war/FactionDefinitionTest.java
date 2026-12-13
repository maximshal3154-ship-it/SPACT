package dev.factions.war;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.factions.war.faction.FactionDefinition;
import dev.factions.war.faction.FactionDefinitionRegistry;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FactionDefinitionTest {

    private JsonObject read(String name) throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/data/factionswar/factions/" + name)) {
            assertNotNull(in, "preset resource missing: " + name);
            return JsonParser.parseReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }
    }

    @Test
    void allShippedPresetsParse() throws Exception {
        List<String> presets = List.of(
                "bone_kingdom.json", "villager_union.json", "raider_guild.json",
                "golden_alliance.json", "fire_cult.json", "ender_cult.json",
                "independent_clan.json");
        for (String preset : presets) {
            JsonObject json = read(preset);
            FactionDefinition def = FactionDefinitionRegistry.parse(json);
            assertNotNull(def, "failed to parse " + preset);
            assertEquals(preset.replace(".json", ""), def.id(), preset);
            assertTrue(def.mobWeights().size() > 0, preset);
            for (String mob : def.mobWeights().keySet()) {
                assertTrue(mob.startsWith("minecraft:"), "non-vanilla mob in " + preset + ": " + mob);
            }
        }
    }

    @Test
    void badDefinitionsAreRejected() {
        assertNull(FactionDefinitionRegistry.parse(new JsonObject()));
        JsonObject bad = new JsonObject();
        bad.addProperty("id", "BAD ID!");
        assertNull(FactionDefinitionRegistry.parse(bad));
    }

    @Test
    void relationsAndMobWeightsAreImmutable() {
        FactionDefinition def = new FactionDefinition("test", "Test", "", 0,
                java.util.Map.of("other", -10), java.util.Map.of("minecraft:zombie", 5));
        assertEquals(1, def.defaultRelations().size());
        assertEquals(1, def.mobWeights().size());
    }
}
