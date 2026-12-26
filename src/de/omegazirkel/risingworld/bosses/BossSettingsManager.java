package de.omegazirkel.risingworld.bosses;

import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;

import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.settings.AdminSettingsEntry;
import de.omegazirkel.risingworld.tools.settings.AdminSettingsType;
import de.omegazirkel.risingworld.tools.settings.SettingsFileEditor;
import de.omegazirkel.risingworld.tools.settings.JsonSettingsFile;
import net.risingworld.api.Plugin;

/** Loads runtime settings and exposes their Tools admin metadata. */
public final class BossSettingsManager {
    private final Plugin plugin;
    private final I18n i18n;
    private PluginSettings current;

    public BossSettingsManager(Plugin plugin, I18n i18n) {
        this.plugin = plugin;
        this.i18n = i18n;
        reload();
    }

    public PluginSettings current() {
        return current;
    }

    public void reload() {
        Path settings = settingsFile();
        try {
            JsonSettingsFile.prepareWorldSettings(settings);
        } catch (IOException ex) {
            // PluginSettings retains its safe in-code defaults if the settings file cannot be prepared.
        }
        current = PluginSettings.load(settings);
    }

    boolean selectBountyCurrency(net.risingworld.api.objects.Player player, Runnable refresh) {
        if (!player.isAdmin()) return false;
        var wallet = new de.omegazirkel.risingworld.tools.bridge.WalletBridge(plugin);
        return wallet.selectCurrency(player, current.bountyCurrency, true, code -> {
            if (!player.isAdmin() || code == null || wallet.resolveCurrency(code) == null
                    || !SettingsFileEditor.writeValue(settingsFile(), "wallet.bountyCurrency", code)) {
                player.sendTextMessage(i18n.get("tc.bosses.currency.unavailable", player));
                return;
            }
            current.bountyCurrency = code;
            refresh.run();
        }, () -> {});
    }

    public List<AdminSettingsEntry> adminEntries() {
        Path file = settingsFile();
        List<AdminSettingsEntry> entries = new ArrayList<>(List.of(
                group("threat"), setting(file, "threat.threshold", AdminSettingsType.INTEGER),
                setting(file, "threat.checkIntervalMinutes", AdminSettingsType.INTEGER),
                setting(file, "threat.npcKill", AdminSettingsType.INTEGER),
                setting(file, "threat.playerDeath", AdminSettingsType.INTEGER),
                setting(file, "threat.pickaxe", AdminSettingsType.INTEGER),
                setting(file, "threat.hoe", AdminSettingsType.INTEGER),
                setting(file, "threat.sledgehammer", AdminSettingsType.INTEGER),
                setting(file, "threat.vegetation", AdminSettingsType.INTEGER),
                setting(file, "threat.objectDestroy", AdminSettingsType.INTEGER),
                group("boss"), setting(file, "boss.baseHealth", AdminSettingsType.INTEGER),
                setting(file, "boss.healthPerLevel", AdminSettingsType.INTEGER),
                setting(file, "boss.initialFollowers", AdminSettingsType.INTEGER),
                setting(file, "boss.followersPerOnlinePlayer", AdminSettingsType.DECIMAL),
                setting(file, "boss.minSpawnDistance", AdminSettingsType.INTEGER),
                setting(file, "boss.spawnChance", AdminSettingsType.INTEGER),
                setting(file, "boss.allowSpawnInAreas", AdminSettingsType.BOOLEAN),
                setting(file, "boss.maxBossesPerSector", AdminSettingsType.INTEGER),
                setting(file, "boss.levelUpOnOverflow", AdminSettingsType.BOOLEAN),
                group("informant"), setting(file, "informant.basePrice", AdminSettingsType.INTEGER),
                group("integrations"), setting(file, "wallet.enabled", AdminSettingsType.BOOLEAN),
                setting(file, "wallet.bountyPercent", AdminSettingsType.DECIMAL),
                bountyCurrencySetting(file),
                setting(file, "manager.remoteConfiguration", AdminSettingsType.BOOLEAN)));
        entries.addAll(current.eventLogs.entries(file));
        return entries;
    }

    private AdminSettingsEntry bountyCurrencySetting(Path file) {
        var wallet = new de.omegazirkel.risingworld.tools.bridge.WalletBridge(plugin);
        String dynamic = "(Wallet)";
        var options = new ArrayList<String>();
        options.add(dynamic);
        options.addAll(wallet.currencyIdentifiers());
        String currentCode = current.bountyCurrency.trim().toUpperCase(Locale.ROOT);
        String selected = currentCode.isEmpty() ? dynamic : currentCode;
        if (!options.contains(selected)) options.add(selected);
        return new AdminSettingsEntry("wallet.bountyCurrency", i18n.get("tc.setting.wallet.bountycurrency.label"),
                i18n.get("tc.setting.wallet.bountycurrency.desc"), selected, dynamic, AdminSettingsType.SELECT,
                false, next -> {
                    if (!options.contains(next)) return false;
                    String code = dynamic.equals(next) ? "" : next;
                    return wallet.resolveCurrency(code) != null
                            && SettingsFileEditor.writeValue(file, "wallet.bountyCurrency", code);
                }, options);
    }

    private AdminSettingsEntry group(String key) {
        String base = "TC_SETTING_" + key.toUpperCase(Locale.ROOT);
        return AdminSettingsEntry.group(key, i18n.get(base + "_LABEL"), i18n.get(base + "_DESC"));
    }

    private AdminSettingsEntry setting(Path file, String key, AdminSettingsType type) {
        Path defaults = Path.of(plugin.getPath(), "settings.default.json");
        String defaultValue = PluginSettings.read(defaults, key, "");
        String value = PluginSettings.read(file, key, defaultValue);
        String base = "TC_SETTING_" + key.toUpperCase(Locale.ROOT).replace(".", "_");
        return new AdminSettingsEntry(key, i18n.get(base + "_LABEL"), i18n.get(base + "_DESC"), value, defaultValue,
                type, false, next -> SettingsFileEditor.writeValue(file, key, next));
    }

    private Path settingsFile() {
        return JsonSettingsFile.worldSettingsFile(plugin.getPath());
    }
}
