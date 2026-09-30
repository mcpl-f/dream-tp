# Open Questions

Carried over from the original design notes, plus what came up while scaffolding. Nothing here blocks compiling the current scaffold - it blocks finishing the classes marked `TODO(open question, ...)` in [plan.md](plan.md).

## Product validation

- Is this a good idea at all? Showing up uninvited via teleport, on an "edge of epilepsy" build tour, could read as charming or as intrusive/disorienting depending on the player.
- Any evidence (this server or others) that this kind of hook actually improves new-player retention, versus e.g. a guided `/spawn` tour, an NPC, or just fixing spawn itself?
- Has anyone else built something like this? Worth a quick look before investing further.

## Safe landing

`SafeLocationFinder` (issue #4) ships a conservative version: within the hop radius, nearest-to-target height first, free feet/head space, solid non-liquid support, no lava/water/fire/magma/cactus/cobweb. Still open: should water be valid, and should leaves/slabs/carpets count as support? Both are rejected for now; widen `isSafeStanding` if showcase areas need it. Full pathfinding stays out of scope.

## Interrupt vs. natural end

`DreamCoordinator.endSession` (runs the configured exit strategy) and `DreamInteractionListener` (cancel-and-message on a protected interaction) were written as two separate, currently-unconnected paths. The original notes describe punishment as its own thing ("cancel event, then immediately teleport back OR another showcase point, no countdown") - which sounds like a per-incident action, not necessarily the same as ending the whole session via `endSession`. Needs a decision:

- Does a punished interaction end the session (same as aging out), just trigger an immediate extra hop within the same session, or only cancel + message with no teleport at all?
- Should punishment use the exit strategy at all, or does it need its own behavior?

## Scope of active

Both the config comment on the `interaction` section and `DreamInteractionListener` currently treat "mid-dream" as "has an active `dream_sessions` row" - i.e. the whole stretch between first teleport and eventual end, regardless of where the player currently stands. An alternative reading of the original notes is that punishment should only apply while the player is still within the current showcase point's radius (so wandering away naturally "wakes them up" without a punishment message). Pick one before wiring P2.

## No points registered

With no points registered, finite selection is immediately `EXHAUSTED`, so a joining player's dream starts and ends at once (the exit strategy runs) without teleporting anywhere. Worth deciding whether that should also log a warning, so an admin who forgot to register any points finds out from the console instead of wondering why nothing happens.

## Late joiners

`DreamSchedule` only continues sessions `PlayerJoinListener` already started. A player online when the plugin is first installed, or across a `/reload`, never gets an initial session and so is invisible to the periodic job too. Decide whether the job should also bootstrap eligible online players it finds with no active session, or whether "only triggers on join" is fine.

## Interop with tg-bridge-boundary-guard

`plugin.yml` lists boundary-guard as a `softdepend` but nothing currently reads it - added as a placeholder because both plugins act on the same population (new, unlinked players) and could visibly step on each other: boundary-guard's spawn-radius restriction + adventure-mode switch + its own warning message could fire in the middle of a DreamTP countdown or hop sequence. Worth deciding, once both are running on the same server:

- Should DreamTP skip (or shorten) the dream for a player boundary-guard is actively restricting, to avoid two unrelated message streams at once?
- Should showcase points ever be allowed inside boundary-guard's spawn radius, or should `/dream add` warn if used there?
- Is a runtime `getPlugin("tg-bridge-boundary-guard")` presence check even worth it, or is staying fully decoupled (as now) simpler and good enough?

## Config shape

The original notes wrote durations as `3s` / `350ms` / `2h`. This scaffold used plain numbers with unit-suffixed keys instead (`first-delay-seconds: 3`, `delay-millis: 350`, `max-playtime-hours: 2`) to match every existing sibling plugin's `config.yml` convention (see e.g. tg-bridge-boundary-guard's `message-cooldown-millis`, `condition-reminder.interval-seconds`). Revisit only if a human-friendly duration string is actually wanted badly enough to justify a small parser.
