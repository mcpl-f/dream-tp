# Change Plan

How DreamTP is built and what it does at runtime. Behavior that is genuinely undecided lives in [open-questions.md](open-questions.md).

## Structure Note

Lifecycle split: `Plugin` is thin, `Bootstrap` composes and registers, `Runtime` owns shutdown cleanup. The plugin is small, so there is no `AppContext`/registrar layer - add one only once wiring actually grows. DB access is `LocalDatabase` + `MigrationRunner` + one repository per concern, plain JDBC, Lombok `@RequiredArgsConstructor`.

## Current Structure

```text
me/fulcanelly/dreamtp/
  DreamTeleportPlugin.java            # Bukkit entrypoint; config + lifecycle; public isDreaming(Player) for other plugins
  boot/
    DreamTpBootstrap.java               # composition root: builds db/repos/services, registers listeners and /dream
    DreamTpRuntime.java                 # isDreaming; shutdown: cancels timers/hops via their owners, then closes the db
  config/
    DreamTpConfig.java                  # typed, validated settings records (one per config.yml section)
    ConfigLoader.java                   # the only raw-YAML reader: config.yml -> DreamTpConfig, lang/*.yml -> MessageCatalog
    ConfigValidator.java                # range/consistency checks, errors name the YAML path
    InvalidConfigException.java         # every problem of one load; the plugin disables itself on it
    MessageCatalog.java                 # player-facing text per locale
  dream/
    DreamCoordinator.java               # live sessions (in memory) + the transition flow: end? -> shared? -> selection -> teleport
    SharedDreams.java                   # which sleeper to join / gather at (decision only; the coordinator moves people)
    commands/
      DreamStartCommand.java              # /dream start <player>: an admin puts an online player into a dream now
    model/
      DreamSession.java                   # one player's live dream; durable once its first arrival is committed
      DreamContext.java                   # player + session, handed to end conditions / exit actions
      OriginalPosition.java               # where to send the player back to
      PointVisit.java                     # one recorded arrival at a point
      VisitProgress.java                  # "visit X of Y" prefix of a dream's chat lines
      VisitReason.java                    # why a visit happened (stored with the event, for debugging only)
    eligibility/
      PlayerEligibilityStrategy.java      # who qualifies on join (interface, list built in bootstrap)
      FirstJoinEligibilityStrategy.java   # first ever join only
      PlaytimeEligibilityStrategy.java    # total playtime below eligibility.max-playtime-hours
      BedBounceRitual.java                # the voluntary way in/out: N quick bounces on one bed
    wave/
      NewcomerWaves.java                  # configured waves: which is due / pending, which wave a dream is
      NewcomerWave.java                   # position in the list, due playtime, visits
    selection/
      PointSelectionStrategy.java         # picks the next point or EXHAUSTED (from point-selection.mode)
      FinitePointSelectionStrategy.java   # points not yet visited in this dream; EXHAUSTED when none is left
      CyclicPointSelectionStrategy.java   # never runs out: random avoiding the last N visits, or in order, wrapping
      PointSelectionContext.java          # points, visited ids, recent ids
      PointSelectionResult.java           # a point or EXHAUSTED
    finish/
      condition/
        DreamEndCondition.java              # reasons to end that are independent of selection
        PlaytimeEndCondition.java           # finish.mode: playtime
        VisitLimitEndCondition.java         # a wave's visits, or finish.mode: max-visits; also the "N" of "(visit/N)"
      action/
        DreamExitAction.java                # where the player goes when the dream ends
        ReturnToOriginAction.java           # finish.exit-mode: return-origin
        StayAtLastPointAction.java          # finish.exit-mode: stay
        ExitMessageAction.java              # wraps the chosen action, then says an on-exit line
    schedule/
      DreamSchedule.java                  # per-player timer -> countdown -> next point; reset / waitThenCountdown / triggerNow / cancel
    presentation/
      CountdownPresenter.java             # renders "N seconds left" as chat or title (+chat)
      DreamMessageService.java            # countdown, on-interrupt, on-enter, on-exit lines
    listeners/
      PlayerJoinListener.java             # join -> coordinator.onJoin
      PlayerQuitListener.java             # quit -> drop live work, keep the durable dream
      BedBounceListener.java              # movement -> bed bounces -> enter or leave a dream (registered only with bed-bounces-entry listed and bed-bounces.enabled)
      DreamInteractionListener.java       # cancel protected interaction, interrupt line, immediate next point
      InteractionPolicy.java              # which interactions count (doors/buttons/levers allowed)
    repository/
      DreamSessionRepository.java         # one row per dream, never deleted; the active one is updated
      PointVisitRepository.java           # append-only visit event log; each event points to its dream
      NewcomerWaveRepository.java         # which waves a player has completed
  point/
    model/ShowcasePoint.java            # admin-registered location
    repository/ShowcasePointRepository.java       # add/remove/list points
    repository/DuplicatePointKeyException.java
    commands/DreamPointCommands.java    # /dream add|remove|list via Incendo Cloud
  teleport/
    TeleportStrategy.java               # how a player reaches a point (picked from teleport.mode)
    DirectTeleportStrategy.java         # one jump to the exact point
    HopTeleportStrategy.java            # N safe random hops around the point, then the exact point
    TeleportSequence.java               # cancellable handle; one per player
    TeleportOutcome.java                # ARRIVED / FAILED
    TeleportEffects.java                # particle + sound after every landing
    SafeLocationFinder.java             # conservative safe spot near a point (hops only; the final point is trusted)
  persistence/
    LocalDatabase.java                  # SQLite connection
    MigrationRunner.java                # showcase_points, dream_sessions, point_visit_events, completed_newcomer_waves
```

