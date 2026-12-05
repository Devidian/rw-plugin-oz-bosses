package de.omegazirkel.risingworld.bosses;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

import de.omegazirkel.risingworld.bosses.BossGroupCatalog.SpawnDefinition;
import net.risingworld.api.Plugin;
import net.risingworld.api.Server;
import net.risingworld.api.World;
import net.risingworld.api.definitions.Definitions;
import net.risingworld.api.definitions.Items.Modifier;
import net.risingworld.api.definitions.Npcs.AttackReaction;
import net.risingworld.api.definitions.Npcs.Behaviour;
import net.risingworld.api.objects.Npc;
import net.risingworld.api.objects.Area;
import net.risingworld.api.objects.Player;
import net.risingworld.api.objects.Storage;
import net.risingworld.api.objects.world.Chunk;
import net.risingworld.api.utils.Quaternion;
import net.risingworld.api.utils.Vector2i;
import net.risingworld.api.utils.Vector3f;

/** Spawn scheduling, safe placement and NPC equipment for boss groups. */
public final class BossSpawnHandler {
    private final Plugin plugin;
    private final Map<Integer, BossGroup> activeGroups;
    private final Map<Long, BossGroup> npcGroups;
    private final Map<String, BossSector> sectors;
    private final Map<Integer, BossScore> scores;
    private final Supplier<PluginSettings> settings;
    private final BossGroupCatalog groups;
    private final BossLootHandler lootHandler;
    private final BossNameCatalog names;
    private final BossGroupPersistence persistence;
    private final BossStateRepository stateRepository;
    private final BossAnnouncementHandler announcements;
    private final Random random = new Random();

    public BossSpawnHandler(Plugin plugin, Map<Integer, BossGroup> activeGroups, Map<Long, BossGroup> npcGroups,
            Map<String, BossSector> sectors, Map<Integer, BossScore> scores, Supplier<PluginSettings> settings,
            BossGroupCatalog groups, BossLootHandler lootHandler,
            BossNameCatalog names, BossGroupPersistence persistence, BossStateRepository stateRepository,
            BossAnnouncementHandler announcements) {
        this.plugin = plugin;
        this.activeGroups = activeGroups;
        this.npcGroups = npcGroups;
        this.sectors = sectors;
        this.scores = scores;
        this.settings = settings;
        this.groups = groups;
        this.lootHandler = lootHandler;
        this.names = names;
        this.persistence = persistence;
        this.stateRepository = stateRepository;
        this.announcements = announcements;
    }

    public void schedule() {
        plugin.executeDelayed(settings.get().interval, () -> {
            if (Server.getAllPlayers().length > 0)
                for (BossSector sector : new ArrayList<>(sectors.values())) {
                    int chance = BossState.spawnChance(sector, settings.get());
                    if (sector.position != null && chance > 0 && random.nextInt(100) < chance)
                        spawn(sector, sector.position, null);
                }
            try {
                stateRepository.save(sectors, scores);
            } catch (java.sql.SQLException ex) {
                BossUtils.logger().error(ex.getMessage());
            }
            schedule();
        });
    }

