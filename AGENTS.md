# AGENTS.md

## Repository Purpose

This repository owns configurable boss encounters for Rising World Unity,
including boss-group spawning, threat, combat scaling, loot, persistence, and
player/admin inspection.

It remains usable as a standalone Java 25 Maven plugin. Workspace-root
orchestration is optional.

## Ownership

Owns:

- boss group definitions, names, spawn rules, and lifecycle
- threat, combat scaling, rewards, and loot delivery
- active-group persistence and rehydration
- boss-specific commands, UI, settings, and debug output

Does not own:

- Wallet balances or Discord transport internals
- reusable settings, i18n, persistence, logging, or UI helpers from OZ Tools
- workspace-root orchestration

## Mandatory Workflow Rules

- Preserve Java 25, Maven packaging, and GitHub tag-release compatibility.
- Keep runtime JSON files editable and copy packaged defaults only when absent.
- Preserve boss persistence and public/player-facing contracts.
- Use reflection-only bridges for optional Wallet and Discord integrations.
- Keep `Bosses`, the class declared by `plugin.yml`, as the sole Rising World
  `Listener` and sole `registerEventListener(...)` target.
- Keep `Bosses` limited to lifecycle wiring, settings delegation, and one-line
  event dispatch. Feature workflows belong in focused classes under `bosses/`;
  those classes must not implement Rising World's `Listener`.
- Follow `.codex/agents/*.toml` and `docs/policies/repository-policy.md`.
- Keep `README.md`, `HISTORY.md`, `PLANS.md`, and active plans aligned with
  structural or behavior changes.

## Validation

- Run `scripts/verify-entrypoint-architecture.sh`.
- Run `scripts/verify-plugin-api.sh --summary`.
- Run `mvn -B test` and `mvn -B -DskipTests package`.
- Inspect packaged default JSON and both i18n catalogues when those assets
  change.
- Runtime-smoke spawning, combat, persistence rehydration, loot, settings
  reload, and missing optional integrations before release.

## CodeMap

For unfamiliar modules and cross-repository impact, start at [the local CodeMap](.codemap/README.md) and use the [CodeMap skill](.agents/skills/codemap/SKILL.md). Verify relevant source and update and validate affected entries when indexed information changes.

## Temporary resources — definition of done

- Every agent owns its scratch files, processes and delegated work. Pass these
  rules to every delegate. Use a private `mktemp -d` run under an absolute
  `RW_TEMP_ROOT` (default `${XDG_CACHE_HOME:-$HOME/.cache}/risingworld/runs`)
  outside Git or explicitly ignored. Record task, owner and state in RUN,
  assign unique subdirectories and track shared users until the last exits.
- Reuse safe persistent Maven, Yarn and npm caches. Serialize conflicting
  installs or isolate divergent artifacts, SNAPSHOTs and clean verification.
  Never routinely copy whole caches. Remove temporary stores after use.
- At last use, including failure or cancellation, stop owned services and
  remove disposable outputs. Use teardown where safe. Automate deletion only
  inside verified owned scratch areas. Never sweep TMPDIR, shared caches,
  active or foreign runs, or delete by age. Before removing clones or worktrees
  verify delivery, dirty files, local-only history and other users. Preserve
  needed work and branches. Use `git worktree remove`, never recursive deletion
  of registered trees. Review stale registrations before pruning.
- Verify delegates finished, cleanup and Git registrations before closing.
  Report cleanup even if empty. List each required recovery item or blocker
  with absolute path, task, owner, reason, approximate size and cleanup date
  or trigger. Recheck at that point. Unresolved cleanup stays open.
