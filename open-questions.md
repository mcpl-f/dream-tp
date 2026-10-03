# Open Questions

Carried over from the original design notes, plus what came up while scaffolding. Nothing here blocks compiling the current scaffold - it blocks finishing the classes marked `TODO(open question, ...)` in [plan.md](plan.md).

## Product validation

- Is this a good idea at all? Showing up uninvited via teleport, on an "edge of epilepsy" build tour, could read as charming or as intrusive/disorienting depending on the player.
- Any evidence (this server or others) that this kind of hook actually improves new-player retention, versus e.g. a guided `/spawn` tour, an NPC, or just fixing spawn itself?
- Has anyone else built something like this? Worth a quick look before investing further.

## Safe landing

`SafeLocationFinder` (issue #4) ships a conservative version: within the hop radius, nearest-to-target height first, free feet/head space, solid non-liquid support, no lava/water/fire/magma/cactus/cobweb. Still open: should water be valid, and should leaves/slabs/carpets count as support? Both are rejected for now; widen `isSafeStanding` if showcase areas need it. Full pathfinding stays out of scope.

## Scope of active

Both the config comment on the `interaction` section and `DreamInteractionListener` currently treat "mid-dream" as "has an active `dream_sessions` row" - i.e. the whole stretch between first teleport and eventual end, regardless of where the player currently stands. An alternative reading of the original notes is that punishment should only apply while the player is still within the current showcase point's radius (so wandering away naturally "wakes them up" without a punishment message). Not decided; for now "mid-dream" is the whole session.

## No points registered

With no points registered, finite selection is immediately `EXHAUSTED`, so a joining player's dream starts and ends at once (the exit strategy runs) without teleporting anywhere. Worth deciding whether that should also log a warning, so an admin who forgot to register any points finds out from the console instead of wondering why nothing happens.

## Late joiners

Only `PlayerJoinListener` starts or resumes a dream (after the initial countdown). A player already online when the plugin is installed or `/reload`ed never gets a session. Decide whether "only triggers on join" is fine.

## Rejoin after quitting mid-hop

The player's saved Minecraft position may be an intermediate hop location. MVP just resumes the normal dream flow (the next point is picked fresh); if that looks bad in practice, persist and restore the last stable showcase point instead.

## Interop with tg-bridge-boundary-guard

`plugin.yml` lists boundary-guard as a `softdepend` but nothing currently reads it - added as a placeholder because both plugins act on the same population (new, unlinked players) and could visibly step on each other: boundary-guard's spawn-radius restriction + adventure-mode switch + its own warning message could fire in the middle of a DreamTP countdown or hop sequence. Worth deciding, once both are running on the same server:

- Should DreamTP skip (or shorten) the dream for a player boundary-guard is actively restricting, to avoid two unrelated message streams at once?
- Should showcase points ever be allowed inside boundary-guard's spawn radius, or should `/dream add` warn if used there?
- Is a runtime `getPlugin("tg-bridge-boundary-guard")` presence check even worth it, or is staying fully decoupled (as now) simpler and good enough?

## Shared dreams: "recent points" without a dream run id

`shared-dreams` (issue #26) only joins a player to another sleeper if their last `recent-point-window` points do not
overlap, and that must look at the player's **current** dream only. `point_visit_events` (issue #30) is a lifetime log with no
dream/run id, so `recentVisits` alone would reach into the player's earlier dreams. The compromise: `SharedDreams` caps the
window at `DreamSession.visitsDone` (arrivals of the live dream; every arrival is exactly one event), so with fewer visits than
the window it uses what there is and never borrows older points. It is only imprecise for a dream that started before the
event log existed and was resumed after upgrading (its `visitsDone` may count visits that exist only as the legacy
`point_visits` counter, so the window can reach back into the previous dream).

Real fix, deliberately not done yet: a `dream_run_id` on `point_visit_events` (migration + session identity). Also still open:
a joiner in `to-player` mode lands on the sleeper's current spot, which is an intermediate hop location if the sleeper is
mid-teleport; and a sleeper whose last point was removed by an admin cannot be joined (the joiner gets plain point selection
instead of trying the next sleeper).

## Config shape

The original notes wrote durations as `3s` / `350ms` / `2h`. This scaffold used plain numbers with unit-suffixed keys instead (`first-enter-delay-seconds: 3`, `delay-millis: 350`, `max-playtime-hours: 2`) to match every existing sibling plugin's `config.yml` convention (see e.g. tg-bridge-boundary-guard's `message-cooldown-millis`, `condition-reminder.interval-seconds`). Revisit only if a human-friendly duration string is actually wanted badly enough to justify a small parser.
