# Seed Reveal (Fabric, Minecraft 26.2)

Tells you the seed of the world you're playing in, with a green button in chat that copies it:

> This world's seed is **[123456789]**

## How it finds the seed

**Singleplayer, LAN, and servers with the mod installed:** the server knows the seed, so
you're told as soon as you join.

**Servers without the mod:** servers never send the real seed, only a SHA-256 hash of
it. So the mod works it out:

1. As chunks load, it looks for **desert pyramids**, **jungle temples** and **swamp huts**
   in the overworld and notes which chunk each one starts in. Each find is announced in
   chat: `Found a desert pyramid (3/6)`.
2. Structure positions are picked by a random generator seeded from the lower 48 bits of
   the world seed. Once **6** structures are found, it searches for the 48-bit values that
   put every structure exactly where it was seen. This runs in the background and takes
   roughly 15 seconds to a couple of minutes, depending on your CPU.
3. It then tries all 65,536 possibilities for the top 16 bits against the hash the server
   sent, which leaves the one real seed.

You only need to get the structures loaded on screen (within render distance); you
don't need to go inside them.

### Commands (client side, multiplayer only)

| Command | What it does |
| --- | --- |
| `/seedcrack` | Shows how many structures were found and where |
| `/seedcrack now` | Starts cracking with 5 structures instead of waiting for 6 |
| `/seedcrack reset` | Forgets every structure found (if one was misread) |

### Limits

- Some servers change how structures are placed (for example Spigot/Paper's per-structure
  seeds in `spigot.yml`); the mod then reports that no seed fits.
- Some servers send a fake seed hash. Then you get the lower 48 bits only: structures will
  match that seed, but biomes won't.
- Desert pyramids are recognised by the blue and orange terracotta floor (either the main
  hall or the basement). If players have dug both out, that pyramid won't be counted.
- Many servers forbid seed cracking in their rules. Check before using it.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.2 (loader 0.20.0 or newer).
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) for 26.2 in your `mods` folder.
3. Put `seed-reveal-1.1.0+26.2.jar` in your `mods` folder.

For the join message on a server you run, install it on the server too.

## Build

You need Java 25.

```sh
./gradlew build
```

The jar is written to `build/libs/`. `./gradlew test` checks the cracker against
Minecraft's own structure-placement and seed-hash code.
