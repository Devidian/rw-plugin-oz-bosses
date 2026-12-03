package de.omegazirkel.risingworld.bosses;

import java.util.function.Supplier;

import de.omegazirkel.risingworld.bosses.ui.BossPlayerPluginSettings;
import de.omegazirkel.risingworld.tools.I18n;
import de.omegazirkel.risingworld.tools.PlayerSettings;
import net.risingworld.api.Server;
import net.risingworld.api.events.npc.NpcDamageEvent;
import net.risingworld.api.events.npc.NpcDamageEvent.Cause;
import net.risingworld.api.events.npc.NpcDeathEvent;
import net.risingworld.api.events.player.PlayerDamageEvent;
import net.risingworld.api.events.player.PlayerDeathEvent;
import net.risingworld.api.events.player.PlayerHitNpcEvent;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.objects.Player;

/** Combat, death and anti-exploit rules for active boss groups. */
public final class BossCombatHandler {
    private final BossState state;
    private final BossThreatService threat;
    private final BossDebugService debug;
    private final Supplier<PluginSettings> settings;
    private final BossSpawnHandler spawn;
    private final BossRewardHandler rewards;
    private final BossGroupPersistence persistence;
    private final PlayerSettings playerSettings;
    private final I18n i18n;
    private final BossAnnouncementHandler announcements;

    public BossCombatHandler(BossState state, BossThreatService threat, BossDebugService debug,
            Supplier<PluginSettings> settings, BossSpawnHandler spawn, BossRewardHandler rewards,
            BossGroupPersistence persistence,
            PlayerSettings playerSettings, I18n i18n, BossAnnouncementHandler announcements) {
        this.state = state;
        this.threat = threat;
        this.debug = debug;
        this.settings = settings;
        this.spawn = spawn;
        this.rewards = rewards;
        this.persistence = persistence;
        this.playerSettings = playerSettings;
        this.i18n = i18n;
        this.announcements = announcements;
    }

    public void hit(PlayerHitNpcEvent event) {
        Npc npc = event.getNpc();
        BossGroup group = state.group(npc);
        if (group == null || event.getDamage() <= 0) {
            if (npc != null)
                debug.debug(event.getPlayer(), "tc.bosses.debug.npc.hit.no.group", "PH_NPC", npc.getName());
            return;
        }
        BossScore score = state.score(event.getPlayer());
        score.damage += event.getDamage();
        group.damage.merge(event.getPlayer().getDbID(), (long) event.getDamage(), Long::sum);
        debug.debug(event.getPlayer(), "tc.bosses.debug.damage.recorded", "PH_DAMAGE",
                Short.toString(event.getDamage()), "PH_NPC", npc.getName());
        notifyOutgoingDamage(event.getPlayer(), event.getDamage(), npc);
    }

    public void damage(PlayerDamageEvent event) {
        if (event.getDamage() <= 0)
            return;
        BossGroup group = state.attacking(event.getPlayer());
        if (group != null)
            notifyIncomingDamage(event.getPlayer(), group, event.getDamage());
    }

    public void npcDeath(NpcDeathEvent event) {
        if (event.isCancelled())
            return;
        Npc npc = event.getNpc();
        BossGroup group = state.removeGroup(npc);
        if (group == null) {
            if (!state.alreadyRemoved(npc) && event.getKiller() instanceof Player player)
                threat.add(player, settings.get().npcKill, "tc.bosses.action.npc.killed");
            return;
        }
        boolean boss = npc.getGlobalID() == group.boss;
        Player killer = event.getKiller() instanceof Player player ? player : null;
        if (killer == null) {
            group.invalid = true;
        } else {
            debug.debug(killer, "tc.bosses.debug.group.npc.death");
            if (boss) {
                state.score(killer).bossKills++;
                group.bossDefeated = true;
                group.killerName = killer.getName();
                group.killerDbId = killer.getDbID();
            } else {
                state.score(killer).followerKills++;
            }
        }
        long storageId = event.getStorageID();
        var position = event.getDeathPosition();
        Runnable deliver = rewards.rollDeathLoot(group, npc.getGlobalID(), killer != null, storageId,
                storageId > 0 && group.loot.rules != null ? event.getCorpse() : null, position);
        spawn.enhanceWeaponDrop(storageId, deliver);
        if (group.members.isEmpty()) {
            if (group.bossDefeated && !group.invalid)
                rewards.finish(group, position);
            else
                rewards.abandon(group, position);
        } else {
            int followersRemaining = remainingFollowers(group);
            if (!group.invalid && !boss && followersRemaining > 0) {
                announcements.announcePlayers("tc.bosses.announce.followers.remaining", "PH_AMOUNT",
                        Integer.toString(followersRemaining), "PH_BOSS", group.name);
            }
            persistence.save();
        }
    }

    static int remainingFollowers(BossGroup group) {
        if (group == null) return 0;
        return (int) group.members.stream().filter(memberId -> memberId != group.boss).count();
    }

    public void npcDamage(NpcDamageEvent event) {
        if (state.group(event.getNpc()) == null)
            return;
        Cause cause = event.getCause();
        if (cause != Cause.HitByPlayer && cause != Cause.ShotByPlayer)
            event.setCancelled(true);
    }

    public void playerDeath(PlayerDeathEvent event) {
        threat.add(event.getPlayer(), settings.get().playerDeath, "tc.bosses.action.player.death");
        if (!(event.getKiller() instanceof Npc npc))
            return;
        BossGroup group = state.group(npc);
        if (group == null || group.finished || group.bossDefeated)
            return;
        spawn.levelUp(group, npc);
    }

    private void notifyOutgoingDamage(Player attacker, short damage, Npc target) {
        for (Player viewer : Server.getAllPlayers()) {
            boolean own = viewer.getDbID() == attacker.getDbID();
            if (!damageEnabled(viewer, own ? BossPlayerPluginSettings.OWN_OUTGOING_DAMAGE
                    : BossPlayerPluginSettings.OTHER_OUTGOING_DAMAGE, own))
                continue;
            String key = own ? "tc.bosses.damage.own.outgoing" : "tc.bosses.damage.other.outgoing";
            viewer.sendTextMessage(BossUtils.message(i18n, key, viewer, "PH_PLAYER", attacker.getName(), "PH_DAMAGE",
                    Short.toString(damage), "PH_BOSS", target.getName()));
        }
    }

    private void notifyIncomingDamage(Player target, BossGroup group, short damage) {
        for (Player viewer : Server.getAllPlayers()) {
            boolean own = viewer.getDbID() == target.getDbID();
            if (!damageEnabled(viewer, own ? BossPlayerPluginSettings.OWN_INCOMING_DAMAGE
                    : BossPlayerPluginSettings.OTHER_INCOMING_DAMAGE, own))
                continue;
            String key = own ? "tc.bosses.damage.own.incoming" : "tc.bosses.damage.other.incoming";
            viewer.sendTextMessage(BossUtils.message(i18n, key, viewer, "PH_PLAYER", target.getName(), "PH_DAMAGE",
                    Short.toString(damage), "PH_BOSS", group.name));
        }
    }

    private boolean damageEnabled(Player player, String key, boolean defaultValue) {
        return playerSettings.getBoolean(player.getDbID(), key).orElse(defaultValue);
    }
}
