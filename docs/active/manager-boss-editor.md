# Manager boss editor

## Objective and constraints

Support opt-in Manager configuration, safe active encounter snapshots, and aquatic encounters while retaining existing JSON formats and default land behavior. OZ Tools owns transport and the Manager owns authorization.

## Work

- [x] Snapshot encounter definitions and loot for new groups, retaining legacy recovery behavior.
- [x] Add bounded aquatic positioning using available chunk and NPC metadata.
- [x] Add validated revision-aware configuration operations with safe persistence and activation.
- [x] Document configuration and check compatibility with existing groups.
- [x] Run architecture/API checks, targeted tests and Maven build.
- [x] Verify remote requests, local-edit conflicts and configuration persistence on Development.
- [ ] Verify native water placement, land spawning and active encounter rewards with a player.

## Risks and validation

Preserve active rewards and persisted group state across reloads. Detect local file edits and reject stale edits. Exercise failed persistence, referenced loot, concurrent revisions, invalid IDs and legacy snapshots. Water positioning uses chunk surface data and requires native player acceptance. Development integration remains a workspace-level acceptance gate.

## Integration and rollback

The connector request contract is owned jointly with OZ Tools and the Manager. The feature is disabled by default and requires the shared request registration capability. Retain the existing JSON configuration and database backup when rolling back. A prior plugin version can read the original JSON groups and tables and ignores optional loot display names. It does not interpret encounter snapshots introduced by this change, so do not roll back while encounters using changed groups remain active.

Java 25 packaging, 31 tests, the entry-point check and the API check passed.
Development loaded the candidate automatically and restored 30 active
encounters. The isolated Manager verified CRUD, blocked loot deletion, local
edit conflicts, restart persistence and opt-in enforcement. Native acceptance
remains open for water clearance, swim status immediately after creation,
follower placement and active encounter rewards.


## Name groups and equipment catalogs

- [x] Add `bossNameGroupsV1` and include `names.json` in the shared revision.
- [x] Block deletion for explicit and automatic name-group references.
- [x] Persist a name snapshot for each encounter and recover existing records.
- [x] Verify Development Manager API writes, local file edits and reload with
  the new capability and native clothing catalog.
- [x] Spawn an encounter, edit its name group, trigger a later follower, then
  spawn a second encounter and compare the old and new names.

Rollback restores the prior plugin artifacts and preserves the three runtime
JSON files. The name definitions keep their existing file format. An older
plugin uses its live name catalog for any followers it spawns after rollback.