    public void spawn(BossSector sector, Vector3f at, String requestedGroup) {
        if (requestedGroup != null && requestedGroup.isBlank())
            requestedGroup = null;
        if (settings.get().maxBossesPerSector >= 0 && sector.active >= settings.get().maxBossesPerSector) {
            if (requestedGroup == null && settings.get().levelUpOnOverflow && settings.get().maxBossesPerSector > 0
                    && levelUpRandomGroup(sector))
                return;
            BossUtils.logger().info("Boss spawn skipped for sector " + sector.key + ": configured sector limit reached.");
            return;
        }
        List<SpawnDefinition> configuredGroups = configuredSpawnDefinitions();
        if (configuredGroups.isEmpty()) {
            BossUtils.logger().warn("No NPC types configured in groups.json or boss.types");
            return;
        }
        SpawnDefinition definition = requestedDefinition(configuredGroups, requestedGroup);
        if (definition == null)
            definition = randomDefinition(configuredGroups);
        if (definition == null) {
            BossUtils.logger().warn("No boss group with a positive random spawn weight is configured");
            return;
        }
        short type = definition.bossNpcType();
        int id = World.getNextNpcGroupID();
        BossGroup group = new BossGroup(id, sector, "Boss");
        group.definitionKey = definition.key();
        int minSpawnDistance = value(definition.minSpawnDistance(), settings.get().minSpawnDistance, 0);
        int bossHealth = value(definition.bossBaseHealth(), settings.get().baseHealth, 1);
        Vector3f center = null;
        Npc boss = null;
        for (int attempt = 0; attempt < 16 && boss == null; attempt++) {
            center = spawnCenter(at, minSpawnDistance, definition);
            if (center != null && !settings.get().allowSpawnInAreas && isInsideArea(center)) center = null;
            if (center != null)
                boss = npc(type, center, id, "Boss", bossHealth, definition);
        }
        if (boss == null || center == null) {
            BossUtils.logger().warn("No suitable boss spawn location found for sector " + sector.key);
            return;
        }
        activeGroups.put(id, group);
        group.typeKey = nameType(definition, boss.getDefinition());
        group.lootKey = text(definition.lootTable(), group.typeKey);
        group.loot.rules = definition.lootRules();
        captureSnapshot(group, definition);
        group.genderKey = BossUtils.genderKey(boss);
        group.name = group.loot.names.boss(group.typeKey, group.genderKey);
        group.memberNames.add(group.name);
        boss.setName(group.name);
        Npc spawnedBoss = boss;
        plugin.executeDelayed(0.2f, () -> { if (!spawnedBoss.isDead()) spawnedBoss.setName(group.name); });
        group.boss = boss.getGlobalID();
        group.members.add(group.boss);
        npcGroups.put(group.boss, group);
        int followers = settings.get().initialFollowers
                + (int) Math.floor(Server.getAllPlayers().length * settings.get().followersPerOnlinePlayer);
        for (int i = 0; i < followers; i++) {
            boolean spawned = addFollowerIfPossible(group, type, center);
            if (!spawned && "WATER".equals(definition.spawnEnvironment())) {
                for (long member : group.members) {
                    npcGroups.remove(member);
                    Npc created = World.getNpc(member);
                    if (created != null) created.delete();
                }
                activeGroups.remove(id);
                BossUtils.logger().warn("No suitable water location found for all followers in sector " + sector.key);
                return;
            }
        }
        sector.active++;
        persistence.save();
        announcements.announce("tc.bosses.announce.spawn", "PH_BOSS", group.name, "PH_SECTOR", sector.key);
    }

    void captureSnapshot(BossGroup group, SpawnDefinition definition) {
        if (group.loot.names == null) group.loot.names = names.snapshot(group.typeKey);
        if (group.loot.catalog == null) group.loot.catalog = lootHandler.snapshot(group);
        if (group.loot.definition != null || definition == null) return;
        group.loot.definition = new SpawnDefinition(definition.key(), definition.displayName(),
                definition.bossNpcType(), definition.followerNpcType(), definition.weight(), definition.nameType(),
                definition.lootTable(), value(definition.bossBaseHealth(), settings.get().baseHealth, 1),
                value(definition.bossHealthPerLevel(), settings.get().healthPerLevel, 0),
                value(definition.followerBaseHealth(), settings.get().followerHealth, 1),
                value(definition.followerHealthPerLevel(), settings.get().healthPerLevel, 0), definition.minSpawnDistance(),
                definition.outfits(), definition.weapons(), definition.lootRules(), definition.spawnEnvironment());
    }

    boolean captureActiveSnapshots() {
        boolean complete = true;
        for (BossGroup group : activeGroups.values()) {
            captureSnapshot(group, groups.spawnDefinition(group.definitionKey));
            if (!group.finished && group.loot.definition == null) complete = false;
        }
        return complete;
    }

    public void levelUp(BossGroup group, Npc followerReference) {
        group.level++;
        for (long id : group.members) {
            Npc member = World.getNpc(id);
            if (member != null && !member.isDead()) {
                int healthPerLevel = healthPerLevel(group, id == group.boss);
                member.setHealth((int) Math.min(Integer.MAX_VALUE, (long) member.getHealth() + healthPerLevel));
            }
        }
        if (group.level % settings.get().followerEveryLevels == 0 && followerReference != null
                && !followerReference.isDead())
            addFollower(group, followerReference.getTypeID(), followerReference.getPosition());
        persistence.save();
        announcements.announce("tc.bosses.announce.level", "PH_BOSS", group.name, "PH_SECTOR",
                group.sector.key, "PH_LEVEL", Integer.toString(group.level));
    }

    boolean levelUpRandomGroup(BossSector sector) {
        List<BossGroup> candidates = activeGroups.values().stream()
                .filter(group -> group.sector == sector && !group.finished).toList();
        if (candidates.isEmpty())
            return false;
        int threshold = Math.max(0, settings.get().threshold);
        sector.threat = (int) Math.max(0L, (long) sector.threat - threshold);
        BossGroup group = candidates.get(random.nextInt(candidates.size()));
        levelUp(group, World.getNpc(group.boss));
        return true;
    }

