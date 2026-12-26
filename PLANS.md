# OZ Bosses plan

- [ ] Verify informant fees, a failed delivery refund and global and group-specific bounty payments with separate currencies on Development.
- [ ] Complete [Manager boss editor and water-spawning integration](docs/active/manager-boss-editor.md), including Development acceptance of name groups and encounter name snapshots.

- [x] Complete [per-enemy loot acceptance](docs/active/2026-12-03-enemy-loot.md) on Development.

- [ ] Validate the next-300926 change on Development with a controlled player check.

- [x] Scaffold standalone plugin from the current Maven baseline.
- [x] Implement persisted threat, boss groups, combat ranking, scaling, corpse rewards, and optional Wallet bounty.
- [x] Add per-group health/weight defaults, separate name catalogues, and tiered loot tables.
- [ ] Validate NPC/item IDs and balance on the development server.
- [x] Make clothing and weapon loadouts configurable through group definitions.

Planning is stored in repository-local docs.

- Active implementation tasks: [docs/active/](docs/active/)
- Roadmaps and larger plans: [docs/roadmaps/](docs/roadmaps/)
- Completed phase summaries: [docs/phase-archive.md](docs/phase-archive.md)
- Planning and documentation standards: [docs/policies/repository-policy.md](docs/policies/repository-policy.md)

Every implementation plan must include objective, ownership, dependencies, risks, validation strategy, affected repositories/plugins, rollback considerations, and a markdown checkbox checklist.

## Boss group snapshot recovery

- [x] Replace group, member and damage rows atomically, and preserve the stored snapshot after an incomplete load.
- [x] Test write failures, existing transaction ownership and incomplete reads with SQLite.
- [ ] Validate boss spawning, reload rehydration and recovery after a failed snapshot read on Development.

## Player erasure

- [x] Delete ranking and damage records; anonymize retained killer attribution in the database and live group cache.
- [x] Persist killer DBID for exact attribution in new group records and migrate legacy group tables.
- [ ] Connect to the shared erasure coordinator and inspect historical name-only records for renamed players.
- [ ] Validate live boss group behavior on Development with a database backup and rollback point.

The SQLite tests cover legacy schema migration and unrelated player retention. Historical killer names from before the DBID migration may require a separate name-history audit.

## 2026-08-07 Dummy appearance follow-up

- Objective: increase default dummy-clothing variety and give compatible hats a 25% spawn probability.
- Ownership: `rw-plugin-oz-bosses`; no persistence or public API changes.
- Risk and rollback: unknown clothing definitions remain skipped; rollback is the previous plugin artifact.
- Validation: Maven test/package, API and sole-listener checks, then Dev reload/log review.
- [x] Implement and validate the random outfit and hat selection.

Discord event thread routing is implemented locally; Development Discord validation and the separately authorized release remain open. Configuration is documented in README.md.
