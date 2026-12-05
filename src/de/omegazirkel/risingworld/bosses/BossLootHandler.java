package de.omegazirkel.risingworld.bosses;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.ToLongFunction;
import java.util.random.RandomGenerator;

import com.google.gson.GsonBuilder;

import de.omegazirkel.risingworld.tools.I18n;
import net.risingworld.api.Plugin;
import net.risingworld.api.World;
import net.risingworld.api.definitions.Definitions;
import net.risingworld.api.events.player.PlayerObjectInteractionEvent;
import net.risingworld.api.objects.Player;
import net.risingworld.api.objects.Storage;
import net.risingworld.api.objects.Corpse;
import net.risingworld.api.objects.world.ObjectElement;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector3f;

/** Loads loot tables, creates loot sacks and delivers their contents. */
public final class BossLootHandler {
    private final Plugin plugin;
    private final BossDebugService debug;
    private final I18n i18n;
    private final Random random = new Random();
    private final Map<Long, Long> lootSacks = new LinkedHashMap<>();
    private final Map<Long, PendingLootSack> pendingLootSacks = new LinkedHashMap<>();
    private LootCatalog catalog = new LootCatalog();

    public BossLootHandler(Plugin plugin, BossDebugService debug, I18n i18n) {
        this.plugin = plugin;
        this.debug = debug;
        this.i18n = i18n;
    }

    public boolean load() {
        Path path = Path.of(plugin.getPath(), "loot.json");
        try {
            BossUtils.copyRuntimeConfig(plugin, path, "loot.default.json");
            LootCatalog candidate = new GsonBuilder().setPrettyPrinting().create()
                    .fromJson(Files.readString(path, StandardCharsets.UTF_8), LootCatalog.class);
            if (candidate == null || candidate.groups == null)
                throw new IllegalArgumentException("Missing loot groups");
            validateCatalog(candidate);
            catalog = candidate;
            return true;
        } catch (Exception ex) {
            BossUtils.logger().error("Cannot load boss loot table: " + ex.getMessage());
            return false;
        }
    }

    private void validateCatalog(LootCatalog catalog) {
        int valid = 0;
        for (var table : catalog.groups.entrySet()) {
            List<LootEntry> entries = table.getValue();
            if (entries == null)
                continue;
            entries.removeIf(entry -> {
                if (entry != null && entry.item != null && !entry.item.isBlank() && entry.weight > 0) {
                    var definition = Definitions.getItemDefinition(entry.item);
                    if (definition != null) {
                        entry.itemId = definition.id;
                        entry.stackLimit = Math.max(1, definition.stacksize);
                        return false;
                    }
                }
                BossUtils.logger().warn("Ignoring invalid loot entry in " + table.getKey());
                return true;
            });
            valid += entries.size();
        }
        BossUtils.logger().info("Loaded " + valid + " valid boss loot entries.");
    }

    List<LootDrop> rollDeath(BossGroup group, long npcId) {
        return reportRolls((group.loot.catalog == null ? catalog : group.loot.catalog).rollDeath(group, npcId, random));
    }

    LootCatalog currentCatalog() { return catalog; }

    void restoreCatalog(LootCatalog previous) { catalog = previous; }

    LootCatalog snapshot(BossGroup group) {
        LootCatalog copy = new LootCatalog();
        List<String> keys = new ArrayList<>();
        if (group.loot.rules == null) {
            keys.add(group.lootKey);
            keys.add("default");
        } else {
            if (group.loot.rules.bossTable() != null) keys.add(group.loot.rules.bossTable());
            if (group.loot.rules.followerTable() != null) keys.add(group.loot.rules.followerTable());
        }
        for (String key : keys) {
            List<LootEntry> entries = catalog.groups.get(key);
            if (entries != null) copy.groups.put(key, new ArrayList<>(entries));
        }
        return copy;
    }

