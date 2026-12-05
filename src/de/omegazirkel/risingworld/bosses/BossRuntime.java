package de.omegazirkel.risingworld.bosses;

import java.sql.Connection;
import java.sql.SQLException;

import de.omegazirkel.risingworld.bosses.ui.BossPlayerPluginData;
import de.omegazirkel.risingworld.bosses.ui.BossPlayerPluginSettings;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.PlayerSettings;
import de.omegazirkel.risingworld.tools.db.SQLiteConnectionFactory;
import de.omegazirkel.risingworld.tools.settings.PlayerPluginAdminSettings;
import de.omegazirkel.risingworld.tools.ui.InventoryOverlayButtons;
import de.omegazirkel.risingworld.tools.ui.MenuItem;
import de.omegazirkel.risingworld.tools.ui.PlayerPluginSettingsOverlay;
import de.omegazirkel.risingworld.tools.ui.PluginInfoStatusProviders;
import de.omegazirkel.risingworld.tools.ui.PluginMenuManager;
import de.omegazirkel.risingworld.tools.ui.PluginShortcutVisibility;
import net.risingworld.api.Plugin;

/** Composes and owns the feature services used by the listener entry point. */
public final class BossRuntime {
    private PlayerSettings playerSettings;
    private final Plugin plugin;
    private final BossState state = new BossState();
    private final BossNameCatalog names = new BossNameCatalog();
    private final BossGroupCatalog groups = new BossGroupCatalog();
    private Connection db;
    private BossSettingsManager settings;
    private BossStateRepository stateRepository;
    private BossGroupPersistence groupPersistence;
    private BossLootHandler lootHandler;
    private BossSpawnHandler spawn;
    private BossRemoteConfiguration remoteConfiguration;
    private boolean rehydrationComplete;
    private BossPlayerActionHandler playerActions;
    private BossCombatHandler combat;
    private BossInteractionHandler interactions;
    private BossInformantService informants;

    public BossRuntime(Plugin plugin) {
        this.plugin = plugin;
    }

    public void enable() {
        I18n i18n = I18n.getInstance(plugin);
        settings = new BossSettingsManager(plugin, i18n);
        boolean namesLoaded = names.load(plugin);
        boolean groupsLoaded = groups.load(plugin);

        db = SQLiteConnectionFactory.open(plugin);
        stateRepository = new BossStateRepository(db);
        groupPersistence = new BossGroupPersistence(db, state.activeGroups());
        groupPersistence.requireCompleteLoad();
        initializePersistence();
        BossInformantRepository informantRepository = new BossInformantRepository(db);
        try { informantRepository.initialize(); } catch (SQLException ex) { throw new IllegalStateException("Cannot initialize informant persistence", ex); }

        playerSettings = new PlayerSettings(db);
        BossDebugService debug = new BossDebugService(i18n, playerSettings);
        BossThreatService threat = new BossThreatService(state, debug, i18n, settings::current);
        DiscordBridge discord = new DiscordBridge(plugin);
        BossAnnouncementHandler announcements = new BossAnnouncementHandler(i18n, settings::current, discord, playerSettings);
        lootHandler = new BossLootHandler(plugin, debug, i18n);
        boolean lootLoaded = lootHandler.load();
        groupPersistence.loadSacks().forEach(lootHandler::registerOverflowSack);

        BossGroupRehydrationHandler rehydration = new BossGroupRehydrationHandler(state.activeGroups(),
                state.npcGroups(), state.sectors(), groupPersistence, groups, names);
        BossGroupAdminHandler groupAdmin = new BossGroupAdminHandler(state.activeGroups(), state.npcGroups(),
                groupPersistence);
        spawn = new BossSpawnHandler(plugin, state.activeGroups(), state.npcGroups(),
                state.sectors(), state.scores(), settings::current, groups, lootHandler, names, groupPersistence,
                stateRepository, announcements);
        remoteConfiguration = new BossRemoteConfiguration(plugin, settings::current, groups, lootHandler, names, spawn, groupPersistence);
        BossRewardHandler rewards = new BossRewardHandler(state.activeGroups(), new WalletBridge(plugin),
                lootHandler, settings::current, announcements, groupPersistence, i18n);
        informants = new BossInformantService(plugin, state, settings::current, informantRepository, i18n);
        BossViewService view = new BossViewService(state, stateRepository, groupAdmin, spawn, groups, settings::current, i18n, informants);
        BossOverlayController overlays = new BossOverlayController(view);
        BossPluginGUI gui = new BossPluginGUI(plugin, overlays, informants);

        playerActions = new BossPlayerActionHandler(threat, debug, settings::current);
        combat = new BossCombatHandler(state, threat, debug, settings::current, spawn, rewards,
                groupPersistence, playerSettings, i18n, announcements);
        interactions = new BossInteractionHandler(view, overlays, lootHandler);

        plugin.executeDelayed(2f, () -> {
            if (!rehydration.rehydrate() || !spawn.captureActiveSnapshots() || !groupPersistence.save()) {
                BossUtils.logger().error("Boss configuration unavailable until encounter recovery completes");
                return;
            }
            rehydrationComplete = true;
            if (groupsLoaded && lootLoaded && namesLoaded) remoteConfiguration.refresh();
            for (BossGroup group : java.util.List.copyOf(state.activeGroups().values()))
                if (group.finished)
                    rewards.flushOverflow(group);
        });
        plugin.executeDelayed(2f, informants::rehydrate);
        spawn.schedule();
        registerTools(gui, playerSettings, debug, i18n);
    }

