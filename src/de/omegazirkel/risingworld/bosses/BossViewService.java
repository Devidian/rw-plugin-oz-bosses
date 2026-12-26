package de.omegazirkel.risingworld.bosses;

import java.sql.SQLException;
import java.util.List;

import de.omegazirkel.risingworld.tools.I18n;
import net.risingworld.api.definitions.Definitions;
import net.risingworld.api.objects.Player;

/** Read models and administrator actions consumed by the boss overlay. */
public final class BossViewService {
    private final BossState state;
    private final BossStateRepository repository;
    private final BossGroupAdminHandler admin;
    private final BossSpawnHandler spawn;
    private final BossGroupCatalog groups;
    private final BossSettingsManager settings;
    private final I18n i18n;
    private final BossInformantService informants;

    public BossViewService(BossState state, BossStateRepository repository, BossGroupAdminHandler admin, BossSpawnHandler spawn,
            BossGroupCatalog groups, BossSettingsManager settings, I18n i18n, BossInformantService informants) {
        this.state = state;
        this.repository = repository;
        this.admin = admin;
        this.spawn = spawn;
        this.groups = groups;
        this.settings = settings;
        this.i18n = i18n;
        this.informants = informants;
    }

    public I18n i18n() {
        return i18n;
    }

    public List<RankingRow> ranking() {
        return state.ranking();
    }

    public List<SectorRow> threatLevels() {
        return state.threatLevels(settings.current());
    }

    public boolean spawnInSector(Player player, String key, String requestedType) {
        BossSector sector = adminSector(player, key);
        if (sector == null || sector.position == null)
            return false;
        spawn.spawn(sector, sector.position, requestedType);
        return true;
    }

    public void spawnForAdmin(Player player, String requestedType) {
        if (player == null || !player.isAdmin()) {
            if (player != null)
                player.sendTextMessage(BossUtils.message(i18n, "tc.bosses.admin.required", player));
            return;
        }
        spawn.spawn(state.sector(player), player.getPosition(), requestedType);
    }

    public boolean levelUpInSector(Player player, String key) {
        BossSector sector = adminSector(player, key);
        if (sector == null || !spawn.levelUpRandomGroup(sector))
            return false;
        persistSector(sector);
        return true;
    }

    public boolean resetThreat(Player player, String key) {
        BossSector sector = adminSector(player, key);
        if (sector == null)
            return false;
        sector.threat = 0;
        persistSector(sector);
        return true;
    }

    public boolean pushThreat(Player player, String key) {
        BossSector sector = adminSector(player, key);
        if (sector == null)
            return false;
        BossThreatService.addThreat(sector, settings.current().threshold);
        persistSector(sector);
        return true;
    }

    public int clearActiveGroups(Player player, String key) {
        return adminSector(player, key) == null ? 0 : admin.clearSector(key);
    }

    private BossSector adminSector(Player player, String key) {
        return player != null && player.isAdmin() ? state.sectors().get(key) : null;
    }

    private void persistSector(BossSector sector) {
        try {
            repository.saveSector(sector);
        } catch (SQLException ex) {
            BossUtils.logger().error("Cannot save threat for sector " + sector.key + ": " + ex.getMessage());
        }
    }

    public List<NamedNpcRow> bossGroupNpcs() {
        return admin.bossGroupNpcs();
    }

    public boolean teleportToNpc(Player player, long npcId) {
        return admin.teleport(player, npcId);
    }

    public int deleteNpc(long npcId, boolean wholeGroup) {
        return admin.delete(npcId, wholeGroup);
    }

    public String bountyCurrency() { return settings.current().bountyCurrency; }
    public boolean selectBountyCurrency(Player player, Runnable refresh) {
        return settings.selectBountyCurrency(player, refresh);
    }
    public boolean selectInformantCurrency(Player player, BossInformantService.AdminRow informant, Runnable refresh) {
        return informants.selectCurrency(player, informant, refresh);
    }
    public List<BossInformantService.AdminRow> informants() { return informants.adminRows(); }

    public boolean renameInformant(long npcId, String name) { return informants.rename(npcId, name); }

    public boolean dissolveInformant(long npcId) { return informants.dissolve(npcId); }

    public List<SpawnType> spawnTypes() {
        var configuredGroups = groups.spawnDefinitions();
        if (!configuredGroups.isEmpty())
            return configuredGroups.stream()
                    .map(group -> new SpawnType(group.key(), group.displayName()))
                    .toList();
        return settings.current().types.stream().map(id -> {
            var definition = Definitions.getNpcDefinition(id);
            return new SpawnType(Short.toString(id), definition == null ? Short.toString(id) : definition.name);
        }).toList();
    }

    public record RankingRow(String playerName, long score, int bossKills, int followerKills, long damage) {
    }

    public record SectorRow(String sector, int threat, int activeGroups, int spawnChance) {
    }

    public record SpawnType(String id, String label) {
    }

    public record NamedNpcRow(long id, String name, String type, int groupId, int health) {
    }
}
