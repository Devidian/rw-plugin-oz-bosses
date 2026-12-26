package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class BossInformantServiceTest {
    @Test
    public void migratesOldInformantsAndRetainsCurrencyOnReopening() throws Exception {
        try (var db = java.sql.DriverManager.getConnection("jdbc:sqlite::memory:")) {
            try (var statement = db.createStatement()) {
                statement.executeUpdate("""
                        CREATE TABLE boss_informants (npc_id INTEGER PRIMARY KEY, name TEXT, male INTEGER,
                        x REAL, y REAL, z REAL, rx REAL, ry REAL, rz REAL, rw REAL, account_id TEXT)
                        """);
                statement.executeUpdate("INSERT INTO boss_informants VALUES (1,'Ada',0,1,2,3,0,0,0,1,'account')");
            }
            var repository = new BossInformantRepository(db);
            repository.initialize();
            assertEquals("", repository.find(1).orElseThrow().currency());
            repository.setCurrency(1, "OZSC");
            var reopened = new BossInformantRepository(db);
            reopened.initialize();
            var informant = reopened.find(1).orElseThrow();
            assertEquals("OZSC", informant.currency());
            assertEquals("account", informant.accountId());
            reopened.save(informant);
            assertEquals(informant, reopened.find(1).orElseThrow());
        }
    }

    @Test
    public void mailSubjectFitsTheSuppliedMailLimitAndRejectsMarkup() {
        String subject = BossInformantService.mailSubject("Kopfgeldjäger-Information: <Ancient Warlord>", 25);

        assertEquals(25, subject.length());
        assertFalse(subject.contains("<"));
        assertFalse(subject.contains(">"));
    }

    @Test
    public void mailSubjectHasAFallbackWhenTranslationIsMissing() {
        assertEquals("Boss report", BossInformantService.mailSubject(null, 50));
    }

    @Test
    public void mailSubjectPreservesLongerSubjectsWhenMailAllowsThem() {
        String subject = "Kopfgeldjäger-Information: Ancient Warlord";

        assertEquals(subject, BossInformantService.mailSubject(subject, 50));
    }
}
