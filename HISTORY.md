# History / Changelog / Commitlog

<https://www.conventionalcommits.org/en/v1.0.0/>

## [0.9.0] - 2026-12-05 | Manager editor and names

- Add opt-in Manager editing of boss and loot groups with revision checks and reference protection.
- Add revision-aware name-group editing, protect implicit and explicit references, and snapshot names for followers that spawn later.
- Expose the Manager editor toggle in the in-game Bosses administrator settings.
- Snapshot encounter configuration and relevant loot tables, and add bounded water spawning for compatible aquatic NPCs.

## [0.8.0] - 2026-12-03 | Enemy loot and sector controls

- Add separate boss and follower loot tables with inclusive item level requirements. Followers can gain more rolls as the encounter levels up.
- Deliver loot to the existing corpse storage where possible. Pending quantities survive plugin reloads and go into one overflow sack at the end of the encounter.
- Preserve the original group loot behavior for legacy configuration.
- Add Level Up, Reset and Push to the administrator Sector Threat tab, with localized icon tooltips.

## [0.7.1] - 2026-12-01 | Rising World 0.9.4

- Update the provided Rising World Plugin API to 0.9.4.


## [0.7.0] - 2026-11-28 | OZ Events integration

- Boss encounter and informant purchase events are available through OZ Events with per-event controls. Previous Discord event channel settings are ignored.
- Requires OZ Tools 0.31.0 or later. OZ Events is optional.

## [0.6.3] - 2026-11-27 | Encounter recovery and bounties

- Boss groups, members and damage records are saved as a complete snapshot. If an encounter cannot be loaded completely, the plugin preserves the last stored snapshot until a successful load. Reload after resolving a storage error to retry recovery.
- Boss bounties use the currently installed Wallet provider, including after a Wallet reload. A failed payout is never automatically replayed.

## [0.6.2] - 2026-11-18

- Add player erasure for boss rankings and damage; persist killer DBIDs for precise future anonymization and migrate older group rows.

## [0.6.1] - 2026-10-15 | Discord event threads

- feat: Route boss and Informant Discord events into configurable threads.

## [0.6.0] - 2026-09-30 | Player shortcut visibility

- change: add a per-player Bosses shortcut visibility setting.

## [0.5.2] - 2026-09-25 | Boss outfits and Informant dialog

- add: configurable humanoid outfit and weapon choices with packaged-default fallback for existing groups.
- add: Informant opens its dialog with the number of active groups sighted in the player's sector.
- fix: position the Informant dialog title above its body text.

## [0.5.1] - 2026-09-24 | Informant mail delivery

- fix: query OZ Mail's active subject limit through the shared bridge before truncating Informant mail subjects.
- fix: retain a player-readable Informant refund message if an i18n catalogue lookup fails.

## [0.5.0] - 2026-09-23 | JSON-only settings runtime

- change: use JSON-only world settings and require manual transfer of legacy Properties values.

## [0.4.2] - 2026-09-18 | Release pipeline compatibility

- fix: install PluginAPI 0.9.3.2 in release validation and publishing workflows.

## [0.4.1] - 2026-09-18 | Informant delivery feedback

- fix: show successful Informant intelligence delivery and failed-mail refunds in native result dialogs, including the safe mail failure reason.
- feat: optionally announce successful Informant purchases to a dedicated Discord channel; the default channel ID `0` keeps it disabled.
- fix: localize the Informant-event Discord setting in German and English.

## [0.4.0] - 2026-09-14 | Threat and encounter controls

- feat: add configurable player-death threat and independently suppressible boss-event announcements.
- feat: expose player-death threat in the administrator PluginSettings panel.
- fix: vary boss NPC weapon modifiers from Merciless through Godly and validate loaded loot entries.

## [0.3.0] - 2026-09-13 | Informant administration

- feat: add a Boss groups administrator view that only lists active boss-group NPCs.
- feat: add an Informants administrator tab with sector, balance, rename, and dissolve actions.
- change: route Informant sales to persistent Bosses-owned Wallet accounts and transfer their balances to the world account before archival.

## [0.2.3] - 2026-09-12 | Informant menu icons

- fix: register dedicated male and female Informant radial-menu icons in both icon styles.
- change: shorten the German Informant creation labels.

## [0.2.1] - 2026-09-05 | PluginAPI compatibility

