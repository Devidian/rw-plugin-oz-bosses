package de.omegazirkel.risingworld.bosses;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.risingworld.api.Plugin;

/** File-backed boss and follower names from names.json. */
public final class BossNameCatalog {
    private Map<String, Map<String, Map<String, NameSet>>> types = new LinkedHashMap<>();
    private final transient Random random = new Random();

    public boolean load(Plugin plugin) {
        Path path = Path.of(plugin.getPath(), "names.json");
        try {
            BossUtils.copyRuntimeConfig(plugin, path, "names.default.json");
            JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject entries = root.getAsJsonObject("types");
            if (entries == null || entries.entrySet().stream().anyMatch(entry -> !validGroup(entry.getValue())))
                throw new IllegalArgumentException("Invalid names.json groups");
            types = new Gson().fromJson(root, BossNameCatalog.class).types;
            return true;
        } catch (Exception ex) {
            BossUtils.logger().error("Cannot load boss names: " + ex.getMessage());
            return false;
        }
    }

    BossNameCatalog snapshot(String type) {
        BossNameCatalog snapshot = new BossNameCatalog();
        String selected = resolvedType(types, type);
        if (types.containsKey(selected)) snapshot.types.put("dummy", types.get(selected));
        return snapshot;
    }

    void restore(BossNameCatalog previous) {
        types = previous.types;
    }

    BossNameCatalog current() {
        BossNameCatalog copy = new BossNameCatalog();
        copy.types = types;
        return copy;
    }

    // The catalog map is replaced on load, so snapshots can retain the original lists.
    static String resolvedType(Map<String, ?> groups, String type) {
        return groups.containsKey(type) ? type : "dummy";
    }

    static boolean validGroup(JsonElement group) {
        if (!group.isJsonObject()) return false;
        for (String gender : List.of("male", "female", "any")) {
            JsonElement roles = group.getAsJsonObject().get(gender);
            if (roles == null) continue;
            if (!roles.isJsonObject()) return false;
            for (String role : List.of("boss", "follower")) {
                JsonElement set = roles.getAsJsonObject().get(role);
                if (set == null) continue;
                if (!set.isJsonObject()) return false;
                for (String field : List.of("prefixes", "names")) {
                    JsonElement values = set.getAsJsonObject().get(field);
                    if (values == null) continue;
                    if (!values.isJsonArray()) return false;
                    for (JsonElement value : values.getAsJsonArray())
                        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                                || value.getAsString().length() > 256 || value.getAsString().isBlank()) return false;
                }
            }
        }
        // Neutral NPCs can fall back to any gender present in the file.
        return group.getAsJsonObject().keySet().stream().allMatch(List.of("male", "female", "any")::contains);
    }

    public String boss(String type, String gender) { NameSet set = randomSet(type, gender, "boss"); String prefix = set.prefixes.isEmpty() ? "Boss" : random(set.prefixes); String name = set.names.isEmpty() ? "" : random(set.names); return (prefix + " " + name).trim(); }
    public List<String> followers(String type, String gender) { List<String> names = sets(type, gender, "follower").stream().flatMap(BossNameCatalog::followerNames).distinct().toList(); return names.isEmpty() ? List.of("Follower") : names; }
    private static java.util.stream.Stream<String> followerNames(NameSet set) {
        if (set.prefixes.isEmpty()) return set.names.stream();
        if (set.names.isEmpty()) return set.prefixes.stream();
        return java.util.stream.IntStream.range(0, Math.max(set.names.size(), set.prefixes.size()))
                .mapToObj(index -> set.prefixes.get(index % set.prefixes.size()) + " "
                        + set.names.get(index % set.names.size()));
    }

    public boolean isBossOrFollowerName(String type, String gender, String name) { return name != null && !name.isBlank() && (isBossName(type, gender, name) || followers(type, gender).contains(name)); }
    public boolean isBossName(String type, String gender, String name) { return name != null && sets(type, gender, "boss").stream().flatMap(set -> set.prefixes.stream()).anyMatch(prefix -> name.startsWith(prefix + " ")); }
    private NameSet randomSet(String type, String gender, String role) { List<NameSet> sets = sets(type, gender, role); return sets.isEmpty() ? new NameSet() : sets.get(random.nextInt(sets.size())); }
    private List<NameSet> sets(String type, String gender, String role) {
        Map<String, Map<String, NameSet>> byGender = types.get(resolvedType(types, type));
        if (byGender == null || byGender.isEmpty()) return List.of();
        Map<String, NameSet> exact = byGender.get(gender);
        if (exact != null) return List.of(exact.getOrDefault(role, new NameSet()));
        Map<String, NameSet> any = byGender.get("any");
        if (any != null) return List.of(any.getOrDefault(role, new NameSet()));
        if ("any".equals(gender))
            return byGender.values().stream().map(roles -> roles.get(role)).filter(java.util.Objects::nonNull).toList();
        Map<String, NameSet> fallback = byGender.values().iterator().next();
        return List.of(fallback.getOrDefault(role, new NameSet()));
    }
    private String random(List<String> values) { return values.get(random.nextInt(values.size())); }
    private static final class NameSet { List<String> prefixes = new ArrayList<>(), names = new ArrayList<>(); }
}
