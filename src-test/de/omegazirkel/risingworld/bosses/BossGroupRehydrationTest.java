package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertFalse;

import java.sql.DriverManager;
import java.util.HashMap;

import org.junit.Test;

public class BossGroupRehydrationTest {
    @Test public void failedPersistenceLoadDoesNotSignalSuccessfulRecovery() throws Exception {
        var database = DriverManager.getConnection("jdbc:sqlite::memory:");
        database.close();
        var active = new HashMap<Integer, BossGroup>();
        var persistence = new BossGroupPersistence(database, active);
        var handler = new BossGroupRehydrationHandler(active, new HashMap<>(), new HashMap<>(), persistence, null, null);
        assertFalse(handler.rehydrate());
    }
}
