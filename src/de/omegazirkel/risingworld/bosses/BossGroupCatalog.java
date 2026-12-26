package de.omegazirkel.risingworld.bosses;

import java.nio.charset.StandardCharsets;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.Gson;

import net.risingworld.api.Plugin;
import net.risingworld.api.definitions.Definitions;
import net.risingworld.api.objects.Npc;

/** File-backed NPC type to name/loot-table mapping from groups.json. */
public final class BossGroupCatalog {
    private List<Definition> groups = new ArrayList<>();
    private boolean disableTypesFallback;

    public boolean load(Plugin plugin) {
        Path path = Path.of(plugin.getPath(), "groups.json");
        try {
            BossUtils.copyRuntimeConfig(plugin, path, "groups.default.json");
            BossGroupCatalog parsed = new Gson().fromJson(Files.readString(path, StandardCharsets.UTF_8), BossGroupCatalog.class);
            try (InputStream input = plugin.getClass().getClassLoader().getResourceAsStream("groups.default.json")) {
                if (input == null) throw new java.io.IOException("Missing packaged groups.default.json");
                BossGroupCatalog defaults = new Gson().fromJson(new String(input.readAllBytes(), StandardCharsets.UTF_8), BossGroupCatalog.class);
                if (parsed != null && parsed.groups != null && defaults != null && defaults.groups != null)
                    for (Definition group : parsed.groups)
                        if (group != null)
                            defaults.groups.stream().filter(fallback ->
                                            fallback.key != null && fallback.key.equalsIgnoreCase(group.key)
                                            || "dummy".equalsIgnoreCase(group.npc)
                                                    && "dummy".equalsIgnoreCase(fallback.npc))
                                    .findFirst().ifPresent(fallback -> {
                                        if (group.outfits == null) group.outfits = fallback.outfits;
                                        if (group.weapons == null) group.weapons = fallback.weapons;
                                    });
            }
            if (parsed == null || parsed.groups == null) throw new IllegalArgumentException("Missing groups array");
            groups = validated(parsed.groups);
            disableTypesFallback = parsed.disableTypesFallback;
            return true;
        } catch (Exception ex) {
            BossUtils.logger().error("Cannot load boss groups: " + ex.getMessage());
            return false;
        }
    }

    record State(List<Definition> groups, boolean disableTypesFallback) { }

    State state() { return new State(groups, disableTypesFallback); }

    void restore(State state) {
        groups = state.groups();
        disableTypesFallback = state.disableTypesFallback();
    }

    boolean useTypesFallback() { return !disableTypesFallback; }

    public List<SpawnDefinition> spawnDefinitions() {
        List<SpawnDefinition> result = new ArrayList<>();
        for (Definition group : groups) {
            var bossNpc = npcDefinition(group.npc);
            if (bossNpc == null) {
                BossUtils.logger().warn("Unknown boss NPC type in groups.json: " + group.npc);
                continue;
            }
            var followerNpc = blank(group.followerNpc) ? bossNpc : npcDefinition(group.followerNpc);
            if (followerNpc == null) {
                BossUtils.logger().warn("Unknown follower NPC type in groups.json for " + group.key + ": "
                        + group.followerNpc + "; using boss NPC type");
                followerNpc = bossNpc;
            }
            result.add(new SpawnDefinition(group.key, blank(group.name) ? bossNpc.name : group.name.trim(),
                    bossNpc.id, followerNpc.id, group.weight == null ? 1 : group.weight,
                    group.nameType, group.lootTable, group.bossBaseHealth,
                    group.bossHealthPerLevel, group.followerBaseHealth, group.followerHealthPerLevel,
                    group.minSpawnDistance, group.outfits, group.weapons, group.lootRules(),
                    "WATER".equalsIgnoreCase(group.spawnEnvironment) ? "WATER" : "LAND"));
        }
        return result;
    }

    public SpawnDefinition spawnDefinition(String key) {
        if (blank(key))
            return null;
        return spawnDefinitions().stream().filter(group -> group.key().equalsIgnoreCase(key)).findFirst().orElse(null);
    }

    // A missing override inherits Bosses settings. An explicit empty code follows Wallet.
    String bountyCurrency(String key, String global) {
        for (Definition group : groups) {
            if (group.key.equalsIgnoreCase(key))
                return group.bountyCurrency == null ? global : group.bountyCurrency.trim();
        }
        return global;
    }

    public String definitionKey(Npc npc) {
        Definition group = find(npc);
        return group == null ? null : group.key;
    }

    public String nameType(Npc npc) { return nameType(npc == null ? null : npc.getDefinition()); }

