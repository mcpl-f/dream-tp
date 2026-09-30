# Change Plan

## Structure Note

Reuses the lifecycle split from tg-bridge-boundary-guard (`Plugin` is thin, `Bootstrap` composes and registers, `Runtime` owns shutdown cleanup) since this plugin is the same small size - no `AppContext`/registrar layer like trust-me-bro's, per that project's own plan.md advice to only add that once wiring actually grows. DB access (`LocalDatabase` + `MigrationRunner` + one repository per concern, plain JDBC, Lombok `@RequiredArgsConstructor`) is copied from trust-me-bro as-is.

## Current Structure (scaffolded)

```text
me/fulcanelly/dreamtp/
	DreamTeleportPlugin.java            # Bukkit entrypoint; config + lifecycle
	boot/
		DreamTpBootstrap.java              # composition root: build db/repos/services, register listeners/command/job
		DreamTpRuntime.java                # owns shutdown cleanup: periodic task + db connection
	config/
		DreamTpConfig.java                 # typed, validated settings records (one per config.yml section)
		ConfigLoader.java                  # the only raw-YAML reader; config.yml -> DreamTpConfig, lang/*.yml -> MessageCatalog
		ConfigValidator.java               # range/consistency checks, errors name the YAML path
		MessageCatalog.java                # player-facing text per locale
	dream/
		DreamCoordinator.java              # next-point flow: end condition -> selection -> teleport, or exit; in-memory live sessions
		model/
			DreamSession.java                 # live per-player dream state
			DreamContext.java                 # player + session, given to end conditions / exit strategies
			OriginalPosition.java             # where to send a player back to
		eligibility/
			PlayerEligibilityStrategy.java    # who gets a dream (interface, picked in bootstrap)
			FirstJoinEligibilityStrategy.java  # first ever join only                   [done, tested]
			PlaytimeEligibilityStrategy.java   # total playtime < max-playtime-hours    [done, tested]
		selection/
			PointSelectionStrategy.java       # picks next point or EXHAUSTED (from point-selection.mode)
			FiniteRandomPointSelectionStrategy.java  # random unseen only, then EXHAUSTED   [done, tested]
			CyclicRandomPointSelectionStrategy.java  # random forever, no immediate repeat  [done, tested]
		end/
			DreamEndCondition.java            # reasons to end independent of selection
			PlaytimeEndCondition.java         # end.mode: playtime                          [done, tested]
		exit/
			DreamExitStrategy.java            # where the player goes when the dream ends
			ReturnToOriginExitStrategy.java   # exit.mode: return-origin                    [done, tested]
			StayAtLastPointExitStrategy.java  # exit.mode: stay                             [done, tested]
		schedule/
			DreamSchedule.java                # every interval, request the next point for each active dreamer
		presentation/
			CountdownPresenter.java           # once-a-second countdown, then callback
			DreamMessageService.java          # countdown + random "it was just a dream" line
		listeners/
			PlayerJoinListener.java           # join -> countdown -> first teleport         [done]
			DreamInteractionListener.java     # cancel break/place/container/interact mid-dream
		repository/
			DreamSessionRepository.java       # durable active session + return position    [done]
			PointVisitRepository.java         # per-player visit counts                     [done]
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
		MigrationRunner.java               # showcase_points, point_visits, dream_sessions
```

Everything above compiles (`mvn compile`); selection, end conditions, exit strategies and the coordinator flow have passing unit tests. What's marked a stub or left with an inline `TODO(open question, ...)` is blocked on a decision in [open-questions.md](open-questions.md), not on unclear mechanics.

## Example Teleport Flow

```text
PlayerJoinEvent
	-> not eligible (already played >= max-playtime-hours): do nothing
	-> eligible: countdown messages every second, then DreamCoordinator.beginOrContinue
			-> no active session yet: capture current location as OriginalPosition, mark session active
			-> an end condition (playtime, if configured) matched -> exit strategy; else PointSelectionStrategy picks a point
			   (EXHAUSTED -> exit strategy: the natural finite completion)
			-> TeleportStrategy (direct, or hop = N safe random spots around it) ends at the exact point
				 -> visit + lastPoint are committed only after that final arrival

DreamSchedule (every teleport.interval-seconds)
	-> for each online player with an active session:
			 beginOrContinue again (same next-point flow; it may end the dream)

Protected interaction (break/place/container/interact) while session active
	-> DreamInteractionListener cancels it, shows a random on-interrupt line
	-> does NOT yet decide return-vs-continue - see open-questions.md#interrupt-vs-natural-end
```

## P2: Decide the Interrupt Question

- Resolve open-questions.md#interrupt-vs-natural-end: does a punished interaction end the session, immediately re-teleport within the same session, or just cancel-and-message? This decides whether `DreamInteractionListener` calls into `DreamCoordinator` at all.
- Resolve #scope-of-active while here - is "mid-dream" the whole session, or only while standing within some radius of the current point?

## P3: Config Validation + Polish

- Validate `effects.hop-particle` / `effects.hop-sound` against the `Particle`/`Sound` enums at startup (fail fast like boundary-guard's `ConfigValidator`), instead of swallowing `IllegalArgumentException` per-hop as it does now.
- Narrow `DreamInteractionListener`'s container detection from "any `InventoryHolder` block" to an explicit list.
- Decide open-questions.md#late-joiners (does the periodic job also bootstrap eligible players with no session yet, e.g. after a reload).

## P4: Verify

- Unit tests for `DreamCoordinator` (mock repositories) (`SafeLocationFinder` and the teleport strategies are covered).
- Manual test on a dev server: join under an alt with low playtime, confirm countdown -> hops -> periodic re-teleport -> punishment message -> eventual return once `max-playtime-hours` is exceeded (temporarily set low for testing).