    public void disable() {
        if (remoteConfiguration != null) remoteConfiguration.close();
        saveRuntimeState();
        if (groupPersistence != null)
            groupPersistence.save();
        String pluginName = plugin.getDescription("name");
        PluginShortcutVisibility.unregister(pluginName);
        InventoryOverlayButtons.unregisterButtons(pluginName);
        PluginInfoStatusProviders.unregisterProvider(pluginName);
        try {
            if (db != null)
                db.close();
        } catch (SQLException ex) {
            BossUtils.logger().error("Cannot close boss database: " + ex.getMessage());
        }
    }

    public void reloadSettings() {
        if (remoteConfiguration != null) remoteConfiguration.close();
        if (!rehydrationComplete) {
            BossUtils.logger().warn("Cannot reload boss configuration before encounter recovery completes");
            return;
        }
        if (spawn != null) {
            if (!spawn.captureActiveSnapshots() || !groupPersistence.save()) {
                BossUtils.logger().error("Cannot reload boss configuration without saving active snapshots");
                return;
            }
        }
        settings.reload();
        BossNameCatalog previousNames = names.current();
        boolean namesLoaded = names.load(plugin);
        BossGroupCatalog.State previousGroups = groups.state();
        BossLootHandler.LootCatalog previousLoot = lootHandler.currentCatalog();
        boolean groupsLoaded = groups.load(plugin);
        boolean lootLoaded = lootHandler.load();
        if (!groupsLoaded || !lootLoaded || !namesLoaded) {
            names.restore(previousNames);
            groups.restore(previousGroups);
            lootHandler.restoreCatalog(previousLoot);
            BossUtils.logger().error("Boss configuration reload failed; previous active configuration retained");
            return;
        }
        if (remoteConfiguration != null) remoteConfiguration.refresh();
    }

    public boolean erasePlayerData(int playerDbId, String playerName) {
        if (stateRepository == null || playerSettings == null || !stateRepository.erasePlayerData(playerDbId, playerName)) return false;
        state.scores().remove(playerDbId);
        for (BossGroup group : state.activeGroups().values()) {
            group.damage.remove(playerDbId);
            if (group.killerDbId == playerDbId
                    || (group.killerDbId == 0 && playerName.equals(group.killerName))) {
                group.killerDbId = 0;
                group.killerName = "Unknown";
            }
        }
        playerSettings.erasePlayer(playerDbId);
        return true;
    }

    public BossPlayerActionHandler playerActions() {
        return playerActions;
    }

    public BossCombatHandler combat() {
        return combat;
    }

    public BossInteractionHandler interactions() {
        return interactions;
    }

    public BossInformantService informants() {
        return informants;
    }

    private void initializePersistence() {
        try {
            stateRepository.initialize();
            stateRepository.load(state.sectors(), state.scores());
        } catch (SQLException ex) {
            throw new IllegalStateException("Cannot initialize boss persistence", ex);
        }
    }

    private void saveRuntimeState() {
        if (stateRepository == null)
            return;
        try {
            stateRepository.save(state.sectors(), state.scores());
        } catch (SQLException ex) {
            BossUtils.logger().error("Cannot save boss state: " + ex.getMessage());
        }
    }

    private void registerTools(BossPluginGUI gui, PlayerSettings playerSettings, BossDebugService debug, I18n i18n) {
        String pluginName = plugin.getDescription("name");
        String version = plugin.getDescription("version");
        PluginMenuManager.registerPluginMenu(
                new MenuItem(pluginName, "oz-bosses", "Bosses", gui::openMainMenu));
        PluginShortcutVisibility.register(pluginName, player -> playerSettings.getBoolean(player.getDbID(),
                PluginShortcutVisibility.playerSettingKey(pluginName)).orElse(true));
        gui.registerInventoryEntry();
        PlayerPluginSettingsOverlay.registerPlayerPluginSettings(
                new BossPlayerPluginSettings(pluginName, version, i18n, playerSettings, debug));
        PlayerPluginSettingsOverlay.registerPlayerPluginData(new BossPlayerPluginData(pluginName, version));
        PlayerPluginSettingsOverlay.registerPlayerPluginAdminSettings(new PlayerPluginAdminSettings(
                pluginName, version, settings::adminEntries, this::reloadSettings));
        PluginInfoStatusProviders.registerProvider(new BossInfoStatusProvider(pluginName, version));
    }
}