    static int bossRollCount(int level, int participants) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(1, level) * Math.max(1, participants));
    }

    Storage corpseStorage(long storageId, Corpse corpse) {
        if (storageId <= 0 || corpse == null || !corpse.isValid())
            return null;
        return World.getStorage(storageId);
    }

    List<LootDrop> deliver(Storage storage, List<LootDrop> drops) {
        return undelivered(drops, drop -> {
            // addItem may merge into an existing stack and return that whole stack.
            long before = itemCount(storage, drop.itemId());
            storage.addItem(drop.itemId(), 0, drop.stack());
            return itemCount(storage, drop.itemId()) - before;
        });
    }

    private long itemCount(Storage storage, short id) {
        long count = 0;
        for (var item : storage.getItems())
            if (item != null && item.getTypeID() == id && item.getVariant() == 0)
                count += item.getStack();
        return count;
    }

    static List<LootDrop> undelivered(List<LootDrop> drops, ToLongFunction<LootDrop> insert) {
        List<LootDrop> remaining = new ArrayList<>();
        for (int i = 0; i < drops.size(); i++) {
            LootDrop drop = drops.get(i);
            try {
                int accepted = (int) Math.clamp(insert.applyAsLong(drop), 0L, (long) drop.stack());
                if (accepted < drop.stack())
                    remaining.add(new LootDrop(drop.itemId(), drop.stack() - accepted, drop.name()));
            } catch (RuntimeException ex) {
                BossUtils.logger().error("Could not verify boss loot transfer for " + drop.name() + ": " + ex.getMessage());
                // Its outcome is unknown. Preserve only rolls for which no insert was attempted.
                remaining.addAll(drops.subList(i + 1, drops.size()));
                break;
            }
        }
        return remaining;
    }

    OverflowSack prepareOverflowSack(Vector3f position, String bossName, List<LootDrop> drops) {
        var definition = lootObjectDefinition();
        if (drops.isEmpty() || position == null || definition == null)
            return null;
        var sack = World.createObject(definition.id, 0, definition.defaultcolor, position, new Quaternion(),
                new Vector3f(0.7f, 0.7f, 0.7f));
        if (sack == null)
            return null;
        Storage storage = null;
        boolean ready = false;
        try {
            storage = World.createStorage(Math.max(7, drops.size()), false);
            if (storage == null)
                return null;
            storage.setName(BossUtils.replace(i18n.get("tc.bosses.loot.sack.name", "de"), "PH_BOSS", bossName));
            // The new storage starts empty. A private slot per roll avoids altering any existing stack.
            for (int slot = 0; slot < drops.size(); slot++) {
                LootDrop drop = drops.get(slot);
                var inserted = storage.addItemToSlot(drop.itemId(), 0, drop.stack(), slot);
                if (inserted == null || inserted.getStack() != drop.stack())
                    return null;
            }
            ready = true;
            return new OverflowSack(sack, storage);
        } catch (RuntimeException ex) {
            BossUtils.logger().error("Cannot prepare boss overflow sack: " + ex.getMessage());
            return null;
        } finally {
            if (!ready) {
                if (storage != null)
                    storage.clear();
                sack.destroy(true);
            }
        }
    }

    void registerOverflowSack(long objectId, long storageId) {
        lootSacks.put(objectId, storageId);
    }

    record OverflowSack(ObjectElement object, Storage storage) {
        void discard() {
            storage.clear();
            object.destroy(true);
        }
    }

    public void createLootSack(Vector3f position, String bossName, String groupType, int level,
            int participatingPlayers) {
        createLootSack(position, bossName, groupType, level, participatingPlayers, null);
    }

    void createLootSack(Vector3f position, String bossName, String groupType, int level,
            int participatingPlayers, LootCatalog snapshot) {
        var definition = lootObjectDefinition();
        if (definition == null) {
            BossUtils.logger().error("No loot sack object definition found.");
            return;
        }
        var sack = World.createObject(definition.id, 0, definition.defaultcolor, position, new Quaternion(),
                new Vector3f(0.7f, 0.7f, 0.7f));
        if (sack == null)
            return;
        Storage storage = World.createStorage(Math.max(7, (int) Math.min(Integer.MAX_VALUE, (long) bossRollCount(level, participatingPlayers) + 3)), false);
        sack.setInfo(storage.getID());
        debug.debugAdmins("tc.bosses.debug.loot.sack.created", "PH_BOSS", bossName);
        int guaranteedDrops = bossRollCount(level, participatingPlayers);
        lootSacks.put(sack.getGlobalID(), storage.getID());
        pendingLootSacks.put(sack.getGlobalID(), new PendingLootSack(bossName, reportRolls((snapshot == null ? catalog : snapshot).roll(groupType, level, guaranteedDrops, true, true, random))));
    }

    public void openLootSack(PlayerObjectInteractionEvent event) {
        Long storageId = lootSacks.get(event.getGlobalID());
        if (storageId == null)
            return;
        event.setCancelled(true);
        PendingLootSack pending = pendingLootSacks.remove(event.getGlobalID());
        if (pending != null && !populateLootSack(storageId, pending.bossName(), pending.drops())) {
            grantLootFallback(event.getPlayer(), event.getObject().getWorldPosition(), pending.drops());
            lootSacks.remove(event.getGlobalID());
            event.getObject().destroy(true);
            return;
        }
        event.getPlayer().showStorage(storageId);
    }

    private List<LootDrop> reportRolls(List<LootDrop> drops) {
        for (LootDrop drop : drops)
            debug.debugAdmins("tc.bosses.debug.loot.added", "PH_AMOUNT", Integer.toString(drop.stack()), "PH_ITEM",
                    drop.name());
        return drops;
    }

    private boolean populateLootSack(long storageId, String bossName, List<LootDrop> drops) {
        Storage storage = World.getStorage(storageId);
        if (storage == null) {
            BossUtils.logger().error("Loot sack storage was not available for " + storageId);
            return false;
        }
        storage.setName(BossUtils.replace(i18n.get("tc.bosses.loot.sack.name", "de"), "PH_BOSS", bossName));
        storage.clear();
        for (LootDrop drop : drops) {
            if (storage.addItem(drop.itemId(), 0, drop.stack()) == null) {
                storage.clear();
                debug.debugAdmins("tc.bosses.debug.loot.rejected", "PH_ITEM", drop.name());
                return false;
            }
        }
        return true;
    }

    private void grantLootFallback(Player player, Vector3f position, List<LootDrop> drops) {
        for (LootDrop drop : drops)
            if (player.getInventory().addItem(drop.itemId(), 0, drop.stack()) == null)
                World.spawnItem(drop.itemId(), 0, drop.stack(), position, new Quaternion(), false);
        player.sendTextMessage(BossUtils.message(i18n, "tc.bosses.loot.fallback", player));
        debug.debug(player, "tc.bosses.debug.loot.fallback");
    }

    private net.risingworld.api.definitions.Objects.ObjectDefinition lootObjectDefinition() {
        for (String name : List.of("clothsack", "sack", "bag", "lootbag", "chest", "crate")) {
            var definition = Definitions.getObjectDefinition(name);
            if (definition != null)
                return definition;
        }
        return null;
    }

    public record LootDrop(short itemId, int stack, String name) {
    }

    private record PendingLootSack(String bossName, List<LootDrop> drops) {
    }

    static final class LootEntry {
        String item;
        int weight;
        int minStack;
        int maxStack;
        int minSpawnLevel = 1;
        short itemId;
        int stackLimit;

        int rollStack(RandomGenerator random) {
            int min = Math.clamp(minStack, 1, stackLimit);
            int max = Math.clamp(maxStack, min, stackLimit);
            return min + random.nextInt(max - min + 1);
        }
    }

    static final class LootCatalog {
        Map<String, List<LootEntry>> groups = new LinkedHashMap<>();

        List<LootDrop> rollDeath(BossGroup group, long npcId, RandomGenerator random) {
            var rules = group.loot.rules;
            if (rules == null)
                return List.of();
            if (npcId == group.boss)
                return roll(rules.bossTable(), group.level, bossRollCount(group.level, group.damage.size()),
                        true, false, random);
            return roll(rules.followerTable(), group.level, rules.followerRolls(group.level, random),
                    false, false, random);
        }

        List<LootDrop> roll(String table, int level, int rolls, boolean bonus, boolean legacy,
                RandomGenerator random) {
            List<LootEntry> eligible = eligible(table, level, legacy);
            if (eligible.isEmpty() || rolls == 0)
                return List.of();
            long totalWeight = eligible.stream().mapToLong(entry -> entry.weight).sum();
            List<LootDrop> drops = new ArrayList<>();
            for (int roll = 0; roll < rolls; roll++)
                drops.add(rollDrop(eligible, totalWeight, random));
            if (bonus)
                for (int chance = 75; chance > 0 && random.nextInt(100) < chance; chance -= 25)
                    drops.add(rollDrop(eligible, totalWeight, random));
            return drops;
        }

        private LootDrop rollDrop(List<LootEntry> entries, long totalWeight, RandomGenerator random) {
            LootEntry entry = choose(entries, random.nextLong(totalWeight));
            return new LootDrop(entry.itemId, entry.rollStack(random), entry.item);
        }

        List<LootEntry> eligible(String table, int level, boolean legacy) {
            if (table == null)
                return List.of();
            List<LootEntry> entries = legacy ? groups.getOrDefault(table, groups.get("default")) : groups.get(table);
            if (entries == null)
                return List.of();
            return entries.stream().filter(entry -> Math.max(1, level) >= Math.max(1, entry.minSpawnLevel)).toList();
        }

        static LootEntry choose(List<LootEntry> entries, long weightIndex) {
            for (LootEntry entry : entries) {
                weightIndex -= entry.weight;
                if (weightIndex < 0)
                    return entry;
            }
            throw new IllegalArgumentException("Loot weight index exceeds table weight");
        }
    }
}
