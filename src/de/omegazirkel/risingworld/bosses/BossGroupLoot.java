package de.omegazirkel.risingworld.bosses;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

import de.omegazirkel.risingworld.bosses.BossLootHandler.LootDrop;
import net.risingworld.api.utils.Vector3f;

/** Per-encounter loot rules and outstanding rolls, stored in the group snapshot. */
final class BossGroupLoot {
    Rules rules;
    BossGroupCatalog.SpawnDefinition definition;
    BossLootHandler.LootCatalog catalog;
    BossNameCatalog names;
    final Map<Long, List<LootDrop>> pending = new LinkedHashMap<>();
    Vector3f position;
    transient int scheduledDeliveries;

    record Rules(String bossTable, String followerTable, int followerChance, int followerMaxRolls) {
        int followerRolls(int level, RandomGenerator random) {
            if (followerTable == null || random.nextInt(100) >= followerChance)
                return 0;
            return Math.min(Math.max(1, level), followerMaxRolls);
        }
    }
}
