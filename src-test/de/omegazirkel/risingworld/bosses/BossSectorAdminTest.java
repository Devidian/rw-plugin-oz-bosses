package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.sql.DriverManager;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import net.risingworld.api.utils.Vector3f;

public class BossSectorAdminTest {
    @Test
    public void savingSectorThreatInsertsAndUpdatesOnlyThatSector() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            var repository = new BossStateRepository(db);
            repository.initialize();
            var sector = new BossSector("1,2", 1, 2);
            sector.position = new Vector3f(32, 90, 64);
            sector.threat = 10_000;
            repository.saveSector(sector);
            var other = new BossSector("3,4", 3, 4);
            other.threat = 500;
            repository.saveSector(other);

            sector.threat = 0;
            repository.saveSector(sector);
            var loaded = new HashMap<String, BossSector>();
            repository.load(loaded, new HashMap<>());

            assertEquals(2, loaded.size());
            assertEquals(0, loaded.get(sector.key).threat);
            assertEquals(sector.position, loaded.get(sector.key).position);
            assertEquals(500, loaded.get(other.key).threat);
        }
    }

    @Test
    public void manualLevelUpDoesNotConsumeThreatWithoutAnActiveGroupInThatSector() {
        var sector = new BossSector("1,2", 1, 2);
        sector.threat = 10_000;
        var finished = new BossGroup(1, sector, "Finished");
        finished.finished = true;
        var elsewhere = new BossGroup(2, new BossSector("3,4", 3, 4), "Elsewhere");
        var spawn = new BossSpawnHandler(null, Map.of(1, finished, 2, elsewhere), Map.of(), Map.of(), Map.of(),
                PluginSettings::new, null, null, null, null, null, null);

        assertFalse(spawn.levelUpRandomGroup(sector));
        assertEquals(10_000, sector.threat);
    }

    @Test
    public void pushingThreatUsesTheGivenThresholdAndSaturatesAtTheStorageLimit() {
        var sector = new BossSector("1,2", 1, 2);
        sector.threat = 2_500;
        BossThreatService.addThreat(sector, 10_000);
        assertEquals(12_500, sector.threat);
        BossThreatService.addThreat(sector, Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, sector.threat);
        BossThreatService.addThreat(sector, 1);
        assertEquals(Integer.MAX_VALUE, sector.threat);
    }

    @Test
    public void spawnChanceStaysWithinBoundsForLargeThreatAndThresholds() {
        var sector = new BossSector("1,2", 1, 2);
        var settings = new PluginSettings();
        settings.maxBossesPerSector = -1;
        settings.threshold = 1;
        settings.spawnChance = 100;
        sector.threat = Integer.MAX_VALUE;
        assertEquals(100, BossState.spawnChance(sector, settings));

        settings.threshold = 2_000_000_000;
        sector.active = 2;
        assertEquals(0, BossState.spawnChance(sector, settings));
    }
}