    public void addFollower(BossGroup group, short type, Vector3f at) {
        addFollowerIfPossible(group, type, at);
    }

    private boolean addFollowerIfPossible(BossGroup group, short type, Vector3f at) {
        SpawnDefinition definition = group.loot.definition == null
                ? groups.spawnDefinition(group.definitionKey) : group.loot.definition;
        short followerType = definition == null ? type : definition.followerNpcType();
        int baseHealth = value(definition == null ? null : definition.followerBaseHealth(),
                settings.get().followerHealth, 1);
        int healthPerLevel = healthPerLevel(group, false);
        Npc npc = null;
        int attempts = definition != null && "WATER".equals(definition.spawnEnvironment()) ? 16 : 1;
        for (int attempt = 0; attempt < attempts && npc == null; attempt++)
            npc = npc(followerType, at, group.id, "Follower",
                    scaledHealth(baseHealth, healthPerLevel, group.level), definition);
        if (npc == null) return false;
        String name = uniqueFollowerName(group, group.loot.names.followers(group.typeKey, BossUtils.genderKey(npc)));
        npc.setName(name);
        Npc follower = npc;
        plugin.executeDelayed(0.2f, () -> { if (!follower.isDead()) follower.setName(name); });
        group.members.add(npc.getGlobalID());
        npcGroups.put(npc.getGlobalID(), group);
        return true;
    }

    public int healthPerLevel(BossGroup group, boolean boss) {
        SpawnDefinition definition = group.loot.definition == null
                ? groups.spawnDefinition(group.definitionKey) : group.loot.definition;
        Integer override = definition == null ? null
                : boss ? definition.bossHealthPerLevel() : definition.followerHealthPerLevel();
        return value(override, settings.get().healthPerLevel, 0);
    }

    public void enhanceWeaponDrop(long storageId, Runnable afterEnhancement) {
        plugin.executeDelayed(0.1f, () -> {
            try {
                Storage storage = storageId > 0 ? World.getStorage(storageId) : null;
                if (storage != null)
                    for (var item : storage.getItems())
                        if (item != null && item.getDefinition() != null) {
                            item.setModifier(weaponModifier());
                            item.setDurability(item.getDefinition().durability);
                        }
            } finally {
                afterEnhancement.run();
            }
        });
    }

    private Npc npc(short type, Vector3f at, int groupId, String name, int health, SpawnDefinition appearance) {
        float angle = random.nextFloat() * (float) Math.PI * 2, distance = 8 + random.nextFloat() * 12;
        var definition = Definitions.getNpcDefinition(type);
        int variation = definition == null ? 0 : random.nextInt(Math.max(1, definition.variations));
        boolean water = appearance != null && "WATER".equals(appearance.spawnEnvironment());
        Vector3f position = new Vector3f(at.x + (float) Math.cos(angle) * distance, at.y + 1,
                at.z + (float) Math.sin(angle) * distance);
        if (water) {
            position = waterPosition(position, type);
            if (position == null || !BossUtils.sectorPosition(position).equals(BossUtils.sectorPosition(at))
                    || (!settings.get().allowSpawnInAreas && isInsideArea(position))) return null;
            if ("Boss".equals(name)) {
                int minimum = value(appearance.minSpawnDistance(), settings.get().minSpawnDistance, 0);
                for (Player player : Server.getAllPlayers())
                    if (player.getPosition().distance(position) < minimum) return null;
            }
        }
        Npc npc = World.spawnNpc(type, variation, position, new Quaternion());
        if (npc == null) return null;
        if (water ? !(npc.isInWater() || npc.isUnderwater()) : (npc.isInWater() || npc.isUnderwater())) {
            npc.delete(); return null;
        }
        npc.setGroupID(groupId); npc.setName(name); npc.setBehaviour(Behaviour.Aggressive);
        npc.setAttackReaction(AttackReaction.Attack); npc.setAlerted(true); npc.setHealth(health);
        plugin.executeDelayed(0.1f, () -> {
            if (npc.isDead()) return;
            npc.setName(name); npc.setBehaviour(Behaviour.Aggressive); npc.setAttackReaction(AttackReaction.Attack);
            npc.setAlerted(true); equipWeapon(npc, appearance); equipClothes(npc, appearance);
        });
        return npc;
    }

