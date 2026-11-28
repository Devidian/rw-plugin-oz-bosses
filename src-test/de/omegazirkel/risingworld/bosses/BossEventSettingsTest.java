package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;

public class BossEventSettingsTest {
    @Test
    public void disabledEventLoadsFromWorldSettingsWithoutAffectingOtherEvents() throws Exception {
        Path world = Files.createTempFile("boss-event-settings", ".json");
        try {
            Files.writeString(world, "{\"boss\":{\"types\":\"1\"},\"eventLogs\":{\"tc.bosses.announce.spawn.enabled\":false}}");
            PluginSettings settings = PluginSettings.load(world);
            var entries = settings.eventLogs.entries(world);
            assertEquals("false", entries.stream().filter(entry -> entry.getKey().equals(
                    "eventLogs.tc.bosses.announce.spawn.enabled")).findFirst().orElseThrow().getValue());
            assertEquals("true", entries.stream().filter(entry -> entry.getKey().equals(
                    "eventLogs.tc.bosses.announce.defeat.enabled")).findFirst().orElseThrow().getValue());
            AtomicBoolean constructed = new AtomicBoolean();
            assertFalse(settings.eventLogs.publish("tc.bosses.announce.spawn", () -> {
                constructed.set(true);
                return null;
            }));
            assertFalse(constructed.get());
        } finally {
            Files.deleteIfExists(world);
        }
    }
}
