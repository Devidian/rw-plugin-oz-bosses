package de.omegazirkel.risingworld.bosses;

import java.util.Map;
import java.util.function.Supplier;

import de.omegazirkel.risingworld.tools.I18n;
import net.risingworld.api.Server;
import net.risingworld.api.objects.Corpse;
import net.risingworld.api.objects.Player;
import net.risingworld.api.utils.Vector3f;

/** Completes boss groups, grants loot and distributes damage-based bounties. */
public final class BossRewardHandler {
    private final Map<Integer, BossGroup> activeGroups;
    private final WalletBridge wallet;
    private final BossGroupCatalog groups;
    private final BossLootHandler loot;
    private final Supplier<PluginSettings> settings;
    private final BossAnnouncementHandler announcements;
    private final BossGroupPersistence persistence;
    private final I18n i18n;

    public BossRewardHandler(Map<Integer, BossGroup> activeGroups, WalletBridge wallet, BossLootHandler loot,
            Supplier<PluginSettings> settings, BossAnnouncementHandler announcements,
            BossGroupPersistence persistence, I18n i18n, BossGroupCatalog groups) {
        this.groups = groups;
        this.activeGroups = activeGroups;
        this.wallet = wallet;
        this.loot = loot;
        this.settings = settings;
        this.announcements = announcements;
        this.persistence = persistence;
        this.i18n = i18n;
    }

    public Runnable rollDeathLoot(BossGroup group, long npcId, boolean playerKill,
            long storageId, Corpse corpse, Vector3f position) {
        if (!playerKill || group.invalid || group.loot.rules == null)
            return () -> {};
        var drops = loot.rollDeath(group, npcId);
        if (drops.isEmpty())
            return () -> {};
        group.loot.pending.put(npcId, drops);
        group.loot.position = position;
        group.loot.scheduledDeliveries++;
        return () -> deliverDeathLoot(group, npcId, storageId, corpse);
    }

    private void deliverDeathLoot(BossGroup group, long npcId, long storageId, Corpse corpse) {
        if (activeGroups.get(group.id) != group)
            return;
        try {
            var storage = loot.corpseStorage(storageId, corpse);
            if (storage == null)
                return;
            var drops = group.loot.pending.remove(npcId);
            if (drops == null)
                return;
            // Reserve the attempt durably before calling native storage. An uncertain attempt
            // cannot be replayed as overflow after a crash.
            if (!persistence.save()) {
                group.loot.pending.put(npcId, drops);
                return;
            }
            var remainder = loot.deliver(storage, drops);
            if (!remainder.isEmpty())
                group.loot.pending.put(npcId, remainder);
        } finally {
            group.loot.scheduledDeliveries--;
            persistence.save();
            if (group.finished)
                flushOverflow(group);
        }
    }

    public void finish(BossGroup group, Vector3f position) {
        group.finished = true;
        group.sector.active = Math.max(0, group.sector.active - 1);
        group.sector.threat = Math.max(0, group.sector.threat - settings.get().threshold);
        announcements.announcePlayers("tc.bosses.announce.defeat", "PH_PLAYER", group.killerName,
                "PH_BOSS", group.name);
        announcements.announcePlayerEvent(group.killerDbId > 0 ? group.killerDbId : null, group.killerName,
                "tc.bosses.announce.defeat", "PH_PLAYER", group.killerDbId > 0 ? group.killerName : "-", "PH_BOSS", group.name);
        if (group.loot.rules == null)
            loot.createLootSack(position, group.name, group.lootKey, group.level,
                    Math.max(1, group.damage.size()), group.loot.catalog);
        long total = group.damage.values().stream().mapToLong(Long::longValue).sum();
        String currency = settings.get().wallet && total > 0 && wallet.isAvailable()
                ? wallet.resolveCurrency(groups.bountyCurrency(group.definitionKey, settings.get().bountyCurrency)) : null;
        if (currency != null)
            for (var entry : group.damage.entrySet()) {
                long bounty = Math.round(entry.getValue() * settings.get().bountyPercent / 100d);
                if (bounty > 0 && wallet.deposit(entry.getKey(), bounty, "Boss bounty: " + group.name, currency,
                        "oz-bosses").success()) {
                    Player player = Server.getPlayerByDbID(entry.getKey());
                    if (player != null)
                        player.sendTextMessage(BossUtils.message(i18n, "tc.bosses.bounty.received", player,
                                "PH_AMOUNT", bounty + " " + currency));
                }
            }
        closeLoot(group, position);
    }

    public void abandon(BossGroup group, Vector3f position) {
        group.finished = true;
        group.sector.active = Math.max(0, group.sector.active - 1);
        BossUtils.logger().info("Boss group " + group.name + " ended without a player victory.");
        closeLoot(group, position);
    }

    private void closeLoot(BossGroup group, Vector3f position) {
        group.loot.position = position;
        if (group.loot.pending.isEmpty())
            activeGroups.remove(group.id);
        persistence.save();
        flushOverflow(group);
    }

    void flushOverflow(BossGroup group) {
        if (group.loot.scheduledDeliveries > 0)
            return;
        if (group.loot.pending.isEmpty()) {
            activeGroups.remove(group.id, group);
            return;
        }
        var drops = group.loot.pending.values().stream().flatMap(java.util.Collection::stream).toList();
        var sack = loot.prepareOverflowSack(group.loot.position, group.name, drops);
        if (sack == null) {
            BossUtils.logger().warn("Boss overflow sack could not be created for group " + group.id
                    + "; loot remains in the snapshot.");
            return;
        }
        activeGroups.remove(group.id, group);
        if (persistence.saveSack(sack.object().getGlobalID(), sack.storage().getID())) {
            loot.registerOverflowSack(sack.object().getGlobalID(), sack.storage().getID());
        } else {
            activeGroups.put(group.id, group);
            sack.discard();
        }
    }
}
