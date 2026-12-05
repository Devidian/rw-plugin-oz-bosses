package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.List;

import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.risingworld.api.Plugin;

public class BossNameConfigurationTest {
    @Test public void revisionCoversLocalNamesEditsAndActiveEncountersKeepTheirNames() throws Exception {
        Path directory = Files.createTempDirectory("boss-names-test");
        Files.writeString(directory.resolve("settings.default.json"), """
                {"manager":{"remoteConfiguration":true}}
                """);
        Files.writeString(directory.resolve("groups.json"), """
                {"groups":[{"key":"a","npc":"wolf","nameType":"dummy"}],"disableTypesFallback":true}
                """);
        Files.writeString(directory.resolve("loot.json"), """
                {"groups":{"default":[]}}
                """);
        Path namesFile = directory.resolve("names.json");
        String initialNames = """
                {"types":{"dummy":{"any":{"boss":{"prefixes":["Old"],"names":["Boss"]},
                                          "follower":{"names":["Original"]}}}}}
                """;
        Files.writeString(namesFile, initialNames);
        Plugin plugin = new Plugin() {
            public String getPath() { return directory.toString(); }
            public void onEnable() { }
            public void onDisable() { }
        };
        var settings = new PluginSettings();
        settings.remoteConfiguration = true;
        var groups = new BossGroupCatalog();
        var names = new BossNameCatalog();
        assertTrue(names.load(plugin));
        var loot = new BossLootHandler(plugin, null, null);
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            new BossStateRepository(db).initialize();
            var active = new HashMap<Integer, BossGroup>();
            var persistence = new BossGroupPersistence(db, active);
            var spawn = new BossSpawnHandler(plugin, active, new HashMap<>(), new HashMap<>(), new HashMap<>(),
                    () -> settings, groups, loot, names, persistence, null, null);
            var editor = new BossRemoteConfiguration(plugin, () -> settings, groups, loot, names, spawn, persistence);
            var encounter = new BossGroup(1, new BossSector("0,0", 0, 0), "Old Boss");
            encounter.typeKey = "unmapped";
            encounter.members.add(11L);
            encounter.loot.definition = new BossGroupCatalog.SpawnDefinition("a", "A", (short) 1, (short) 1,
                    1, null, null, null, null, null, null, null, null, null, null, "LAND");
            active.put(encounter.id, encounter);
            spawn.captureSnapshot(encounter, encounter.loot.definition);
            editor.refresh();
            String originalRevision = revision(editor);
            JsonObject blocked = request(editor, "delete", "dummy", originalRevision, null);
            assertEquals("referenced", blocked.get("error").getAsString());
            assertEquals("a", blocked.getAsJsonArray("details").get(0).getAsJsonObject().get("bossId").getAsString());
            assertEquals("invalid_configuration", request(editor, "create", "bad", originalRevision,
                    "{\"any\":{\"boss\":{\"names\":[7]}}}").get("error").getAsString());

            Files.writeString(namesFile, initialNames.replace("Original", "From disk"));
            String localRevision = revision(editor);
            assertNotEquals(originalRevision, localRevision);
            assertEquals("conflict", request(editor, "create", "custom", originalRevision, "{}").get("error").getAsString());
            assertEquals("conflict", request(editor, "create", "custom", localRevision, "{}").get("error").getAsString());
            assertTrue(names.load(plugin));
            editor.refresh();
            assertEquals(List.of("From disk"), names.followers("unmapped", "female"));
            JsonObject update = request(editor, "update", "dummy", localRevision, """
                    {"any":{"boss":{"prefixes":["New"],"names":["Boss"]},
                            "follower":{"prefixes":["New"],"names":["Follower"]}}}
                    """);
            assertFalse(update.toString(), update.has("error"));
            String newRevision = update.get("revision").getAsString();
            assertEquals("New Boss", names.boss("unmapped", "male"));
            assertEquals(List.of("New Follower"), names.followers("unmapped", "female"));
            assertEquals(List.of("Original"), encounter.loot.names.followers("unmapped", "female"));
            BossGroup restored = persistence.load(new HashMap<>()).get(encounter.id);
            assertEquals(List.of("Original"), restored.loot.names.followers("unmapped", "female"));

            JsonObject duplicate = request(editor, "create", "custom", newRevision, update.get("value").toString());
            assertFalse(duplicate.toString(), duplicate.has("error"));
            JsonObject removed = request(editor, "delete", "custom", duplicate.get("revision").getAsString(), null);
            assertFalse(removed.toString(), removed.has("error"));
        }
    }

    private static String revision(BossRemoteConfiguration editor) {
        return request(editor, "list", null, null, null).get("revision").getAsString();
    }

    private static JsonObject request(BossRemoteConfiguration editor, String action, String id, String revision,
            String value) {
        JsonObject request = new JsonObject();
        request.addProperty("action", action);
        request.addProperty("kind", "names");
        if (id != null) request.addProperty("id", id);
        if (revision != null) request.addProperty("revision", revision);
        if (value != null) request.add("value", JsonParser.parseString(value));
        return editor.request(request);
    }
}