    private void equipWeapon(Npc npc, SpawnDefinition appearance) {
        if (appearance != null && appearance.weapons() != null && !appearance.weapons().isEmpty()) {
            String name = appearance.weapons().get(random.nextInt(appearance.weapons().size()));
            var definition = Definitions.getItemDefinition(name);
            if (definition != null) {
                npc.setEquippedItem((short) definition.id, 0, 0, 0f, definition.durability, weaponModifier());
                return;
            }
            BossUtils.logger().warn("Unknown boss weapon in groups.json: " + name);
        }
        if (npc.getEquippedItem() == null || npc.getEquippedItem().getDefinition() == null) return;
        npc.getEquippedItem().setModifier(weaponModifier());
        npc.getEquippedItem().setDurability(npc.getEquippedItem().getDefinition().durability);
    }

    private Modifier weaponModifier() {
        Modifier[] modifiers = { Modifier.Merciless, Modifier.Ruthless, Modifier.Flawless, Modifier.Unique,
                Modifier.Epic, Modifier.Legendary, Modifier.Godly };
        return modifiers[random.nextInt(modifiers.length)];
    }

    private void equipClothes(Npc npc, SpawnDefinition appearance) {
        if (npc.getDefinition() == null || appearance == null || appearance.outfits() == null
                || appearance.outfits().isEmpty()) return;
        List<String> outfit = appearance.outfits().get(random.nextInt(appearance.outfits().size()));
        npc.getClothes().removeAll();
        for (String name : outfit) {
            var clothing = Definitions.getClothingDefinition(name);
            if (clothing != null) npc.getClothes().add((short) clothing.id);
            else BossUtils.logger().warn("Unknown boss clothing in groups.json: " + name);
        }
    }

    private String uniqueFollowerName(BossGroup group, List<String> candidates) {
        for (String candidate : candidates)
            if (group.memberNames.add(candidate)) return candidate;
        String base = candidates.isEmpty() ? "Follower" : candidates.get(random.nextInt(candidates.size()));
        int number = 2;
        while (!group.memberNames.add(base + " " + number)) number++;
        return base + " " + number;
    }

    private Vector3f spawnCenter(Vector3f reference, int minSpawnDistance, SpawnDefinition definition) {
        float requiredDistance = minSpawnDistance + 24f;
        for (int attempt = 0; attempt < 16; attempt++) {
            float angle = random.nextFloat() * (float) Math.PI * 2f;
            float distance = minSpawnDistance
                    + random.nextFloat() * (sectorRadius(reference, minSpawnDistance) - minSpawnDistance);
            Vector3f candidate = new Vector3f(reference.x + (float) Math.cos(angle) * distance, reference.y,
                    reference.z + (float) Math.sin(angle) * distance);
            if (!BossUtils.sectorPosition(candidate).equals(BossUtils.sectorPosition(reference))) continue;
            if ("WATER".equals(definition.spawnEnvironment())) {
                candidate = waterPosition(candidate, definition.bossNpcType());
                if (candidate == null) continue;
            } else {
                float ground = groundLevel(candidate);
                if (Float.isNaN(ground) || isWaterAt(candidate, ground)) continue;
                candidate.y = ground + 1f;
            }
            boolean clear = true;
            for (Player player : Server.getAllPlayers())
                if (player.getPosition().distance(candidate) < requiredDistance) { clear = false; break; }
            if (clear) return candidate;
        }
        return null;
    }

    private Vector3f waterPosition(Vector3f position, short npcType) {
        var npc = Definitions.getNpcDefinition(npcType);
        if (npc == null || (!npc.canswim && npc.locomotion != net.risingworld.api.definitions.Npcs.Locomotion.UnderwaterSwim
                && npc.locomotion != net.risingworld.api.definitions.Npcs.Locomotion.UnderwaterHover)) return null;
        Chunk chunk = World.getChunk(Math.floorDiv((int) Math.floor(position.x), Chunk.SIZE_X),
                Math.floorDiv((int) Math.floor(position.z), Chunk.SIZE_Z));
        if (chunk == null || !chunk.isValid() || !chunk.containsWater()) return null;
        int x = Math.floorMod((int) Math.floor(position.x), Chunk.SIZE_X);
        int z = Math.floorMod((int) Math.floor(position.z), Chunk.SIZE_Z);
        float ground = chunk.getLODSurfaceLevel(x, z, false);
        float surface = chunk.getLODSurfaceLevel(x, z, true);
        float clearance = Math.max(2f, Math.max(npc.eyeheight, npc.spherecastradius * 2f));
        if (!Float.isFinite(ground) || !Float.isFinite(surface) || surface - ground < clearance * 2f) return null;
        return new Vector3f(position.x, ground + (surface - ground) / 2f, position.z);
    }

