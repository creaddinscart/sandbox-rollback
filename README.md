# Sandbox Rollback

<p align="center">
  <img src="assets/logo.png" alt="Sandbox Rollback banner logo" width="720">
</p>
<p align="center">
  <img src="assets/icon.png" alt="Sandbox Rollback square icon" width="128">
</p>

**Build it. Break it. Rewind it.**

A singleplayer time-rewind mod for Minecraft Java Edition. Save a moment before
you start a build, or jump back to a few seconds before your last death, and get
your blocks, items, entities and world state back without restoring the whole
save.

| | |
| --- | --- |
| **Status** | Version 1.0.0 — built and compiled against all five supported versions |
| **Project** | `sandbox-rollback` |
| **Mod ID** | `sandboxrollback` |
| **Website** | https://shit.team |
| **Minecraft** | 26.4.1, 26.4, 26.3, 26.2, 26.1 |
| **Deliverables** | 2 jars: `sandbox-rollback-fabric-1.0.0.jar` and `sandbox-rollback-forge-1.0.0.jar` |
| **Java** | 25 or newer (required by all 26.x releases) |
| **Side** | Singleplayer / integrated server |
| **Logo** | Original 32x32 pixel-art: `assets/logo.png` (banner), `assets/icon.png` (256px), `assets/icon_64.png` (64px) |

---

## 1. Why this mod exists

In a singleplayer sandbox, most disasters are local and recent: a wrong
placement in a half-finished house, TNT in the wrong tunnel, a creeper taking
the wall you spent an hour on, or a death that cost your inventory. Reloading an
older world copy throws away everything you did since then. Vanilla commands
cannot put the world back the way it was.

Sandbox Rollback keeps a **local time machine** for the world you are playing.
It records changes as they happen, lets you pin named save points, and rewinds
only the window of time you ask for, inside the area you choose.

---

## 2. The two ways to rewind

### 2.1 Named save points (manual)

Pick a moment yourself and give it a name:

```
/rollback save before-roof
```

Build freely. When something goes wrong:

```
/rollback load before-roof
```

Everything inside the rollback scope returns to the exact state it had at that
moment. Each checkpoint is a compressed full snapshot of the scope (blocks,
block entities, player state and world time), so it does not depend on how much
timeline history has since expired. Save points are kept in the world folder,
listed with `/rollback list`, and survive restarting the game. Keep checkpoint
radius at 64 or below; larger scopes are rejected to protect disk and memory.

### 2.2 Timeline rewind (automatic)

The mod continuously journals world changes in a rolling time window (default:
**15 minutes**, configurable from 1 to 120 minutes). No setup needed — it is
recording from the moment you enter the world.

```
/rollback time 45          rewind 45 seconds
/rollback time 2m          rewind 2 minutes
/rollback until 12:34:56   rewind to a clock time on the timeline
```

### 2.3 Death rewind (the one you asked for)

Every death writes a timestamped marker to the timeline. Then:

```
/rollback death 30         rewind to 30 seconds before your last death
/rollback death            rewind using the configured death offset (default: 10s)
```

The **Death Screen** also gets a **Rewind Before Death** button, so you do not
have to type a command after dying. Optional setting `autoRewindOnDeath`
(default `false`) can perform that rewind automatically after a short delay,
with a countdown you can cancel.

Death rewind restores your inventory, health, hunger, XP, position and
rotation along with the world, so dying loses nothing you choose to rewind.

---

## 3. What actually gets restored

| Category | Details |
| --- | --- |
| **Blocks** | Block state, including orientation, waterlogging, redstone state, crop age, stair shape |
| **Block entities** | Full serialized NBT: chests, barrels, shulker boxes, signs, item frames, beacons, furnaces, command blocks |
| **Entities** | Spawns, removals, kills and drops, restored by entity UUID where possible |
| **Player state** | Inventory, offhand, armor, health, hunger, saturation, XP, gamemode, position, rotation, status effects |
| **World state** | Game time and weather (toggleable per rewind) |
| **Fluids & explosions** | Captured as ordinary block changes, so lava, water and TNT craters are rewindable |

Restoration is applied as an ordered reverse diff, not by loading an older save
file. Untouched chunks are never rewritten.

---

## 4. Scope: rewind only what you want

A full-world rewind is rarely what you want. Every rewind has a scope:

| Scope | Meaning |
| --- | --- |
| `radius <n>` | Only blocks, entities and player state within `n` blocks of the anchor (default: **48**, max: 256) |
| `area` | A box selected with two corners via `/rollback area set` |
| `world` | Everything in the currently loaded world |

The **anchor** defaults to where you stand when you run the command. You can
also pin it with `/rollback anchor here` or `/rollback anchor <x> <y> <z>`, so
death rewinds stay centered on the build site rather than on your respawn point.

Player inventory and health are always restored for the local player, regardless
of radius, because a death rewind that leaves you empty-handed is not useful.

