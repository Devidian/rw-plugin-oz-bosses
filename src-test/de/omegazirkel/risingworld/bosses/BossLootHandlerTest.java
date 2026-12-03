package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

import com.google.gson.Gson;

import de.omegazirkel.risingworld.bosses.BossLootHandler.LootCatalog;
import de.omegazirkel.risingworld.bosses.BossLootHandler.LootDrop;
import de.omegazirkel.risingworld.bosses.BossLootHandler.LootEntry;

public class BossLootHandlerTest {
    private static final long BOSS = 10L;
    private static final long FOLLOWER = 11L;
    private final LootCatalog catalog = new LootCatalog();

    @Test
    public void bossFirstAndBossLastUseStoredRoleAndParticipationAtThatKill() {
        catalog.groups.put("boss", List.of(entry("goldore", 1, 1)));
        catalog.groups.put("follower", List.of(entry("bread", 2, 1)));
        BossGroup group = group(100);
        group.level = 2;
        group.damage.put(39, 50L);

        assertRolls(catalog.rollDeath(group, BOSS, fixed(99)), "goldore", 2);
        group.damage.put(40, 100L);
        assertRolls(catalog.rollDeath(group, FOLLOWER, fixed(99)), "bread", 2);

        BossGroup bossLast = group(100);
        bossLast.level = 2;
        bossLast.damage.put(39, 50L);
        assertRolls(catalog.rollDeath(bossLast, FOLLOWER, fixed(99)), "bread", 2);
        bossLast.damage.put(40, 100L);
        assertRolls(catalog.rollDeath(bossLast, BOSS, fixed(99)), "goldore", 4);
    }

    @Test
    public void followerChanceIsCheckedOnceAndRollsIncreaseToTheCap() {
        catalog.groups.put("follower", List.of(entry("bread", 2, 1)));
        var group = group(50);
        assertTrue(catalog.rollDeath(group, FOLLOWER, fixed(50)).isEmpty());
        assertRolls(catalog.rollDeath(group, FOLLOWER, fixed(49)), "bread", 1);
        group.level++;
        assertRolls(catalog.rollDeath(group, FOLLOWER, fixed(49)), "bread", 2);
        group.level = 9;
        var random = new Random() {
            int chanceChecks;

            @Override public int nextInt(int bound) {
                if (bound == 100)
                    assertEquals(0, chanceChecks++);
                return 0;
            }
        };
        assertRolls(catalog.rollDeath(group, FOLLOWER, random), "bread", 3);
        assertTrue(catalog.rollDeath(group(0), FOLLOWER, fixed(0)).isEmpty());
    }

    @Test
    public void levelThresholdIsInclusiveAndAppliesBeforeWeighting() {
        var group = group(100);
        LootEntry common = entry("bread", 2, 1);
        LootEntry rare = entry("coal", 3, 2);
        rare.weight = 900;
        catalog.groups.put("follower", List.of(rare, common));
        assertRolls(catalog.rollDeath(group, FOLLOWER, fixed(0)), "bread", 1);
        catalog.groups.put("follower", List.of(rare));
        assertTrue(catalog.rollDeath(group, FOLLOWER, fixed(0)).isEmpty());
        group.level++;
        assertRolls(catalog.rollDeath(group, FOLLOWER, fixed(0)), "coal", 2);
        assertEquals(1, new Gson().fromJson("{\"item\":\"bread\"}", LootEntry.class).minSpawnLevel);
    }

    @Test
    public void keepsBossBonusSequenceAndClampsBothStackBounds() {
        LootEntry entry = entry("goldore", 1, 1);
        entry.minStack = 50;
        entry.maxStack = 80;
        catalog.groups.put("boss", List.of(entry));
        var drops = catalog.rollDeath(group(100), BOSS, fixed(0));
        assertRolls(drops, "goldore", 4);
        assertTrue(drops.stream().allMatch(drop -> drop.stack() == 10));
        entry.minStack = 2;
        entry.maxStack = 5;
        assertEquals(2, entry.rollStack(fixed(0)));
        assertEquals(5, entry.rollStack(fixed(99)));
    }

    @Test
    public void oldGroupUsesLegacyLootAndUnknownRoleTableDoesNotFallBack() {
        BossGroupCatalog.Definition legacy = new Gson().fromJson(
                "{\"npc\":\"bandit\",\"lootTable\":\"bandit\"}", BossGroupCatalog.Definition.class);
        assertNull(legacy.lootRules());
        catalog.groups.put("default", List.of(entry("bread", 2, 1)));
        assertRolls(catalog.roll("bandit", 1, 1, true, true, fixed(99)), "bread", 1);
        assertTrue(catalog.rollDeath(group(100), BOSS, fixed(99)).isEmpty());
    }

    @Test
    public void onlyUnacceptedItemsContinueToOverflow() {
        var drop = new LootDrop((short) 4, 5, "coal");
        var other = new LootDrop((short) 5, 2, "bread");
        List<LootDrop> rolls = List.of(drop, drop, other);
        List<LootDrop> submitted = new ArrayList<>();
        var leftover = BossLootHandler.undelivered(rolls, next -> {
            submitted.add(next);
            return switch (submitted.size()) {
                case 1 -> 5;
                case 2 -> 3;
                default -> 0;
            };
        });
        assertEquals(rolls, submitted);
        assertEquals(List.of(new LootDrop((short) 4, 2, "coal"), other), leftover);
        assertEquals(rolls, BossLootHandler.undelivered(rolls, next -> 0));
        assertTrue(BossLootHandler.undelivered(rolls, LootDrop::stack).isEmpty());
    }

    private static BossGroup group(int chance) {
        BossGroup group = new BossGroup(1, null, "Boss");
        group.boss = BOSS;
        group.loot.rules = new BossGroupLoot.Rules("boss", "follower", chance, 3);
        return group;
    }

    private static LootEntry entry(String item, int id, int level) {
        LootEntry entry = new LootEntry();
        entry.item = item;
        entry.itemId = (short) id;
        entry.weight = 1;
        entry.minSpawnLevel = level;
        entry.stackLimit = 10;
        return entry;
    }

    private static Random fixed(int chance) {
        return new Random() {
            @Override public int nextInt(int bound) { return Math.min(chance, bound - 1); }
            @Override public long nextLong(long bound) { return 0; }
        };
    }

    private static void assertRolls(List<LootDrop> drops, String name, int count) {
        assertEquals(count, drops.size());
        assertTrue(drops.stream().allMatch(drop -> name.equals(drop.name())));
    }
}