- build: update the bundled PluginAPI and JSON settings baseline for the native web release wave.
- feat: announce boss followers consistently alongside their boss encounters.
- change: migrate Boss settings and translations to JSON while retaining existing configuration.

## [0.2.0] - 2026-08-10 | Overflow progression

- feat: level up a random active boss group when the configured sector maximum is reached and overflow progression is enabled
- balance: reduce overflow progression threat by one configured threshold without going below zero
- fix: localize all boss spawn settings in the in-game plugin settings panel
- fix: keep boss combat handling safe when an NPC instance is unavailable

## [0.1.4] - 2026-08-07 | Dummy appearance variety

- change: broaden dummy boss clothing choices and add a 25% compatible-hat chance

## [0.1.3] - 2026-08-05 | Debug safety

- fix: keep administrator debug messages null-safe when unnamed NPCs are hit

## [0.1.2] - 2026-07-31 | Configurable spawn boundaries

- feat: optionally prevent automatic boss spawns inside Rising World Areas
- feat: configure a maximum number of active boss groups per sector
- fix: expose the new spawn settings in PluginSettings with German and English labels
- fix: remove the redundant overlay command-status hint

## [0.1.1] - 2026-07-25 | Mining drill threat

- fix: count mining drill terrain changes with the configured pickaxe threat
- build: publish canonical GitHub release metadata for OZ Tools update checks

## [0.1.0] - 2026-07-24 | Initial boss encounters

- fix: derive live-NPC rehydration and spawn boundaries from 256 chunks per sector axis
- balance: add per-group health progression and inverse random-spawn weights
- feat: add separate male/female names and tiered loot tables for every default group
- feat: add relative per-group weighting for random boss spawns
- feat: support per-group boss/follower health scaling, follower NPC, minimum-distance overrides, and admin dropdown names
- refactor: reduce `Bosses` to lifecycle wiring and delegated Rising World event methods
- refactor: move runtime composition, state models, persistence migrations, threat rules, settings metadata, and overlay data into feature-owned classes
- refactor: remove the unused Mail bridge and static plugin/UI access paths
- i18n: localize administrator debug diagnostics, loot fallback messages, bounty feedback, and admin permission errors
- refactor: route event logic through feature handlers while retaining all Rising World event bindings in `Bosses`
- feat: package overwriteable default boss names, groups, and loot JSON files; create editable runtime copies on first start
- fix: derive automatic and manual spawn choices from `groups.json`, including groups added after deployment
- fix: retain active boss-group identity and configured name/loot keys across plugin reloads
- build: update the shared OZ Tools dependency to version 0.23.8

## [0.0.1] - 2026-07-21

- change: rename template and shared menu icon keys to their final semantic names
- feat: adopt Plan 04 shortcut visibility and runtime standard conventions
- build: update the OZTools baseline dependency and CI checkout reference to `0.21.0`
- build: update the OZ Tools baseline dependency to `0.23.1`

- feat: add canonical optional WalletBridge scaffold and shared Info/Status radial-menu action
- refactor: route the template status command to the shared Tools Info/Status panel
- feat: scaffold shared Tools UI, indicator, info/status, grouped settings, and logger conventions
- refactor: remove feature-plugin integration helper stubs from the generic template baseline
- build: align template Tools dependency with 0.18.0 shared settings baseline
- feat: add admin-only `PluginSettings` metadata registration example
- feat: default `reloadOnChange` to true in template settings
- docs: add synchronized portfolio `DESIGN.md` baseline
- fix: restore colored one-line plugin welcome message
- docs: standardize agent prompts, PR checklist, and runtime smoke-test guidance
- build: add API verification helper and stricter CI/release validation flow
- build: package only `README.md` and `HISTORY.md` into release artifacts
## [0.2.2] - 2026-09-11 | Headhunter intelligence

- feat: add persistent male/female Headhunter Informants that sell localized active boss-group coordinate reports by mail.
- feat: add the configurable per-member Informant intelligence price with Wallet charge/refund handling.
- fix: release the modal UI correctly after accepting or declining an Informant offer.
- change: expand dummy clothing variation and equip a random compatible hat with 25 percent probability.

## Unreleased

- Add opt-in Manager editing of boss and loot groups with revision checks and reference protection.
- Snapshot encounter configuration and relevant loot tables, and add bounded water spawning for compatible aquatic NPCs.
