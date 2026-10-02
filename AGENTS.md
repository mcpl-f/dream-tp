# DreamTP engineering rules

## Priority
Readability > cleverness > theoretical purity.
The package tree should explain what the plugin does.

## Architecture
- Organize by domain/component: `dream`, `point`, `teleport`; use `boot`, `config`, `persistence` only for genuine cross-cutting concerns.
- Keep nesting shallow. Add a subpackage only when it groups multiple related classes.
- `DreamTpBootstrap` is the composition root. Use explicit constructor injection.
- `DreamTpRuntime` owns cleanup resources/tasks; it is not a service locator or dependency bag.
- Listeners/commands are adapters: normalize input, delegate, render result.
- Use a strategy only for genuinely replaceable behavior with multiple implementations planned/needed.
- Do not create abstractions just to reduce constructor argument count.
- Avoid generic `Manager`, `Utils`, `Common`, global mutable contexts.

## State
- One owner mutates live per-player Dream state.
- Commit session/visit progress only after successful final arrival.
- Immediate interaction teleport cancels/replaces older pending countdown/teleport work.
- Persistence is durability, not the live synchronization mechanism.

## Threading
- Bukkit world/player mutations stay on the server thread unless the API explicitly documents otherwise.
- Do not put blocking DB/file work in hot event handlers.
- Background work receives UUIDs/immutable values rather than mutable Bukkit world objects.

## Change discipline
- Before adding a class/package, decide which domain owns it.
- Prefer moving/renaming existing code over parallel abstractions.
- Do not silently alter gameplay semantics during refactors.
- Keep diffs scoped to the issue.
- Add focused tests for fragile state/selection/scheduling logic.

## Tests
Applies to all new or changed tests, AI-generated or hand-written. Do not mass-rewrite existing tests; apply it to the test groups you touch.
- A test should be understandable without reading production code first.
- Prefer explicit scenarios/state transitions over clever abstractions.
- At the start of a logical group of related tests, add a small ASCII flow diagram of the behavior under test, for example:
  ```text
  eligible wave
     -> Dream starts
     -> point A arrives
     -> point B arrives
     -> visit limit reached
     -> Dream ends
  ```
- One diagram per group of similar scenarios; do not repeat it before every test method.
- Diagrams describe behavior, not implementation details.
- Avoid helper/test abstraction layers that make the scenario harder to see than the code they replace.

## Verify
- run `mvn test`
- no new dependency cycle between top-level domains
- no orphan tasks/resources
