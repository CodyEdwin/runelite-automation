# FPS Mode

Black Ops-style endless zombie survival played inside RuneLite's live world. The plugin opens a
first-person camera on the real scene, spawns client-side zombies around you, and runs a
round-based survival loop with shops, perks, power-ups, bosses and a full viewmodel.

## Controls

| Input | Action |
| --- | --- |
| `WASD` | Move |
| `Shift` | Run |
| `Space` | Jump / jetpack (hold while airborne) |
| Left mouse | Fire |
| Right mouse (hold) | Aim down sights (centered sights, tighter spread, less kick) |
| `R` | Reload |
| `E` | Buy / interact |
| `1`–`7` or mouse wheel | Switch weapon |
| Backtick (`` ` ``) | Pause / save / resume |
| `M` | Menu |
| Backtick while paused | Resume |

## Features

- First-person camera, wall/obstacle collision, jump/jetpack and a mobile mouse-lock fallback.
- Real CC0 weapon viewmodels loaded from bundled OBJ/MTL resources.
- ADS with a smooth centered sight picture; the rear stock is culled while aiming.
- Automatic Ray Gun with a forward green plasma muzzle cone/flash, tracer and impact shockwave.
- Visible first-person arms/hands (currently toggled off while the grip pose is polished).
- BO1-style rounds, health curve, spawn pacing, 24 concurrent zombie cap and per-hit points.
- BO1-style power-ups: one on the map, 4% drop chance, 30 s lifetime, Nuke/Carpenter scoring,
  and a colour-tinted pickup flash + banner + world ring.
- Shops, Pack-a-Punch, perks, bosses every 5/6/7 rounds, drops, headshots, blood, bullet holes.
- Pause/detach/rebase, so the real character can move while a saved game is paused.

## Architecture

| File | Responsibility |
| --- | --- |
| `ShooterGame.java` | Mutable game session: rounds, enemies, shooting, shops, effects, HUD, world drawing. |
| `WaveRules.java` | BO1 solo zombie counts, health curve and spawn delay. |
| `PowerupRules.java` | BO1 drop chance, lifetime and score constants. |
| `ZombieFlow.java` | Reachable-tile BFS flow field, wall-safe navigation, spawn selection and LOS checks. |
| `Gun.java` | Immutable per-weapon stats, model and view alignment. |
| `GunView.java` | Sight/grip/fore-end alignment points in view space. |
| `GunMesh.java` | Flat-shaded polygon mesh used by the software viewmodel renderer. |
| `GunModels.java` | CC0 OBJ/MTL loader, model scaling, arms, Ray Gun and LMG extras. |
| `ViewModelRenderer.java` | Sorted viewmodel rendering, ADS pose, muzzle flash and Ray Gun plasma blast. |
| `FpsModePlugin.java` | Lifecycle, camera hook, input, pause/resume, overlay registration. |
| `FpsCallbacks.java` | `DrawCallbacks` wrapper that swaps the scene camera to the FPS eye. |
| `GameMenu.java` | Start/settings/death menu. |

## Party co-op / multiplayer

Multiplayer uses RuneLite's built-in Party service, so there is no extra server to host.

- Open **PARTY LOBBY** from the main menu. The lobby shows connected status, the lobby world,
  host, members and ready states, and has join/leave/ready/start buttons.
- Click **JOIN LOBBY**; no passphrase is needed. The plugin uses a shared RuneLite party code
  derived from the current world, so everyone using FPS Mode on that world joins the same lobby.
  (A private RuneLite party joined from the Party panel is still respected and shown as
  `PRIVATE PARTY`.)
- The lowest party member id at game start becomes the host.
- The host's selected game mode and rules (Casual/Normal/Hardcore/Sandbox, boss frequency,
  starting points, zombie cap, blood and holes) are sent with START CO-OP and applied to every
  joining player before their game begins.
- The host simulates rounds, zombies, power-ups and damage; clients send hits and pickups and
  render the host's snapshots.
- The host presses **START CO-OP** once; every player sitting in the lobby starts together.
- Party members should be on the same world and near each other; the host's zombie coordinates
  are real world coordinates.
- Shops, weapons, points and health remain local per player. Power-ups and shared zombie/round
  state come from the host.
- Each online party member gets a visible human avatar at their live FPS position with a name tag,
  a held weapon model, and remote gunfire: muzzle flash, tracer line to the impact point, and the
  weapon's firing sound. The parked real RuneScape player models are hidden while FPS mode is active.
- In Sandbox mode, damage is ignored and health/ammo are kept full so multiplayer testing cannot die.
- Host migration mid-game is not implemented yet; if the host leaves, restart the session.

The `Party co-op` config item turns this off for solo play.

## Auto-configure Windows / Android

On startup the plugin detects the device and applies a sensible baseline:

- **Android:** 18 concurrent zombies, sensitivity 45, mouse lock on.
- **Windows:** 24 concurrent zombies, sensitivity 35, mouse lock on.
- The menu shows `AUTO: ANDROID`, `AUTO: WINDOWS` or `AUTO: DESKTOP`.
- Turn `Auto-configure device` off in the plugin config to keep manual settings.

## BO1 mechanics used

- Solo counts: `6, 8, 13, 18, 24, 27, 28, 28, 29` for rounds 1–9, then
  `24 + floor(0.09 * round²)`.
- At most 24 zombies alive at once. Reserve zombies spawn as existing ones die.
- Spawn delay: 2.0 s on round 1, ×0.95 each round, floor 0.08 s.
- Zombie health: `150 + 100 * (round - 1)` for rounds 1–9, then `950 * 1.1^(round-9)`.
- 10 points per connecting bullet (20 with Double Points), 60/50 per kill, headshot bonus.
- Power-up drop chance 4%, one on the map, 30 s lifetime. Nuke gives 400, Carpenter gives 200.

Bosses and Pack-a-Punch drops are custom additions and are not part of the BO1 rules above.

## Build

```bash
JAVA_HOME=/opt/temurin-17 PATH=/opt/temurin-17/bin:$PATH \
  ./gradlew --no-daemon :fpsmode:jar
```

The jar is written to `fpsmode/build/libs/fpsmode.jar`. The module compiles against the local
RuneLite client/API sources. Tests are skipped for plugin release builds.

## Assets

Bundled models are CC0/public domain. See
`src/main/resources/net/runelite/fpsmode/models/CREDITS.txt` and the original OpenGameArt pages:

- **Flat Guns West** — pistol, SMG, shotgun, assault rifle, battle rifle and sniper rifle.
- **Low Poly FPS Rifle and Hands** (Robin Lamb) — hands/forearms, currently hidden behind the
  `SHOW_ARMS` toggle in `GunModels`.

## Development notes

- `GunModels.SHOW_ARMS` is intentionally `false` until the procedural hand pose is polished. The
  code and models are still built; flip it on to work on them.
- `ViewModelRenderer.RAY_BLAST_TIME` controls the Ray Gun flash duration.
- `WaveRules` and `PowerupRules` are the first places to tune round/power-up balance.
- `ZombieFlow` rebuilds a BFS field a few times per second. If a scene has no reachable tile at
  the requested spawn distance it uses the farthest reachable tile instead of spawning on the
  player.
- The software renderer sorts faces back-to-front; `GunMesh.Face#depthBias` lets small decals
  (Ray Gun gauge) draw over the receiver reliably.
