package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.risingworld.api.Plugin;

public class BossRemoteConfigurationTest {
    @Test public void revisionUsageAndDurableLootNames() throws Exception {
        Path directory = Files.createTempDirectory("boss-config-test");
        Files.writeString(directory.resolve("settings.default.json"), "{\"manager\":{\"remoteConfiguration\":true}}");
        Files.writeString(directory.resolve("groups.json"), "{\"groups\":[{\"key\":\"a\",\"npc\":\"wolf\",\"bossLootTable\":\"prize\"}]}");
        Files.writeString(directory.resolve("loot.json"), "{\"groups\":{\"prize\":[]}}");
        Files.writeString(directory.resolve("names.json"), "{\"types\":{\"wolf\":{}}}");
        Plugin plugin = new Plugin() {
            public String getPath() { return directory.toString(); }
            public void onEnable() { }
            public void onDisable() { }
        };
        PluginSettings settings = new PluginSettings(); settings.remoteConfiguration = true;
        var groups = new BossGroupCatalog();
        var names = new BossNameCatalog();
        assertTrue(names.load(plugin));
        var loot = new BossLootHandler(plugin, null, null);
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            new BossStateRepository(db).initialize();
            Map<Integer, BossGroup> active = new HashMap<>();
            var persistence = new BossGroupPersistence(db, active);
            var spawn = new BossSpawnHandler(plugin, active, new HashMap<>(), new HashMap<>(), new HashMap<>(),
                    () -> settings, groups, loot, names, persistence, null, null);
            var editor = new BossRemoteConfiguration(plugin, () -> settings, groups, loot, names, spawn, persistence);
            editor.refresh();
            JsonObject list = editor.request(json("{\"action\":\"list\",\"kind\":\"loot\"}"));
            String revision = list.get("revision").getAsString();
            JsonObject blocked = editor.request(json("{\"action\":\"delete\",\"kind\":\"loot\",\"id\":\"prize\",\"revision\":\"" + revision + "\"}"));
            assertEquals("referenced", blocked.get("error").getAsString());
            assertEquals("a", blocked.getAsJsonArray("details").get(0).getAsJsonObject().get("bossId").getAsString());
            JsonObject saved = editor.request(json("{\"action\":\"update\",\"kind\":\"loot\",\"id\":\"prize\",\"revision\":\"" + revision + "\",\"value\":{\"name\":\"Reward\",\"entries\":[]}}"));
            assertFalse(saved.toString(), saved.has("error"));
            assertEquals("Reward", JsonParser.parseString(Files.readString(directory.resolve("loot.json"))).getAsJsonObject().getAsJsonObject("groupNames").get("prize").getAsString());
            JsonObject deleted = editor.request(json("{\"action\":\"delete\",\"kind\":\"boss\",\"id\":\"a\",\"revision\":\"" + saved.get("revision").getAsString() + "\"}"));
            assertFalse(deleted.toString(), deleted.has("error"));
            JsonObject groupFile = JsonParser.parseString(Files.readString(directory.resolve("groups.json"))).getAsJsonObject();
            assertTrue(groupFile.getAsJsonArray("groups").isEmpty());
            assertTrue(groupFile.get("disableTypesFallback").getAsBoolean());
            assertEquals("conflict", editor.request(json("{\"action\":\"delete\",\"kind\":\"loot\",\"id\":\"prize\",\"revision\":\"" + revision + "\"}")).get("error").getAsString());
            Files.writeString(directory.resolve("settings.default.json"), "{\"manager\":{\"remoteConfiguration\":false}}");
            assertEquals("disabled", editor.request(json("{\"action\":\"list\",\"kind\":\"loot\"}")).get("error").getAsString());
        }
    }

    private static JsonObject json(String value) { return JsonParser.parseString(value).getAsJsonObject(); }
}
