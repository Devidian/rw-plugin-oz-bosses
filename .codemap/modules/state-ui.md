# Boss state persistence, rehydration, settings and inspection
<!-- codemap-id: rw-plugin-oz-bosses/state-ui -->

## Responsibility

Boss state persistence, rehydration, settings and inspection. Preserve editable runtime JSON and rehydration behavior. State belongs to Bosses.

## Source and tests

- [`BossStateRepository`](../../src/de/omegazirkel/risingworld/bosses/BossStateRepository.java)
- [`BossGroupPersistence`](../../src/de/omegazirkel/risingworld/bosses/BossGroupPersistence.java) atomically replaces group, member, damage and pending loot snapshots. An incomplete load blocks replacement until a complete load succeeds. Publishing an overflow sack stores its interaction lookup and removes its outstanding loot in the same transaction.
- [`BossGroupPersistenceTest`](../../src-test/de/omegazirkel/risingworld/bosses/BossGroupPersistenceTest.java) exercises write rollback, incomplete load and transaction ownership.
- [`BossGroupRehydrationHandler`](../../src/de/omegazirkel/risingworld/bosses/BossGroupRehydrationHandler.java)
- [`BossViewService`](../../src/de/omegazirkel/risingworld/bosses/BossViewService.java) checks administrator permissions for sector actions and persists threat changes on the selected sector.
- [`BossOverlay`](../../src/de/omegazirkel/risingworld/bosses/ui/BossOverlay.java)
- [`PluginSettings`](../../src/de/omegazirkel/risingworld/bosses/PluginSettings.java)

See the [repository index](../README.md) for lifecycle, build and cross-repository dependencies.
