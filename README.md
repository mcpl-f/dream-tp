# DreamTP

A Minecraft plugin that asks: *what if new players saw the cool parts of the server before deciding it's dead?*

Spawn is far from every build (that's intentional - it keeps griefers away), unprotected, and looks abandoned. A brand new player joins, sees empty land, and leaves before finding anything. DreamTP hooks a new player right after join and repeatedly, briefly teleports them to admin-registered showcase builds elsewhere on the map - then, eventually, sends them back.

## Why

Moving spawn isn't an option (it wouldn't show scale, and everything's placed far away from it on purpose). So instead of changing where players land, DreamTP changes what they see immediately after landing, for as long as they're new.

## How it feels

```
[join]
Something is about to happen... (3s)
Something is about to happen... (2s)
Something is about to happen... (1s)
*enderman particles, teleport sound*
```

The player is now standing at (or hopping dramatically around) a registered showcase point. Every `schedule.next-point-interval-seconds`, it happens again, to a different point - previously seen points stay in rotation but come up less often. If they try to break/place/open something mid-dream:

```
It was just a dream.
```

...and the interaction is cancelled. Once a player accumulates `eligibility.max-playtime-hours` of total playtime, the dream stops for good.

## Setup

Needs only Spigot/Paper 1.16+. No hard dependency on tg-bridge or tg-bridge-boundary-guard - eligibility is based on Bukkit's own playtime statistic, not link status. (It coexists with boundary-guard rather than needing it: see [open-questions.md](open-questions.md).)

Drop the jar in `plugins/`, start once, then register showcase points in-game:

```
/dream add <key> [description...]   # registers your exact position + facing; key like castle/main (English letters and '/')
/dream remove <key>                 # tab-completes existing keys
/dream list
```

Tweak `config.yml` (timing, hop count/radius, which interactions get punished, point selection, end and exit modes; invalid values stop the plugin at startup with the offending path) and `lang/<locale>.yml` (countdown, "it was just a dream" lines, and the lines said when a dream starts on a bed bounce or ends) to taste.

## Status

This is a fresh scaffold, not a finished plugin - see [plan.md](plan.md) for the build order and [open-questions.md](open-questions.md) for what's deliberately undecided (safe-landing checks, punishment-vs-natural session end, whether this is even a good idea).