---

## 5. Safety net

Rewinding is destructive by design, so every rewind goes through three guards:

1. **Preview** — `/rollback preview <target>` reports how many block changes,
   block entities and entity changes will be applied, plus the time offset,
   without touching the world.
2. **Automatic pre-rewind backup** — before any restore, a compressed snapshot
   of the current state is written to `sandboxrollback/undo/`.
3. **Undo the rewind** — `/rollback undo` rolls the rollback itself back, so a
   bad rewind is recoverable.

Journal files are append-only with a checksum per record. A truncated or
corrupted tail is discarded cleanly instead of crashing the world. Storage is
capped by `maxHistoryMB` (default: 256 MB) and pruned oldest-first.

---

## 6. In-game UI and controls

### Pause menu
**ESC → Sandbox Rollback** opens the main panel with seven direct actions:

```
                    Sandbox Rollback

  [Save Checkpoint]        saves save-HH-MM-SS in the current radius
  [Load Last Checkpoint]   restores the newest checkpoint
  [Rewind 30 Seconds]      rewinds the timeline by 30s
  [Rewind Before Death]    rewinds to 10s before the last death
  [Undo Last Rollback]     restores the automatic pre-rewind snapshot
  [Status]                 prints timeline, checkpoint and scope status
  [Done]
```

### Death screen
The death screen adds a **Rewind Before Death** button that runs
`/rollback death force` using the configured `deathOffsetSeconds`. After the
rewind restores your inventory and health, click **Respawn** to continue.

### Keybind
| Key | Action |
| --- | --- |
| `R` | Open the Sandbox Rollback panel while in game |

Every action is also available with finer control through `/rollback`.

---

## 7. Commands

All commands are available to the singleplayer host. Every mutating command
prints a preview first; append `force` (or confirm in the GUI) to apply.
`load latest` targets the most recent checkpoint.

```
/rollback save <name> [radius]
/rollback list
/rollback delete <name>
/rollback load <name|latest> [force]

/rollback time <duration> [force]
/rollback until <HH:MM:SS> [force]
/rollback death [seconds] [force]

/rollback preview time <duration>
/rollback preview death [seconds]
/rollback undo
/rollback status

/rollback anchor here
/rollback anchor clear
/rollback area <x1> <y1> <z1> <x2> <y2> <z2>
/rollback area clear

/rollback config <key> <value>
/rollback config reload
```

Durations accept `s`, `m`, `h` (e.g. `30s`, `2m`, `1h30m`). Rewinds act within
the current scope, which is set by the last `anchor` or `area` command, or
defaults to a radius around the player. Multi-line responses are printed as
chat lines prefixed with `[Sandbox Rollback]`.

---

## 8. Configuration

`config/sandboxrollback.json` (created on first launch):

```json
{
  "historyMinutes": 15,
  "maxHistoryMB": 256,
  "defaultRadius": 48,
  "deathOffsetSeconds": 10,
  "autoRewindOnDeath": false,
  "autoRewindDelaySeconds": 3,
  "quickRewindSeconds": 30,
  "restoreGameTime": true,
  "restoreWeather": true,
  "preRewindBackup": true,
  "requireConfirmDialog": true,
  "enabledOnDedicatedServers": false
}
```

Everything can be changed with `/rollback config <key> <value>` or by editing
the JSON file and running `/rollback config reload`.

---

## 9. Storage and data format

Files live inside the world save, so deleting the world deletes its timeline:

```
saves/<world>/sandboxrollback/
  journal/
    journal-2026-12-25-14.jrnl  append-only gzipped change records with CRC32
  checkpoints/
    before-roof.srck            compressed full snapshot of the scope
    pins.json                   checkpoint index
  undo/
    2026-12-25-14-32-09-a1b2c3.srck   automatic pre-rewind safety snapshot
```

Each journal record contains: epoch milliseconds, game tick, dimension, change
type, compact serialized NBT payload and a CRC32 checksum. Records are flushed
at least once per second; a truncated or corrupted tail is discarded cleanly.
Checkpoints and undo snapshots are full compressed NBT snapshots of the scope,
so loading a checkpoint never needs to replay the timeline.

---

## 10. Version and loader support

| Minecraft | Fabric | Forge (CurseForge jar) | Java |
| --- | :---: | :---: | :---: |
| 26.4.1 | Yes | Yes | 25+ |
| 26.4 | Yes | Yes | 25+ |
| 26.3 | Yes | Yes | 25+ |
| 26.2 | Yes | Yes | 25+ |
| 26.1 | Yes | Yes | 25+ |

Both loaders exist for all five releases. Fabric and Forge builds for 26.x are
available; note that the Forge loader on some 26.x versions is newer than the
game release itself, so always install the matching loader build first.

### Deliverable structure

Two publishable jars, one per loader:

