package de.omegazirkel.risingworld.bosses;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.google.gson.Gson;

public class BossGroupCatalogTest {
    @Test public void existingEmptyCatalogKeepsFallbackAndManagedEmptyCatalogDisablesIt() {
        Gson gson = new Gson();
        BossGroupCatalog legacy = gson.fromJson("{\"groups\":[]}", BossGroupCatalog.class);
        BossGroupCatalog managed = gson.fromJson("{\"groups\":[],\"disableTypesFallback\":true}", BossGroupCatalog.class);
        assertTrue(legacy.useTypesFallback());
        assertFalse(managed.useTypesFallback());
    }
}
