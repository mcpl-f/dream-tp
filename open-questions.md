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

With no points registered, selection is immediately `EXHAUSTED`, so a joining player's dream starts and ends at once without teleporting anywhere. A new dream that never arrived anywhere now logs one console warning (not shown to the player) saying there was no showcase point to send them to, so an admin who forgot to register points finds out from the log.

## Late joiners

Only `PlayerJoinListener` starts or resumes a dream (a new one after the initial countdown, a saved one at once). A player already online when the plugin is installed or `/reload`ed never gets a session. Decide whether "only triggers on join" is fine.

## Rejoin after quitting mid-hop

The player's saved Minecraft position may be an intermediate hop location. Rejoining teleports nobody - the dream resumes, the regular timer starts and the player stands where the server saved them until the first timer or interaction. If that looks bad in practice, send them back to the dream's last point on rejoin (it is known from the dream's visits).

## Interop with tg-bridge-boundary-guard

`plugin.yml` lists boundary-guard as a `softdepend` but nothing currently reads it - added as a placeholder because both plugins act on the same population (new, unlinked players) and could visibly step on each other: boundary-guard's spawn-radius restriction + adventure-mode switch + its own warning message could fire in the middle of a DreamTP countdown or hop sequence. Worth deciding, once both are running on the same server:

- Should DreamTP skip (or shorten) the dream for a player boundary-guard is actively restricting, to avoid two unrelated message streams at once?
- Should showcase points ever be allowed inside boundary-guard's spawn radius, or should `/dream add` warn if used there?
- Is a runtime `getPlugin("tg-bridge-boundary-guard")` presence check even worth it, or is staying fully decoupled (as now) simpler and good enough?

## Dreams are rows with ids; visit events point to them

`dream_sessions` used to be one row per player that every new dream overwrote (`INSERT OR REPLACE`), so a dream had no identity and
the event log (#30) could not say which dream a visit belonged to. Migration 6 rebuilds it: every dream is its own row with an `id`,
nothing is deleted or overwritten any more, only the player's single active dream is updated (`visits_done`, then `active = 0` at the
end - an inactive row is a finished dream), and a partial unique index (`player_uuid` where `active = 1`) makes a second active
dream for one player impossible. `point_visit_events.dream_session_id` points to the dream a visit happened in. This is what
`finite` ("each point once per dream") and the `shared-dreams` recent-point window use, so neither can reach into an earlier dream.

Known gaps: events logged before migration 6 have no dream (`NULL`), so a dream that was active at the moment of the upgrade
forgets its earlier visits once (it may repeat a point), and the old finished dreams have no events attached. The ordered history
itself only exists since #30 and the aggregate that preceded it is gone (see below). No retention/cleanup of the ever-growing
`dream_sessions` and `point_visit_events` is done (same as #30).

## Finite selection is per dream, not per player

`point-selection.mode: finite` used to mean "every point at most once for the player's whole life". After the first complete pass
no later dream (bed bounce, another wave) could ever start: selection was `EXHAUSTED` immediately, so the countdown ran and then
nothing happened (and, as a new dream is only saved after its first arrival, nothing showed up in `dream_sessions` either). It now
means "at most once per dream": the visited set is the points of the events that belong to the current dream (see above). A new
dream that cannot start because there is nothing to select logs one console warning (not shown to the player).

## Shared dreams: still open

- A joiner in `to-player` mode lands on the sleeper's current spot, which is an intermediate hop location if the sleeper is
  mid-teleport.
- A sleeper whose last point was removed by an admin cannot be joined: the joiner gets plain point selection instead of trying
  the next sleeper.

## Why `point_visits` was dropped

`point_visits` was the old aggregate (one row per player and point with a `visit_count`, no order, no time). Issue #30 replaced it
with the `point_visit_events` log and kept the table read-only so servers with old data kept their lifetime counters. It is gone now
(migration 5) because: nothing writes to it any more; the only reader added its counters on top of the event counts, and finite
selection no longer uses lifetime history at all (see above); a second source of truth for "how often" is a trap for the planned
weighted selection (#13), which should derive counts from the event log alone; and the aggregate can never become real history
(its order and times are unknown). The cost: servers upgrading from before #30 lose those old lifetime counters. Nothing played
with them since they only fed "has the player seen this point", which is per dream now.

## Config shape

The original notes wrote durations as `3s` / `350ms` / `2h`. This scaffold used plain numbers with unit-suffixed keys instead (`first-enter-delay-seconds: 3`, `delay-millis: 350`, `max-playtime-hours: 2`) to match every existing sibling plugin's `config.yml` convention (see e.g. tg-bridge-boundary-guard's `message-cooldown-millis`, `condition-reminder.interval-seconds`). Revisit only if a human-friendly duration string is actually wanted badly enough to justify a small parser.