    private float groundLevel(Vector3f position) {
        Chunk chunk = World.getChunk(Math.floorDiv((int) Math.floor(position.x), Chunk.SIZE_X),
                Math.floorDiv((int) Math.floor(position.z), Chunk.SIZE_Z));
        if (chunk == null || !chunk.isValid()) return Float.NaN;
        return chunk.getLODSurfaceLevel(Math.floorMod((int) Math.floor(position.x), Chunk.SIZE_X),
                Math.floorMod((int) Math.floor(position.z), Chunk.SIZE_Z), false);
    }

    private boolean isInsideArea(Vector3f position) {
        for (Area area : Server.getAllAreas())
            if (area != null && area.isValid() && area.isPointInArea(position)) return true;
        return false;
    }

    private boolean isWaterAt(Vector3f position, float ground) {
        Chunk chunk = World.getChunk(Math.floorDiv((int) Math.floor(position.x), Chunk.SIZE_X),
                Math.floorDiv((int) Math.floor(position.z), Chunk.SIZE_Z));
        if (chunk == null || !chunk.isValid()) return true;
        return chunk.getLODSurfaceLevel(Math.floorMod((int) Math.floor(position.x), Chunk.SIZE_X),
                Math.floorMod((int) Math.floor(position.z), Chunk.SIZE_Z), true) > ground + .01f;
    }

    private float sectorRadius(Vector3f reference, int minSpawnDistance) {
        Vector2i sector = BossUtils.sectorPosition(reference);
        float sectorSizeX = BossUtils.SECTOR_SIZE;
        float sectorSizeZ = BossUtils.SECTOR_SIZE;
        float minX = sector.x * sectorSizeX, minZ = sector.y * sectorSizeZ;
        return Math.max(minSpawnDistance,
                Math.min(Math.min(reference.x - minX, minX + sectorSizeX - reference.x),
                        Math.min(reference.z - minZ, minZ + sectorSizeZ - reference.z)) - 24f);
    }

    String nameType(SpawnDefinition definition, net.risingworld.api.definitions.Npcs.NpcDefinition npc) {
        return text(definition.nameType(), BossUtils.enemyKey(npc, groups));
    }

    List<SpawnDefinition> configuredSpawnDefinitions() {
        List<SpawnDefinition> definitions = groups.spawnDefinitions();
        if (!definitions.isEmpty() || !groups.useTypesFallback())
            return definitions;
        return settings.get().types.stream().map(type -> {
            var npc = Definitions.getNpcDefinition(type);
            String name = npc == null ? Short.toString(type) : npc.name;
            return new SpawnDefinition(Short.toString(type), name, type, type, 1, null, null, null, null, null, null,
                    null, null, null, null, "LAND");
        }).toList();
    }

    private SpawnDefinition randomDefinition(List<SpawnDefinition> definitions) {
        long totalWeight = definitions.stream().filter(definition -> definition.weight() > 0)
                .mapToLong(SpawnDefinition::weight).sum();
        if (totalWeight <= 0)
            return null;
        double roll = random.nextDouble() * totalWeight;
        for (SpawnDefinition definition : definitions) {
            if (definition.weight() <= 0)
                continue;
            roll -= definition.weight();
            if (roll < 0)
                return definition;
        }
        return definitions.stream().filter(definition -> definition.weight() > 0).findFirst().orElse(null);
    }

    private SpawnDefinition requestedDefinition(List<SpawnDefinition> definitions, String requested) {
        if (requested == null || requested.isBlank())
            return null;
        for (SpawnDefinition definition : definitions) {
            if (definition.key().equalsIgnoreCase(requested)
                    || definition.displayName().equalsIgnoreCase(requested)
                    || Short.toString(definition.bossNpcType()).equals(requested))
                return definition;
            var npc = Definitions.getNpcDefinition(definition.bossNpcType());
            if (npc != null && npc.name.equalsIgnoreCase(requested))
                return definition;
        }
        return null;
    }

    private int value(Integer override, int fallback, int minimum) {
        return Math.max(minimum, override == null ? fallback : override);
    }

    private String text(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private int scaledHealth(int baseHealth, int healthPerLevel, int level) {
        long health = (long) baseHealth + (long) Math.max(0, level - 1) * healthPerLevel;
        return (int) Math.min(Integer.MAX_VALUE, health);
    }
}
