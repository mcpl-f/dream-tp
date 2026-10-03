# Change Plan

## Structure Note

Reuses the lifecycle split from tg-bridge-boundary-guard (`Plugin` is thin, `Bootstrap` composes and registers, `Runtime` owns shutdown cleanup) since this plugin is the same small size - no `AppContext`/registrar layer like trust-me-bro's, per that project's own plan.md advice to only add that once wiring actually grows. DB access (`LocalDatabase` + `MigrationRunner` + one repository per concern, plain JDBC, Lombok `@RequiredArgsConstructor`) is copied from trust-me-bro as-is.

## Current Structure (scaffolded)

```text
me/fulcanelly/dreamtp/
	DreamTeleportPlugin.java            # Bukkit entrypoint; config + lifecycle
	boot/
		DreamTpBootstrap.java              # composition root: build db/repos/services, register listeners/command/job
		DreamTpRuntime.java                # shutdown: cancels timers/hops via their owners, then closes the db
	config/
		DreamTpConfig.java                 # typed, validated settings records (one per config.yml section)
		ConfigLoader.java                  # the only raw-YAML reader; config.yml -> DreamTpConfig, lang/*.yml -> MessageCatalog
		ConfigValidator.java               # range/consistency checks, errors name the YAML path
		MessageCatalog.java                # player-facing text per locale
	dream/
		DreamCoordinator.java              # next-point flow: end condition -> selection -> teleport, or exit; in-memory live sessions
		model/
			DreamSession.java                 # live per-player dream state (committed = durable after first arrival)
			DreamContext.java                 # player + session, given to end conditions / exit strategies
			OriginalPosition.java             # where to send a player back to
		eligibility/
			PlayerEligibilityStrategy.java    # who gets a dream (interface, picked in bootstrap)
			FirstJoinEligibilityStrategy.java  # first ever join only                   [done, tested]
			PlaytimeEligibilityStrategy.java   # total playtime < max-playtime-hours    [done, tested]
		selection/
			PointSelectionStrategy.java       # picks next point or EXHAUSTED (from point-selection.mode)
			FinitePointSelectionStrategy.java  # not yet visited in this dream (random or registration order), then EXHAUSTED   [done, tested]
			CyclicPointSelectionStrategy.java  # forever: random avoiding the last N visits, or in order, wrapping  [done, tested]
		end/
			DreamEndCondition.java            # reasons to end independent of selection
			PlaytimeEndCondition.java         # end.mode: playtime                          [done, tested]
		exit/
			DreamExitStrategy.java            # where the player goes when the dream ends
			ReturnToOriginExitStrategy.java   # exit.mode: return-origin                    [done, tested]
			StayAtLastPointExitStrategy.java  # exit.mode: stay                             [done, tested]
		SharedDreams.java                  # shared dreams: which sleeper to join / gather at (decision only; the coordinator moves people)
		schedule/
			DreamSchedule.java                # per-player timer -> countdown -> next point; reset / cancel / triggerNow
		presentation/
			CountdownPresenter.java           # renders "N seconds left" as chat or title (+chat)
			DreamMessageService.java          # countdown + random "it was just a dream" line
		listeners/
			PlayerJoinListener.java           # join -> countdown -> start a new dream, or resume a saved one at once   [done]
			PlayerQuitListener.java           # quit -> drop live work, keep durable dream
			DreamInteractionListener.java     # cancel protected interaction, interrupt line, immediate next point
			InteractionPolicy.java            # which interactions trigger (doors/buttons/levers allowed)
		repository/
			DreamSessionRepository.java       # every dream is a row with an id (never deleted); the active one is updated  [done]
			PointVisitRepository.java         # per-player visit event log: counts + recent visits [done]
	point/
		model/ShowcasePoint.java           # admin-registered location
		repository/ShowcasePointRepository.java  # add/remove/list points                  [done]
		commands/DreamPointCommands.java   # /dream add|remove|list via Incendo Cloud                       [done]
	teleport/
		TeleportStrategy.java              # how a player reaches a point (picked from teleport.mode)
		DirectTeleportStrategy.java        # one jump to the exact point                   [done, tested]
		HopTeleportStrategy.java           # N safe random hops around the point, then exact point [done, tested]
		TeleportSequence.java              # cancellable handle; one per player
		TeleportOutcome.java               # ARRIVED / FAILED
		TeleportEffects.java               # particle + sound after a successful teleport
		SafeLocationFinder.java            # conservative safe spot near a point           [done, tested]
	persistence/
		LocalDatabase.java                 # sqlite connection
		MigrationRunner.java               # showcase_points, point_visit_events (legacy point_visits dropped), dream_sessions
```

Everything above compiles (`mvn compile`); selection, end conditions, exit strategies and the coordinator flow have passing unit tests. What's marked a stub or left with an inline `TODO(open question, ...)` is blocked on a decision in [open-questions.md](open-questions.md), not on unclear mechanics.

## Example Teleport Flow

```text
PlayerJoinEvent
	-> not eligible (already played >= max-playtime-hours): do nothing
	-> eligible (or has a saved dream from an earlier quit): countdown, then DreamCoordinator.beginOrContinue
			-> saved dream: resume it, no teleport, the regular timer starts (original position kept); else new dream capturing the current location
			-> a new dream is persisted only once its first teleport arrives (failed first teleport: nothing left behind)
			-> an end condition (playtime, if configured) matched -> exit strategy; else PointSelectionStrategy picks a point
			   (EXHAUSTED -> exit strategy: the natural finite completion)
			-> TeleportStrategy (direct, or hop = N safe random spots around it) ends at the exact point
				 -> visit + lastPoint are committed only after that final arrival

Successful arrival
	-> DreamSchedule.reset: next-point-interval-seconds -> countdown-seconds -> next-point flow (may end the dream)

Quit: timers, countdowns and pending hops are cancelled; the durable dream and visits stay.
Rejoin: fresh live state from the saved dream; an old partial countdown/hop is never resumed.

Protected interaction (break/place/container/interact) while session active
	-> DreamInteractionListener cancels it, shows a random on-interrupt line
	-> coordinator.interrupt: cancels the timer/countdown, next tick runs the next-point flow (no countdown)
	-> several events from one action collapse into one transition
```

## P3: Polish

- Narrow `DreamInteractionListener`'s container detection from "any `InventoryHolder` block" to an explicit list.
- Decide open-questions.md#late-joiners (should eligible players with no session, e.g. after a reload, be bootstrapped?).

## P4: Verify

- Regression suite (issue #11): `scenario/` runs the real coordinator, schedule, selection, strategies and in-memory SQLite on a virtual clock (`support/FakeScheduler`); `SafeHopInvariantTest` checks the safe-landing invariants on random terrain. Per-feature unit tests live next to each package.
- Manual test on a dev server: join under an alt with low playtime, confirm countdown -> hops -> timer/countdown re-teleport -> punishment message + immediate teleport -> eventual return once `max-playtime-hours` is exceeded (temporarily set low for testing).