All of the above is implemented and covered by tests. Not in the code yet: Adventure mode as the protection layer (#12), weighted point selection (#13), a player's own client locale (#21; messages use `default-locale`), and a narrower container check (see P3).

## Who, when, how long

Starting, ending and the exit are three independent settings.

```text
start   eligibility.mode (a list, any entry is enough)
          playtime-waves     scheduled short dreams as playtime grows (newcomer.waves)
          playtime           on join, while total playtime < eligibility.max-playtime-hours
          first-join         on join, only the very first time on the server
          bed-bounces-entry  the player starts one themselves by bouncing on a bed (bed-bounces.*)
        eligibility.max-playtime-hours belongs to the playtime mode only.
        An admin can always start one with /dream start <player>, whatever eligibility.mode lists.

end     finish.mode (a list, any entry is enough)
          points-exhausted   always on: finite selection ran out of points
          playtime           total playtime >= finish.max-playtime-hours (its own number, not the eligibility one)
          max-visits: N      the dream had N visits (not for waves: a wave ends after its own visits)

exit    finish.exit-mode: return-origin (back where the dream began) | stay (at the last point)
```

On join the coordinator decides in this order:

```text
PlayerJoinEvent
   -> a saved (unfinished) dream exists: resume it, whatever eligibility says (nothing is teleported)
   -> newcomer waves are listed and one is left: wait until it is due, then the countdown, then begin
   -> first-join / playtime hold: the countdown, then begin
   -> otherwise nothing; a player can still start a dream by bouncing on a bed
```

Once every wave is completed, the join-time modes decide again.

Point selection (`point-selection.mode`): `finite` picks a point not yet visited in the current dream and reports EXHAUSTED when none is left, so a new dream can visit them all again; `cyclic` never runs out and, in random order, avoids the dream's last `ensure-last-points-uniq` visits. `random-order: false` goes by registration order in both. A dream with no registered point to go to ends at once, saves nothing and logs one console warning.

## Live state and durable state

```text
live (memory)                                    durable (SQLite)
DreamCoordinator.activeSessions: who is          dream_sessions: one row per dream (never deleted),
  dreaming right now (DreamTpRuntime /             the active one updated (visits_done, active = 0 at the end);
  DreamTeleportPlugin#isDreaming)                  a partial unique index allows one active dream per player
DreamSchedule: timers and countdowns             point_visit_events: append-only, one event per arrival,
DreamSession: pending teleport, last point,        pointing to its dream; finite selection and the shared-dream
  last arrival time, "entering" flag               window read the current dream's events
                                                 completed_newcomer_waves: which waves a player finished
                                                 showcase_points: the admin's points
```

- A player is **active** from the moment their dream starts (the session is put in memory before its first teleport) until it ends or they quit. A join countdown or the wait for a wave is not a dream yet.
- Persistence is durability, not synchronization: hot paths only ask the in-memory map. SQLite is read when a player joins (saved dream), for the visit history that selection and shared dreams look at, and for the points. These transition reads are synchronous on the server thread (known gap, see issue #19).
- A new dream is written only after its first teleport **arrives**; a failed first teleport leaves nothing behind. Visit, last point and progress are committed after each final arrival, never before. An established dream whose teleport fails keeps its progress and retries after a fresh interval.
- Quit cancels timers, countdowns and pending hops and keeps the durable dream and its visits. Rejoin builds fresh live state from them; an old partial countdown or hop is never resumed.
- Plugin disable cancels every pending hop and forgets live state; durable dreams stay.
- The old aggregate table `point_visits` is gone: servers upgrading from before the event log lose those lifetime counters. Events logged before dreams had ids belong to no dream.

## Runtime flow

```text
Dream starts (join countdown due / wave due / bed bounce / admin /dream start)
   -> session put in memory, original position captured
   -> end condition matched (playtime, max-visits)           -> exit action, dream ends
   -> shared dreams: joins a sleeper's last point if one can be joined (see below)
   -> selection picks a point (EXHAUSTED                      -> exit action, dream ends)
   -> TeleportStrategy: direct, or hop = N safe random spots around the point, ending at the exact point
   -> final arrival: dream persisted (first time), visit + last point committed
   -> DreamSchedule.reset: next-point-interval-seconds -> countdown-seconds -> next-point flow again

Dream ends (any way)
   -> pending teleport cancelled; if the player ever arrived: exit action, an on-exit line, the row marked inactive
   -> a newcomer wave is stored as completed, then the player waits for the next one
   -> a dream that never arrived has nothing to exit from or persist

Newer transition (interaction, bed-bounce leave, timer) replaces older pending countdown/teleport work for that player.
```

Bed bounces (`bed-bounces.*`, needs `bed-bounces-entry` in `eligibility.mode`): `count` quick bounces on the same bed, each at most `max-gap-millis` after the previous one. Another bed, a longer pause or landing elsewhere starts the count over. Without a dream it starts a manual dream at once - no countdown, never a newcomer wave - and says an on-enter line; the same bounces during a dream leave it (the exit action runs, a wave counts as completed). A player who already has a dream, running or saved, cannot start another this way.

Admin start (`/dream start <player>`, permission `dreamtp.command.admin`, also usable from the console): the same manual entry for an online player, found by exact name (Bukkit's lenient lookup would match a prefix). It needs no bed-bounce setup and ignores `eligibility.mode`, says no on-enter line (those are about the bed) and tells the admin if the player already has a dream or is not online. The first visit is stored as `manual_entry_admin` instead of `manual_entry_bed`.

Shared dreams (`shared-dreams.*`): only online players with a live dream are involved, nothing is stored. Entering a dream never moves the sleepers it joins. On a trigger (an interaction) or on a timer, `one` joins one sleeper, `all` moves every sleeper to one destination; `independent` (timer only) leaves everyone alone. A sleeper is only joined if their last `recent-point-window` points of the current dream do not overlap with the mover's. Each player keeps their own dream: own visits, end and exit.

## Listener semantics

- **Join** -> `coordinator.onJoin` (order above). **Quit** -> `coordinator.onQuit`.
- **Bed bounce** -> a downward step followed at once by an upward one with the feet at the top of a bed; completing the ritual enters or leaves a dream.
- **Protected interaction**, only while the player is active: block break and place, opening a container, and right-clicking any other block (main hand only). Each kind can be switched off in `interaction.*`, and doors, trapdoors, fence gates, buttons and levers stay allowed while `interaction.allow.*` says so. The event is cancelled, a random on-interrupt line is shown (prefixed with the visit progress if known) and `coordinator.interrupt` skips the timer and countdown: the next-point flow runs on the next tick. Several events from one action collapse into one transition.
- **Adventure mode**: DreamTP never changes anyone's game mode. For a player who is already in Adventure mode, breaking is cancelled before any block event, so `interaction.adventure-arm-swing-fallback` treats an arm swing with no interact event in the same tick as a break attempt.
- Nothing else is handled: no damage, entity, drop/pickup or command events, and no protection while the player is only counting down to their first teleport.

## P3: Polish

- Narrow `DreamInteractionListener`'s container detection from "any `InventoryHolder` block" to an explicit list.
- Use the player's own client locale for messages once the Bukkit API in use exposes it (`DreamMessageService`).
- Decide open-questions.md#late-joiners.

## P4: Verify

- Run `mvn test` on JDK 17, the pom's target. On JDK 25 Mockito 5.11's inline mocks cannot instrument the classes and most of the suite fails.
- Regression suite: `scenario/` runs the real coordinator, schedule, selection, strategies and in-memory SQLite on a virtual clock (`support/FakeScheduler`); `SafeHopInvariantTest` checks the safe-landing invariants on random terrain. Per-feature unit tests live next to each package.
- Manual test on a dev server with an alt and low playtime: join -> countdown -> hops -> the timer re-teleports -> touching something shows an on-interrupt line and teleports at once -> the dream ends and the player is back (shorten the waves or `max-visits` for testing). Then: quit mid-dream and rejoin (it resumes without a teleport), bounce on a bed to enter and again to leave, `/dream start <name>` on a second player, and join with that player to see them meet.