    String nameType(net.risingworld.api.definitions.Npcs.NpcDefinition npc) { Definition group = find(npc); return group == null || blank(group.nameType) ? null : group.nameType; }
    public String lootTable(Npc npc, String fallback) { Definition group = find(npc); return group == null || blank(group.lootTable) ? fallback : group.lootTable; }
    private Definition find(Npc npc) {
        return npc == null ? null : find(npc.getDefinition());
    }

    private Definition find(net.risingworld.api.definitions.Npcs.NpcDefinition npc) {
        if (npc == null || npc.name == null) return null;
        return groups.stream().filter(group -> sameNpc(group.npc, npc.id)).findFirst().orElse(null);
    }

    private List<Definition> validated(List<Definition> parsed) {
        Map<String, Definition> unique = new LinkedHashMap<>();
        for (Definition group : parsed) {
            if (group == null || blank(group.npc)) {
                BossUtils.logger().warn("Ignoring group without an NPC type in groups.json");
                continue;
            }
            if (!blank(group.spawnEnvironment) && !"LAND".equalsIgnoreCase(group.spawnEnvironment)
                    && !"WATER".equalsIgnoreCase(group.spawnEnvironment)) {
                BossUtils.logger().warn("Ignoring group with invalid spawn environment: " + group.key);
                continue;
            }
            group.key = blank(group.key) ? group.npc.trim().toLowerCase(Locale.ROOT) : group.key.trim();
            String normalizedKey = group.key.toLowerCase(Locale.ROOT);
            if (unique.containsKey(normalizedKey)) {
                BossUtils.logger().warn("Ignoring duplicate group key in groups.json: " + group.key);
                continue;
            }
            group.weight = nonNegative(group.weight, group.key, "weight");
            group.bossBaseHealth = positive(group.bossBaseHealth, group.key, "bossBaseHealth");
            group.bossHealthPerLevel = nonNegative(group.bossHealthPerLevel, group.key, "bossHealthPerLevel");
            group.followerBaseHealth = positive(group.followerBaseHealth, group.key, "followerBaseHealth");
            group.followerHealthPerLevel = nonNegative(group.followerHealthPerLevel, group.key,
                    "followerHealthPerLevel");
            group.minSpawnDistance = nonNegative(group.minSpawnDistance, group.key, "minSpawnDistance");
            unique.put(normalizedKey, group);
        }
        return new ArrayList<>(unique.values());
    }

    private Integer positive(Integer value, String key, String field) {
        if (value == null || value > 0)
            return value;
        BossUtils.logger().warn("Ignoring non-positive " + field + " override for group " + key);
        return null;
    }

    private Integer nonNegative(Integer value, String key, String field) {
        if (value == null || value >= 0)
            return value;
        BossUtils.logger().warn("Ignoring negative " + field + " override for group " + key);
        return null;
    }

    private boolean sameNpc(String configured, short npcId) {
        var definition = npcDefinition(configured);
        return definition != null && definition.id == npcId;
    }

    private net.risingworld.api.definitions.Npcs.NpcDefinition npcDefinition(String configured) {
        if (blank(configured))
            return null;
        var definition = Definitions.getNpcDefinition(configured.trim());
        if (definition == null)
            try {
                definition = Definitions.getNpcDefinition(Short.parseShort(configured.trim()));
            } catch (NumberFormatException ignored) {
            }
        return definition;
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }

    public record SpawnDefinition(String key, String displayName, short bossNpcType, short followerNpcType,
            int weight, String nameType, String lootTable, Integer bossBaseHealth, Integer bossHealthPerLevel,
            Integer followerBaseHealth, Integer followerHealthPerLevel, Integer minSpawnDistance,
            List<List<String>> outfits, List<String> weapons, BossGroupLoot.Rules lootRules, String spawnEnvironment) {
    }

    static final class Definition {
        String key, name, npc, followerNpc, nameType, lootTable, bossLootTable, followerLootTable, spawnEnvironment;
        String bountyCurrency;
        Integer followerLootChance, followerLootMaxRolls;
        Integer weight, bossBaseHealth, bossHealthPerLevel, followerBaseHealth, followerHealthPerLevel,
                minSpawnDistance;
        List<List<String>> outfits;
        List<String> weapons;

        BossGroupLoot.Rules lootRules() {
            String bossTable = tableKey(bossLootTable);
            String followerTable = tableKey(followerLootTable);
            if (bossTable == null && followerTable == null)
                return null;
            int chance = followerLootChance == null ? 50 : Math.clamp(followerLootChance, 0, 100);
            int cap = followerLootMaxRolls == null ? 5 : Math.max(1, followerLootMaxRolls);
            return new BossGroupLoot.Rules(bossTable, followerTable, chance, cap);
        }

        private static String tableKey(String value) {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }
}
