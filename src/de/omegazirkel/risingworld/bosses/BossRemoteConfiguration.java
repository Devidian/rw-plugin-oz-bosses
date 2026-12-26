package de.omegazirkel.risingworld.bosses;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.risingworld.api.Plugin;
import net.risingworld.api.definitions.Definitions;

/** Server-authoritative editor for the existing runtime configuration files. */
final class BossRemoteConfiguration {
    private static final String FEATURE = "bossConfigurationV1";
    private static final String NAME_FEATURE = "bossNameGroupsV1";
    private final Plugin plugin;
    private final Supplier<PluginSettings> settings;
    private final BossGroupCatalog groups;
    private final BossLootHandler loot;
    private final BossNameCatalog names;
    private final BossSpawnHandler spawn;
    private final BossGroupPersistence persistence;
    private final List<AutoCloseable> registrations = new ArrayList<>();
    private String activatedRevision;

    BossRemoteConfiguration(Plugin plugin, Supplier<PluginSettings> settings, BossGroupCatalog groups,
            BossLootHandler loot, BossNameCatalog names, BossSpawnHandler spawn, BossGroupPersistence persistence) {
        this.plugin = plugin;
        this.settings = settings;
        this.groups = groups;
        this.loot = loot;
        this.names = names;
        this.spawn = spawn;
        this.persistence = persistence;
    }

    void refresh() {
        close();
        if (!settings.get().remoteConfiguration) return;
        try {
            activatedRevision = revision(Files.readAllBytes(Path.of(plugin.getPath(), "groups.json")),
                    Files.readAllBytes(Path.of(plugin.getPath(), "loot.json")),
                    Files.readAllBytes(Path.of(plugin.getPath(), "names.json")));
            var method = Class.forName("de.omegazirkel.risingworld.OZTools").getMethod(
                    "registerGameConnectorRequest", String.class, java.util.function.Function.class);
            java.util.function.Function<JsonObject, JsonObject> bossHandler = body ->
                    "names".equals(string(body, "kind")) ? error("invalid_configuration") : request(body);
            java.util.function.Function<JsonObject, JsonObject> namesHandler = body ->
                    "names".equals(string(body, "kind")) ? request(body) : error("invalid_configuration");
            registrations.add((AutoCloseable) method.invoke(null, FEATURE, bossHandler));
            registrations.add((AutoCloseable) method.invoke(null, NAME_FEATURE, namesHandler));
        } catch (Exception ex) {
            close();
            BossUtils.logger().warn("Manager boss configuration requires a compatible OZ Tools version");
        }
    }

    void close() {
        for (AutoCloseable registration : registrations) {
            try { registration.close(); } catch (Exception ex) {
                BossUtils.logger().warn("Cannot unregister Manager boss configuration: " + ex.getMessage());
            }
        }
        registrations.clear();
    }

