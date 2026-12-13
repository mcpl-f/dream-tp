# DreamTP

**A Minecraft plugin that gives new players a tour of your best builds, disguised as a strange, short dream.**

For Spigot and Paper servers. Made for survival servers where spawn is far away from everything worth seeing.

## The problem

On many servers the spawn is nowhere near the good stuff, often on purpose, to keep griefers away from the builds. A new player joins, sees empty land, decides the server is dead and leaves before finding anything.

Moving the spawn isn't always an option. DreamTP leaves it where it is and changes what newcomers see right after they land.

## What players experience

Shortly after a new player joins, the screen says something is about to happen. Then a puff of smoke, a teleport, and they are standing in front of one of your showcase builds. After a little while it happens again, somewhere else. When the dream is over they wake up where they started and carry on playing.

```
Something is about to happen... (3s)
```

If they try to break, place or open something mid-dream, the world just says:

```
It was just a dream.
```

...and moves them on to the next place.

Curious players can also fall asleep on their own by bouncing on a bed a few times, and wake up the same way. Players who are dreaming at the same time can end up in the same spot, so a quiet server feels a little more alive.

## What it means for you

**You write the tour.** Stand somewhere impressive, run one command, and it becomes a stop. You decide who gets dreams (brand-new players, players with little playtime, or anyone who bounces on a bed), how many places they see and how long they stay at each.

**What it fixes:** the "this server looks dead" first impression, without moving spawn closer to your builds.

**What it changes, worth knowing before you install:**

- Players are moved without being asked. That is the whole idea, but it can feel strange or spooky. The messages are deliberately vague and eerie, and you can rewrite them (English and Russian are included).
- While dreaming, a player can't build, break or open things. Touching anything just moves them on.
- Nothing happens until you have added at least one showcase point.
- DreamTP can't make anyone stay. It makes sure they have seen something worth staying for.

## Setup

Needs a Spigot or Paper server running Java 17 or newer. No other plugins required.

1. Drop the jar into `plugins/` and start the server once.
2. Stand at a build you want to show off and run `/dream add castle` (any short name). Repeat for each place.
3. That's it. Change `config.yml` and the files in `lang/` whenever you like; every option is commented inside.

```
/dream add <name> [description...]   # adds the spot you are standing on, facing the way you look
/dream remove <name>
/dream list
/dream start <player>                # sends an online player into a dream right now
```

These commands are for admins (`dreamtp.command.admin`).

## Status

Young but playable: the whole dream loop works and a few rough edges are still being smoothed out. Developers: [plan.md](plan.md) explains how it is built and [open-questions.md](open-questions.md) lists what is still undecided.