| File | Loader | Metadata |
| --- | --- | --- |
| `sandbox-rollback-fabric-1.0.0.jar` | Fabric Loader 0.20+ | `fabric.mod.json`, `"minecraft": ">=26.1 <=26.4.1"`, entrypoint `FabricEntry` |
| `sandbox-rollback-forge-1.0.0.jar` | Forge 26.x | `META-INF/mods.toml`, `modLoader="lowcodefml"`, `versionRange="[26.1,26.4.1]"`, `MixinConfigs` manifest entry |

Neither jar requires Fabric API or any third-party library mod. Starting with
26.1, Minecraft ships unobfuscated executables, so the same compiled classes
work directly against official class and method names without a remapping step.
Where a signature differs between drops (command registration and client
screen/input helpers), reflective adapters and `require = 0` mixin injections
select the right path at runtime. The full source tree is compiled against all
five versions during the build.

> **Terminology note:** "CurseForge jar" means the **Forge** build, since
> CurseForge is a distribution platform rather than a loader.

---

## 11. Architecture

```
sandbox-rollback/
  assets/                     logo.png, icon.png, icon_64.png
  tools/make_icon.py          pixel-art logo generator
  src/main/java/team/shit/sandboxrollback/
    RollbackEngine.java       timeline, checkpoints, scope, rewind orchestration
    Journal.java              append-only gzip change log + CRC32 + pruning
    StateBridge.java          version-tolerant NBT/block/entity/player codec
    RollbackCommands.java     /rollback Brigadier command tree
    RollbackConfig.java       config model and validation
    RollbackHooks.java        static bridge called by mixins
    client/                   panel screen, keybind and command helpers
    mixin/                    8 mixins: block, death, tick, commands, client UI
    fabric/FabricEntry.java   Fabric Loader entrypoint
  src/main/resources/
    fabric.mod.json
    META-INF/mods.toml
    sandboxrollback.mixins.json
    assets/sandboxrollback/lang/en_us.json
  build.sh                    verifies 5 versions, builds both jars
```

All logic is loader-neutral Java plus one shared Mixin config. The Fabric jar
adds `fabric.mod.json` and `FabricEntry`; the Forge jar adds `mods.toml` and a
`MixinConfigs` jar manifest entry. That is why the same code ships on both
loaders and across five Minecraft drops.

---

## 12. Limits and honest notes

* **Singleplayer only by default.** The timeline belongs to the integrated
  server. Dedicated-server support is disabled in the default config and is not
  a goal of version 1.0.
* **Unloaded chunks are not recorded.** Changes made by a command or a
  redstone machine in a chunk that is not loaded cannot be observed. Stay near
  the build area while building.
* **World generation is not reverted.** Newly generated terrain outside the
  edited area stays generated; only recorded changes are reversed.
* **External file changes are not tracked.** Modifying the world with an
  external editor while the game is closed is outside the timeline.
* **Storage grows with activity.** Building with flowing fluids or large
  explosions fills the journal faster than ordinary placement. The `maxHistoryMB`
  cap keeps it bounded.
* **Other timeline/rollback mods** that also revert world state can conflict.
  Pick one.

---

## 13. Installation

1. Install Java 25 or newer.
2. Install **Fabric Loader** or **Forge** for your Minecraft version (26.1 – 26.4.1).
3. Place the matching jar in `.minecraft/mods`:
   * Fabric → `sandbox-rollback-fabric-1.0.0.jar`
   * Forge / CurseForge → `sandbox-rollback-forge-1.0.0.jar`
4. Enter a singleplayer world. The timeline starts recording immediately.
5. Press `R` to open the panel, or run `/rollback status`.

No additional library mod is required.

---

## 14. Build and verification

`./build.sh` compiles the entire source tree against the deobfuscated client
jar of each supported version (26.1, 26.2, 26.3, 26.4, 26.4.1) with JDK 25,
then packages the two jars.

Verification performed for this release:

* Five full compile checks, one per Minecraft version — all passed.
* Both jars checked for metadata validity (`fabric.mod.json`, `mods.toml`,
  `sandboxrollback.mixins.json`), all 8 mixin classes present, pixel-art icon
  and language file included, and loader-specific files isolated.

### Practical notes

* The two jars are version-range builds covering 26.1 – 26.4.1. They are
  compiled against official unobfuscated names and use runtime adapters where
  Mojang changed signatures between drops; in-game runtime testing on each
  version is still recommended before publishing.
* If you want a **NeoForge** jar instead of Forge, or ten strictly per-version
  jars instead of two universal jars, that is a separate build configuration.

---

## 15. License

Released under the MIT License — see [LICENSE](LICENSE). The same license is
bundled inside both jars at `META-INF/LICENSE`.

Additional topic-focused documentation lives in [`docs/`](docs/), including
[about-this-mod.md](docs/about-this-mod.md), [commands.md](docs/commands.md)
and [LICENSE.md](docs/LICENSE.md).
