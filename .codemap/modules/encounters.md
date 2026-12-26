# Encounter spawning, combat and reward handling
<!-- codemap-id: rw-plugin-oz-bosses/encounters -->

## Responsibility

Encounter spawning, combat and reward handling. BossRuntime wires handlers. The plugin owns boss-group rules and uses optional Wallet and structured event integrations.

## Source and tests

- [`BossRemoteConfiguration`](../../src/de/omegazirkel/risingworld/bosses/BossRemoteConfiguration.java) owns opt-in, revision-aware Manager operations over `groups.json`, `loot.json` and `names.json` through `bossConfigurationV1` and `bossNameGroupsV1`. Its shared revision covers all three files.
- [`BossNameCatalog`](../../src/de/omegazirkel/risingworld/bosses/BossNameCatalog.java) resolves implicit name groups and provides per-encounter snapshots used by later followers. The existing group snapshot stores the selected name lists.
- [`BossRuntime`](../../src/de/omegazirkel/risingworld/bosses/BossRuntime.java)
- [`BossSpawnHandler`](../../src/de/omegazirkel/risingworld/bosses/BossSpawnHandler.java)
- [`BossCombatHandler`](../../src/de/omegazirkel/risingworld/bosses/BossCombatHandler.java)
- [`BossRewardHandler`](../../src/de/omegazirkel/risingworld/bosses/BossRewardHandler.java) rolls boss loot at the boss's death using its saved NPC ID. It delivers each batch after the vanilla enhancement and publishes overflow on completion.
- [`BossLootHandler`](../../src/de/omegazirkel/risingworld/bosses/BossLootHandler.java) selects level-eligible loot and measures each storage transfer.
- [`BossLootHandlerTest`](../../src-test/de/omegazirkel/risingworld/bosses/BossLootHandlerTest.java) covers both kill orders, chance, level thresholds, quantity and partial storage results.
- [`BossThreatService`](../../src/de/omegazirkel/risingworld/bosses/BossThreatService.java)
- [`BossCombatHandlerTest`](../../src-test/de/omegazirkel/risingworld/bosses/BossCombatHandlerTest.java)
- [`WalletBridge`](../../src/de/omegazirkel/risingworld/bosses/WalletBridge.java) resolves the configured bounty currency with OZ Tools and pays in that code. [`WalletBridgeTest`](../../src-test/de/omegazirkel/risingworld/bosses/WalletBridgeTest.java) covers missing and replaced providers.

See the [repository index](../README.md) for lifecycle, build and cross-repository dependencies.

[BossGroupCatalog](../../src/de/omegazirkel/risingworld/bosses/BossGroupCatalog.java) applies the optional group bountyCurrency before the global integration setting. [Bounty tests](../../src-test/de/omegazirkel/risingworld/bosses/BossBountyCurrencyTest.java) distinguish inheritance, dynamic default and explicit assignment.
