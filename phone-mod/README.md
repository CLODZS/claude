# Pocket Phone

A client-side phone for **Minecraft 26.2 (Fabric)**. It works in singleplayer and on any server, because the server never sees it.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.18 or newer for Minecraft 26.2.
2. Put **Fabric API** and `pocket-phone-26.2.jar` in your `mods` folder.

Shorts also needs Chrome, Edge or Brave installed on your computer.

## Keys

When you join a world, the phone checks its keys against every other key in use, including Litematica's and other MaLiLib mods', and moves its own if they clash. It never changes other keys, and it leaves a key alone once you have picked it yourself. To check again, tap the keys in the phone's Settings.

Change them in Options, Controls, Key Binds, Pocket Phone.

| Key | What it does |
|---|---|
| Z | Open / close the phone |
| J | Hold the phone in your hand while you keep playing |
| U | New quick note |
| Scroll wheel | Next / previous Short while the phone is in your hand (hold Left Alt to scroll the hotbar instead; Litematica's own wheel actions still work) |
| Up / Down arrow | Previous / next Short while the phone is in your hand |
| Right arrow | Play / pause the Short while the phone is in your hand |
| not set | Open Shorts, Rail Rush or Camera directly |

With the phone open: drag the top of it to move it anywhere (it stays there when you hold it too), click the bar at the bottom to go home, right-click to go back, Esc to put it away.

## Apps

Rail Rush (three-lane runner), Flappy Bee, 2048, Snake, Connect 4 (vs the phone or a friend beside you), Notes, Shorts, Camera (with selfies), Photos, Clock with timer and stopwatch, Calculator (also shows stacks), Settings.

Notes, scores and photos are saved in `config/pocketphone`.

## How Shorts works

The mod starts your own browser invisibly with a separate profile and streams its picture onto the phone. It closes with the game, or three minutes after you stop watching.

## Build and test

Needs Java 25.

- `./gradlew build` makes the jar in `build/libs`
- `./gradlew snapshots` draws every app to `build/snapshots`
- `./gradlew runClientGameTest` plays through the phone in a real client

The font is Inter, under the SIL Open Font License (`assets/pocketphone/inter/ofl.txt`).
