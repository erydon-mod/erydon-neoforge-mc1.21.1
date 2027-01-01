# ERYDON

**NeoForge 1.21.1 source review**

Use JDK 21, NeoForge 21.1.269 and Forgified Fabric API 0.116.15+2.3.6+1.21.1.
The NeoForge entry point registers content and opens the configuration screen from the Mods list.
The shared renderer and event interfaces use Forgified Fabric API. Connector, Continuity and Fusion are unnecessary.
Use a disposable world for testing. Graphical checks and multiplayer reconnects are outstanding.
Axiom instructions below describe the Fabric reference. There is no matching native Axiom release in this review.


![Animated ERYDON logo](docs/branding/erydon-logo.gif)

ERYDON is a NeoForge mod for Minecraft 1.21.1 focused on detailed architectural
building. It provides decorative stone and marble families, connected textures,
custom slopes and structural pieces, lighting, and classical through modern
design details.

This repository contains the standard ERYDON mod source and the runtime assets
required to build its JAR. It does not contain old Git history, development
worlds, local runtime state, or the separately distributed ERYDON Collection
32x/64x pack ZIPs.

## Changes in 2.1.9

- The [optional frame recorder](docs/frame-recorder.md) now builds separately
  for NeoForge 1.21.1 and reports active resource packs and debug HUD changes.
- Use the compat3 Collection packs with the new Synapheia rule folders and
  [compiled stone surfaces](docs/SURFACE_MESHES.md) introduced in 2.1.8.

## Changes in 2.1.7

- On Sodium 0.6.13, keep edits made while a chunk section is being built or
  sorted. This lets both halves of an arch redraw even when the camera stays still.
- Build slope and coping shapes with fewer intermediate steps. The block
  states, saved properties and ordered collision boxes are unchanged.
- Reuse model identifiers and prepare multipart conditions once per block
  load for supported built-in definitions. Resource pack overrides keep
  their usual loading path.

Inventory and Axiom item views share the same framing for each shape.
Hewn, rusticated and ashlar Gothic arches keep a plain stone profile,
including thin arches. Other finishes and Gothic alcoves retain their carving.

## Adjusting blocks

In Creative, aim at a block and press **J** to see its available settings.
With Oikos installed, **Shift+J** opens the Oikos designer.

- Right-click a window from the side to open it. Right-click a column near
  the top or bottom to cycle its capital or base. A different item in your
  hand works too. Sneak with a building block to place it.
- Use the matching wall light to change its style or the matching pendant
  to resize it. Right-click with an empty hand to switch the light.
- With a Debug Stick, left-click to select a setting and right-click to
  change it. Hold Shift to cycle backwards. Use this to adjust arch width
  or wall pier spacing. Connections and structural parts stay automatic.

## Building a thin arch

Search for **Arch Layer** in Creative. Georgian, Gothic, Modern and Romanesque
arches come in the same stones and finishes as their full-depth counterparts.
For example, try `/give @s erydon:aganite_arch_layer_georgian 32`.

1. Place a piece against a wall or on the edge of a vertical layer. It starts
   one eighth of a block deep.
2. Click a side, top or bottom edge to extend the frame. The arch grows to six
   blocks wide before starting another span. You can mix stones of the same style.
3. Click the exposed front with the same item to thicken that section by one
   eighth. Eight layers give a full-depth arch.

Hold Shift with the matching piece to place a separate layer, slice, post
or arch in the next space. Multiface layers use Shift to thicken all their
faces together. A normal click adds a face.

The original arches remain separate. When copying layer arches, include block
entity data to keep the shape of each section. If an editor copied only the
blocks, use `/recalc arches radius 12` nearby to rebuild the openings.

## Supported platform

- Minecraft `1.21.1`
- NeoForge `21.1.269`
- Forgified Fabric API `0.116.15+2.3.6+1.21.1`
- Java 21
- Family compatibility generation `3` (`compat3`)

ERYDON uses its built-in Synapheia engine for repeat and connected-overlay
textures. Continuity is neither required nor bundled.

