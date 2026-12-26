package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import com.google.gson.Gson;

public class BossBountyCurrencyTest {
    @Test public void groupMayInheritFollowWalletOrOverrideWithoutFallback() {
        var catalog = new Gson().fromJson("""
                {"groups":[{"key":"bear","bountyCurrency":""},{"key":"polar","bountyCurrency":"ICE"},
                           {"key":"bandit","bountyCurrency":"KGT"},{"key":"wolf"},
                           {"key":"other","bountyCurrency":"UNKNOWN"}]}
                """, BossGroupCatalog.class);
        assertEquals("", catalog.bountyCurrency("bear", "OZC"));
        assertEquals("ICE", catalog.bountyCurrency("POLAR", "OZC"));
        assertEquals("KGT", catalog.bountyCurrency("bandit", ""));
        assertEquals("OZC", catalog.bountyCurrency("wolf", "OZC"));
        assertEquals("OZC", catalog.bountyCurrency("", "OZC"));
        assertEquals("UNKNOWN", catalog.bountyCurrency("other", "OZC"));
    }
}