    synchronized JsonObject request(JsonObject request) {
        Path settingsFile = de.omegazirkel.risingworld.tools.settings.JsonSettingsFile.worldSettingsFile(plugin.getPath());
        if (!settings.get().remoteConfiguration || !Boolean.parseBoolean(
                PluginSettings.read(settingsFile, "manager.remoteConfiguration", "false"))) return error("disabled");
        try {
            Path bossFile = Path.of(plugin.getPath(), "groups.json");
            Path lootFile = Path.of(plugin.getPath(), "loot.json");
            Path namesFile = Path.of(plugin.getPath(), "names.json");
            byte[] bossBytes = Files.readAllBytes(bossFile);
            byte[] lootBytes = Files.readAllBytes(lootFile);
            byte[] namesBytes = Files.readAllBytes(namesFile);
            String revision = revision(bossBytes, lootBytes, namesBytes);
            JsonObject bossRoot = JsonParser.parseString(new String(bossBytes, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject lootRoot = JsonParser.parseString(new String(lootBytes, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject namesRoot = JsonParser.parseString(new String(namesBytes, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject nameGroups = namesRoot.getAsJsonObject("types");
            JsonArray bosses = bossRoot.getAsJsonArray("groups");
            JsonObject tables = lootRoot.getAsJsonObject("groups");
            JsonObject tableNames = lootRoot.has("groupNames") ? lootRoot.getAsJsonObject("groupNames") : new JsonObject();
            String action = string(request, "action");
            String kind = string(request, "kind");
            boolean bossKind = "boss".equals(kind);
            boolean namesKind = "names".equals(kind);
            if (!bossKind && !namesKind && !"loot".equals(kind)) return error("invalid_configuration");
            JsonObject response = new JsonObject();
            response.addProperty("revision", revision);
            if ("list".equals(action)) {
                JsonArray result = new JsonArray();
                if (bossKind) {
                    for (JsonElement element : bosses) {
                        JsonObject group = element.getAsJsonObject();
                        String id = bossId(group);
                        JsonObject item = new JsonObject();
                        item.addProperty("id", id);
                        item.addProperty("name", group.has("name") ? string(group, "name") : id);
                        result.add(item);
                    }
                } else for (String id : (namesKind ? nameGroups : tables).keySet()) {
                    JsonObject item = new JsonObject(); item.addProperty("id", id);
                    item.addProperty("name", !namesKind && tableNames.has(id) ? string(tableNames, id) : id);
                    result.add(item);
                }
                response.add("groups", result);
                return response;
            }
            String id = string(request, "id");
            if (id.isBlank()) return error("invalid_configuration");
            int index = bossIndex(bosses, id);
            JsonObject entries = namesKind ? nameGroups : tables;
            boolean exists = bossKind ? index >= 0 : entries.has(id);
            if ("get".equals(action)) {
                if (!exists) return error("not_found");
                if (bossKind) response.add("value", bosses.get(index).deepCopy());
                else if (namesKind) response.add("value", nameGroups.get(id).deepCopy());
                else response.add("value", lootValue(tables.get(id), tableNames.has(id) ? string(tableNames, id) : id));
                if (!bossKind) response.add("usage", namesKind ? nameReferences(bosses, nameGroups, id)
                        : references(bosses, tables, id));
                return response;
            }
            if (!revision.equals(string(request, "revision")) || !revision.equals(activatedRevision))
                return error("conflict");
            boolean create = "create".equals(action);
            boolean update = "update".equals(action);
            boolean delete = "delete".equals(action);
            if (!create && !update && !delete) return error("invalid_configuration");
            if (create && (exists || (!bossKind && entries.keySet().stream().anyMatch(key -> key.equalsIgnoreCase(id)))))
                return error("conflict");
            if (!create && !exists) return error("not_found");
            if (!id.matches("[A-Za-z0-9_.-]{1,100}")) return error("invalid_configuration");
            JsonObject value = request.has("value") ? request.getAsJsonObject("value") : null;
            if (delete && !bossKind) {
                JsonArray references = namesKind ? nameReferences(bosses, nameGroups, id) : references(bosses, tables, id);
                if (!references.isEmpty()) {
                    JsonObject result = error("referenced"); result.add("details", references); return result;
                }
            }
            if (!delete) {
                if (value == null) return error("invalid_configuration");
                if (bossKind) {
                    // Older editors omit the optional currency. Preserve it on a partial update.
                    if (update && !value.has("bountyCurrency") && bosses.get(index).getAsJsonObject().has("bountyCurrency"))
                        value.add("bountyCurrency", bosses.get(index).getAsJsonObject().get("bountyCurrency").deepCopy());
                    if (!id.equals(string(value, "key")) || !validBoss(value, tables))
                        return error("invalid_configuration");
                    String nameType = string(value, "nameType");
                    if (!nameType.isBlank() && !nameGroups.has(nameType)
                            && (create || !nameType.equals(string(bosses.get(index).getAsJsonObject(), "nameType"))))
                        return error("invalid_configuration");
                } else if (namesKind ? !BossNameCatalog.validGroup(value) : !validLoot(value)) {
                    return error("invalid_configuration");
                }
            }
            if (bossKind) {
                if (delete) {
                    bosses.remove(index);
                    bossRoot.addProperty("disableTypesFallback", true);
                } else if (create) bosses.add(value.deepCopy());
                else bosses.set(index, value.deepCopy());
            } else if (namesKind) {
                if (delete) nameGroups.remove(id);
                else nameGroups.add(id, value.deepCopy());
            } else if (delete) {
                tables.remove(id);
                tableNames.remove(id);
            } else {
                tables.add(id, value.getAsJsonArray("entries").deepCopy());
                String name = string(value, "name");
                if (name.isBlank() || name.equals(id)) tableNames.remove(id);
                else tableNames.addProperty(id, name);
            }
            if (!tableNames.isEmpty()) lootRoot.add("groupNames", tableNames);
            else lootRoot.remove("groupNames");
            if (!spawn.captureActiveSnapshots() || !persistence.save()) return error("persistence_failed");
            Path destination = bossKind ? bossFile : namesKind ? namesFile : lootFile;
            JsonObject root = bossKind ? bossRoot : namesKind ? namesRoot : lootRoot;
            byte[] content = (new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n")
                    .getBytes(StandardCharsets.UTF_8);
            Path temporary = Files.createTempFile(destination.getParent(), ".boss-config-", ".tmp");
            try {
                Files.write(temporary, content);
                if (!revision.equals(revision(Files.readAllBytes(bossFile), Files.readAllBytes(lootFile), Files.readAllBytes(namesFile))))
                    return error("conflict");
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
            if (!(bossKind ? groups.load(plugin) : namesKind ? names.load(plugin) : loot.load())) {
                Path rollback = Files.createTempFile(destination.getParent(), ".boss-config-rollback-", ".tmp");
                try {
                    Files.write(rollback, bossKind ? bossBytes : namesKind ? namesBytes : lootBytes);
                    Files.move(rollback, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(rollback); }
                return error("persistence_failed");
            }
            activatedRevision = revision(bossKind ? content : bossBytes,
                    "loot".equals(kind) ? content : lootBytes, namesKind ? content : namesBytes);
            response.addProperty("revision", activatedRevision);
            if (!delete) response.add("value", value.deepCopy());
            return response;
        } catch (IllegalStateException | ClassCastException | UnsupportedOperationException | com.google.gson.JsonParseException ex) {
            return error("invalid_configuration");
        } catch (Exception ex) {
            BossUtils.logger().warn("Manager boss configuration failed: " + ex.getMessage());
            return error("persistence_failed");
        }
    }

    private static String revision(byte[] boss, byte[] loot, byte[] names) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update(boss); digest.update((byte) 0); digest.update(loot);
        digest.update((byte) 0); digest.update(names);
        return HexFormat.of().formatHex(digest.digest());
    }

    private static JsonObject error(String code) {
        JsonObject result = new JsonObject(); result.addProperty("error", code); return result;
    }

    private static String string(JsonObject object, String field) {
        return object.has(field) && object.get(field).isJsonPrimitive() ? object.get(field).getAsString() : "";
    }

    private static String bossId(JsonObject group) {
        String key = string(group, "key"); return key.isBlank() ? string(group, "npc").toLowerCase(java.util.Locale.ROOT) : key;
    }

    private static int bossIndex(JsonArray groups, String id) {
        for (int i = 0; i < groups.size(); i++)
            if (bossId(groups.get(i).getAsJsonObject()).equalsIgnoreCase(id)) return i;
        return -1;
    }

    private static JsonObject lootValue(JsonElement entries, String name) {
        JsonObject value = new JsonObject(); value.addProperty("name", name);
        value.add("entries", entries.deepCopy()); return value;
    }

    private static JsonArray references(JsonArray groups, JsonObject tables, String id) {
        JsonArray result = new JsonArray();
        for (JsonElement element : groups) {
            JsonObject group = element.getAsJsonObject();
            for (String field : new String[] {"lootTable", "bossLootTable", "followerLootTable"}) {
                if (!id.equalsIgnoreCase(string(group, field))) continue;
                JsonObject reference = new JsonObject();
                reference.addProperty("bossId", bossId(group));
                reference.addProperty("bossName", group.has("name") ? string(group, "name") : bossId(group));
                reference.addProperty("field", field); result.add(reference);
            }
            if (string(group, "bossLootTable").isBlank() && string(group, "followerLootTable").isBlank()) {
                String legacy = string(group, "lootTable");
                if (legacy.isBlank()) legacy = string(group, "nameType");
                if (legacy.isBlank()) legacy = string(group, "npc").toLowerCase(java.util.Locale.ROOT);
                if (!tables.has(legacy)) legacy = "default";
                if (id.equalsIgnoreCase(legacy) && string(group, "lootTable").isBlank()) {
                    JsonObject reference = new JsonObject();
                    reference.addProperty("bossId", bossId(group));
                    reference.addProperty("bossName", group.has("name") ? string(group, "name") : bossId(group));
                    reference.addProperty("field", "lootTable");
                    result.add(reference);
                }
            }
        }
        return result;
    }

    private JsonArray nameReferences(JsonArray bosses, JsonObject nameGroups, String id) {
        var references = new java.util.LinkedHashMap<String, String>();
        for (JsonElement element : bosses) {
            JsonObject group = element.getAsJsonObject();
            if (id.equals(string(group, "nameType"))) {
                String key = bossId(group);
                references.put(key, group.has("name") ? string(group, "name") : key);
            }
        }
        for (var definition : spawn.configuredSpawnDefinitions()) {
            String type = spawn.nameType(definition, Definitions.getNpcDefinition(definition.bossNpcType()));
            if (id.equals(BossNameCatalog.resolvedType(nameGroups.asMap(), type)))
                references.putIfAbsent(definition.key(), definition.displayName());
        }
        JsonArray result = new JsonArray();
        references.forEach((key, name) -> {
            JsonObject reference = new JsonObject();
            reference.addProperty("bossId", key);
            reference.addProperty("bossName", name);
            reference.addProperty("field", "nameType");
            result.add(reference);
        });
        return result;
    }

    private static boolean validLoot(JsonObject value) {
        if (!optionalString(value, "name")) return false;
        if (!value.has("entries") || !value.get("entries").isJsonArray()) return false;
        for (JsonElement element : value.getAsJsonArray("entries")) {
            if (!element.isJsonObject()) return false;
            JsonObject entry = element.getAsJsonObject();
            if (!optionalString(entry, "item")) return false;
            var definition = Definitions.getItemDefinition(string(entry, "item"));
            if (definition == null
                    || !number(entry, "weight", 1, Integer.MAX_VALUE, true)
                    || !number(entry, "minStack", 1, Integer.MAX_VALUE, true)
                    || !number(entry, "maxStack", 1, Integer.MAX_VALUE, true)
                    || !number(entry, "minSpawnLevel", 1, Integer.MAX_VALUE, false)
                    || entry.get("maxStack").getAsInt() < entry.get("minStack").getAsInt()
                    || entry.get("maxStack").getAsInt() > definition.stacksize) return false;
        }
        return true;
    }

    private static boolean validBoss(JsonObject value, JsonObject tables) {
        for (String field : new String[] {"key", "name", "npc", "followerNpc", "nameType", "lootTable",
                "bossLootTable", "followerLootTable", "spawnEnvironment", "bountyCurrency"})
            if (!optionalString(value, field)) return false;
        var npc = npcDefinition(string(value, "npc"));
        if (npc == null) return false;
        String follower = string(value, "followerNpc");
        var followerNpc = follower.isBlank() ? npc : npcDefinition(follower);
        if (followerNpc == null) return false;
        String environment = string(value, "spawnEnvironment");
        if (!environment.isEmpty() && !environment.equals("LAND") && !environment.equals("WATER")) return false;
        if ("WATER".equals(environment) && (!aquatic(npc) || !aquatic(followerNpc))) return false;
        if (!"WATER".equals(environment) && (underwater(npc) || underwater(followerNpc))) return false;
        for (String field : new String[] {"lootTable", "bossLootTable", "followerLootTable"}) {
            String table = string(value, field);
            if (!table.isBlank() && !tables.has(table)) return false;
        }
        for (String field : new String[] {"weight", "bossHealthPerLevel", "followerHealthPerLevel", "minSpawnDistance"})
            if (!number(value, field, 0, Integer.MAX_VALUE, false)) return false;
        for (String field : new String[] {"bossBaseHealth", "followerBaseHealth", "followerLootMaxRolls"})
            if (!number(value, field, 1, Integer.MAX_VALUE, false)) return false;
        if (!number(value, "followerLootChance", 0, 100, false)) return false;
        if (value.has("weapons")) for (JsonElement weapon : value.getAsJsonArray("weapons"))
            if (!identifier(weapon) || Definitions.getItemDefinition(weapon.getAsString()) == null) return false;
        if (value.has("outfits")) for (JsonElement outfit : value.getAsJsonArray("outfits"))
            for (JsonElement clothing : outfit.getAsJsonArray())
                if (!identifier(clothing) || Definitions.getClothingDefinition(clothing.getAsString()) == null) return false;
        return true;
    }

    private static net.risingworld.api.definitions.Npcs.NpcDefinition npcDefinition(String value) {
        var result = Definitions.getNpcDefinition(value);
        if (result != null) return result;
        try { return Definitions.getNpcDefinition(Short.parseShort(value)); }
        catch (NumberFormatException ex) { return null; }
    }

    private static boolean underwater(net.risingworld.api.definitions.Npcs.NpcDefinition npc) {
        return npc.locomotion == net.risingworld.api.definitions.Npcs.Locomotion.UnderwaterSwim
                || npc.locomotion == net.risingworld.api.definitions.Npcs.Locomotion.UnderwaterHover;
    }

    private static boolean aquatic(net.risingworld.api.definitions.Npcs.NpcDefinition npc) {
        return npc.canswim || underwater(npc);
    }

    private static boolean identifier(JsonElement element) {
        return element.isJsonPrimitive() && element.getAsJsonPrimitive().isString() && !element.getAsString().isBlank();
    }

    private static boolean optionalString(JsonObject object, String field) {
        return !object.has(field) || object.get(field).isJsonPrimitive()
                && object.getAsJsonPrimitive(field).isString() && object.get(field).getAsString().length() <= 256;
    }

    private static boolean number(JsonObject object, String field, int min, int max, boolean required) {
        if (!object.has(field)) return !required;
        JsonElement element = object.get(field);
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) return false;
        try {
            long value = new java.math.BigDecimal(element.getAsString()).longValueExact();
            return value >= min && value <= max;
        } catch (ArithmeticException | NumberFormatException ex) { return false; }
    }
}
