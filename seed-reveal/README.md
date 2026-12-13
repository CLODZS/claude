# Seed Reveal (Fabric, Minecraft 26.2)

When a player joins a world, this mod tells them the world's seed in chat:

> This world's seed is **[123456789]**

Click the green seed to copy it to your clipboard.

## Where it works

The mod runs on the **server side**, where the seed is stored.

- **Singleplayer:** works. Singleplayer runs a built-in server.
- **Open to LAN:** works for everyone who joins, as long as the host has the mod.
- **Dedicated server:** install it in the server's `mods` folder and every player gets told.
- **Someone else's server without the mod:** does not work. Minecraft never sends the real seed to clients, only a one-way hash of it, so a client-only mod has no seed to read there.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.2 (loader 0.20.0 or newer).
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) for 26.2 in your `mods` folder.
3. Put `seed-reveal-1.0.0+26.2.jar` in your `mods` folder.

## Build

You need Java 25.

```sh
./gradlew build
```

The jar is written to `build/libs/seed-reveal-1.0.0+26.2.jar`.