Pack authors should put ERYDON rules in `assets/minecraft/synapheia/erydon/`.
Use the matching Collection packs for high-resolution overrides. Older OptiFine
and MCPatcher rule files are ignored by Synapheia. Keep existing texture paths.
See [migrating a pack](docs/synapheia/ARCHITECTURE.md#migrating-a-pack).

## Upgrading a world

Back up the original world and the mods folder before upgrading. Test a copy with
the 1.21.1 versions of every mod that supplied blocks or items. Keep the original
save for 1.20.1. Minecraft upgrades its save format when it writes the copy.

The optional compile targets are NeoForge Sodium 0.6.13 and Iris 1.8.8.
Check the default renderer first, then test those optional mods separately.

## Installation

Install NeoForge and Forgified Fabric API on both sides before adding ERYDON.
Choose a matching compat3 build for each family member. Use the Mods list for settings.

Official Collection resource packs are distributed separately so this source
repository remains a practical size. Use only releases published by ERYDON's
official project pages.

IntelliJ's development client includes REI for testing Creative/recipe searches.
Reload the Gradle project after dependency changes, then restart the client.

## Touring the block showcases

With operator permission, stand just northwest of a clear area and run one
of these commands. The entrances face north.

| Command | Build | Width × height × depth |
| --- | --- | --- |
| `/erydon showcase blocktypes georgian` | A pavilion with a balustraded court, nine labelled features and two coffered ceiling finishes | 29 × 12 × 21 |
| `/erydon showcase blocktypes gothic` | A hall with pointed arches, traceried windows and six labelled features including the Gothic Ornate Surround | 21 × 17 × 25 |

The floor starts one block east and south of your feet at the same height.
Check the coordinates and replacement count in chat. **Confirming clears the
entire box**, including the space between displays. Click the green suggestion
to fill in the command with its two-digit code and send it within five minutes.
Preparing another showcase replaces the pending choice.

For the separate material comparison grid, use `/erydon showcase texture`.

## Recalculating connected blocks

Operators can use `/recalc list` to choose a cluster type. Click a name to fill
in the command, then press Tab to choose an area. If the server has disabled
the shortcut, use `/erydon recalc` with the same options.

| Command | What it selects |
| --- | --- |
| `/recalc columns chunk` | Columns in the current chunk at any height |
| `/recalc windows box ~ ~ ~ ~9 ~5 ~9` | Windows in a 10 × 6 × 10 box starting at your feet |
| `/recalc arches radius 12` | Arches up to 12 blocks away on each axis |
| `/recalc walls here` | Georgian Walls within the server's default radius |

Both box corners count and either can come first. Each side can span up to
twice the server's maximum radius plus one block (65 blocks by default).
Touching one member selects its whole connected cluster, even across a box
or chunk boundary. Manual locks and safety limits still apply.

Omit the area to use the default radius or omit the type to include every
supported cluster. Use `/recalc cancel` to stop a queued or running scan.

## Build prerequisites

- A 64-bit JDK 21
- Python 3.13 or newer
- Internet access for Gradle's declared build dependencies

On Windows PowerShell:

```powershell
python -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
.\gradlew.bat compileJava compileTestJava test
```

On Linux or macOS:

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
./gradlew compileJava compileTestJava test
```

Run `./gradlew -Perydon.frameRecorder=true frameRecorderTest verifyFrameRecorderIsolation`
for the separate recorder. The GPU timing hooks stay pinned to their previously
validated shader versions. The legacy Fabric client launch scripts under `gradle/`
are reference material. Use `runClient` and `runServer` for native runs.

Run the additional read-only model safety suite with the following command.

```text
./gradlew auditErydonModelGeometrySafety
```

See `docs/VALIDATION.md` for the public and internal validation boundary.

## Project status and support

This branch targets NeoForge/Minecraft 1.21.1. Bugs and public source questions
belong in <https://github.com/erydon-mod/erydon-neoforge-mc1.21.1/issues>. Security reports should
follow `SECURITY.md`.

## Licences

ERYDON's current primary licence is Oliver's Minecraft Mods Restricted License
1.0 (`LicenseRef-Oliver-Restricted-1.0`), the same as the other Collection
products. Public source access does not make it open-source; see [LICENSE](LICENSE).

Earlier MIT code and CC BY-SA 4.0 asset grants remain intact for material
already supplied under those terms. See [PRIOR-LICENSING.md](PRIOR-LICENSING.md),
[LICENSE-CODE.md](LICENSE-CODE.md) and [LICENSE-ASSETS.md](LICENSE-ASSETS.md).
Fonts, the Gradle wrapper and explicitly licensed helpers retain their own
terms in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
