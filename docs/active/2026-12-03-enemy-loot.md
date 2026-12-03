# Loot per enemy

OZ Bosses owns the configuration, rolls and snapshots. The bundled PluginAPI
0.9.4 provides the NPC death storage. World storage and the plugin's SQLite
database commit independently. Keep existing runtime JSON and optional Wallet
behavior. See the [admin configuration and crash boundaries](../../README.md#loot-per-enemy).

## Validation

- [x] Preserve legacy group loot and add opt-in role tables, level gates and follower roll limits.
- [x] Deliver rolled batches after the vanilla enhancement and snapshot undelivered quantities.
- [x] Run JDK 25 Maven tests and package, entry-point and API checks, and CodeMap validation.
- [x] Inspect both packaged JSON defaults and validate their table references.
- [x] Stage on V80 Development only. Verify artifact hashes, automatic reload, plugin startup, and schema migration.
- [x] Complete all five test definitions and confirm client loot access for bandit corpses and sacks.
- [x] Compare the pending loot before and after the Development plugin reload and reconcile the final sack contents.
- [x] Confirm the level gate and quantity growth after a level-up in the client.
- [x] Confirm separate role tables and a 0% follower chance in the client.
- [x] Confirm boss-last order in the client.
- [x] Reconcile the exact corpse and sack quantities with fully occupied corpse storage.
- [x] Reconcile corpse and sack quantities with one free slot and two rolled items.

The local suite has 24 tests. It exercises both kill orders and contribution
counts, chance, inclusive level thresholds, quantity growth, clamped stacks,
partial acceptance, legacy definitions, migration, snapshot recovery and
transaction rollback. Native storage accessibility and insertion are client
acceptance tasks.

The candidate started on Development on 2026-12-03 at 14:47 UTC. Bosses loaded
61 valid entries, the server logged `RELOADED ALL PLUGINS`, and 13 active
groups were rehydrated. The plugin DB gained the pending-loot snapshot and sack
lookup. The staged JAR SHA-256 is
`594a5d81a2c07f96ba4bcb48e8093ecd6861cd16f566ae570f7e935428c21fab`.
Five manual-only test groups were appended to existing runtime
definitions. Existing group and loot entries compare equal to the backup.

On 2026-12-03 the player completed all five test definitions. OZ Events
recorded five victories between 15:05 and 15:17 UTC, and the ranking recorded
five boss kills and ten follower kills. The group snapshots had no remaining
test encounters. World storage recorded access to the two published overflow
sacks and one legacy sack. The player confirmed removing loot from bandit
corpses and sacks. This run did not record individual roll totals, kill order,
a level-up, or a plugin reload during that run.

A second `ozloot_nostorage` run killed Grabwächter Osric first and then one
follower. At 15:31 UTC, Development reloaded all plugins and restored 14
groups. Osric's snapshot retained the same surviving follower and exact
pending rolls of two gold ingots and two coal. The final kill removed the
encounter snapshot and published one sack with storage ID `18936920`.
The player removed two stacks of one gold ingot and two stacks of two coal,
exactly the expected quantities. The world storage was empty after the claim.

In the `ozloot_level` run, OZ Events recorded Räuberhauptfrau Elara's spawn at
15:34 UTC, level-up to 2 at 15:36 UTC, and group victory at 15:37 UTC.
Hagen was killed first and dropped two grenades and zero coal. Rolf yielded
four coal at level 2, along with a compass, ginger and a medkit. Elara
yielded three gold ingots and ginger. The table produces two coal per
eligible roll. Rolf's four coal match two level-2 rolls, compared with two
coal for one level-1 roll when enabled in `ozloot_split`. No additional
overflow sack was published for this run.

In the repeated `ozloot_split` test, the player killed both followers before
the boss and removed two coal from each follower and three gold ingots from
the boss. No overflow sack appeared.
In the repeated `ozloot_zero` test, followers yielded zero coal.

The capacity tests used a temporary Development build prepared outside the
repository. It filled corpse slots with stones for the manually spawned
`ozloot_capacity` group's followers. It targeted zero free slots at level 1
and one free slot at level 2, then called the normal delivery path.

In the first capacity run both followers died at level 1. Server logs
recorded 21 occupied slots on each corpse, one rolled sickle per follower,
and both rolls redirected to overflow. The player found zero sickles in
either corpse and removed exactly two from sack storage `19129900`.

In the second capacity run, the Sector Threat Level Up action raised Valeria
to level 2 in sector `4,-3`. Both followers had one free slot and rolled two
sickles each. The server recorded one sickle sent to overflow per corpse.
The player confirmed one sickle in each corpse and two in sack storage
`19188079`. All four rolled sickles were accounted for.

After acceptance, Development reloaded the regular Bosses build with the
Sector Threat actions. The capacity-only group and table were removed. The
five original manual test definitions remain available for repeat testing.

## Development client checks

Use an admin in dry open terrain. The spawn announcement gives the boss's
name. Each test group spawns a boss and two followers. Keep the existing
vanilla items visible until their presence has been recorded. Admin event
debugging reports each plugin roll. Record the rolled quantity, the quantity
removed from the corpse, and the quantity removed from the overflow sack.

| Check | Action and expected result |
| --- | --- |
| Boss first and last | Run `/ozboss spawn ozloot_split` twice, changing kill order. The boss gives gold ingots with the conditional bonus and each follower gives two coal at level 1. Vanilla bandits can also roll gold, so use the plugin roll diagnostics to distinguish the plugin contribution. No additional boss roll at the last follower. |
| Chance | Run `/ozboss spawn ozloot_zero`. Followers still spawn and can carry vanilla loot. Plugin loot chance for their coal is 0%. Compare with the guaranteed chance for `ozloot_split`. |
| Level gate and growth | Run `/ozboss spawn ozloot_level`. Kill one follower at level 1 for zero coal. Let a living group member kill the player once, confirm the level 2 announcement, then kill the other follower for four coal. Compare with the two coal from a level 1 `ozloot_split` follower. |
| No corpse storage and reload | Run `/ozboss spawn ozloot_nostorage`. Kill one skeleton follower and leave the rest alive. Confirm two coal are pending in SQLite, then reload all plugins and verify the same pending batch. Kill the remaining follower and boss. Open the sack and remove exactly four coal and the boss rolls. |
| Full or partially accepting corpse | Capture native insertion when the occupied slots and stack limits prevent the entire roll fitting. Confirm vanilla loot stays in place, remove the accepted quantity, and remove exactly the difference from the final sack. |
| Legacy | Run `/ozboss spawn ozloot_legacy`. Corpse contains vanilla loot. Finish the group and open the legacy sack for the iron ore rolls. |

## Development rollback

The pre-test JAR, both packaged defaults, runtime JSON and a consistent
SQLite copy are in `/root/oz-bosses-loot-development-20261203/before` on V80.
Before a downgrade, resolve pending loot and unclaimed overflow sacks because
older builds cannot open or manage them.
