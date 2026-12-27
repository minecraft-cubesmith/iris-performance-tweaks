# iris-performance-tweaks: Shadow Pause

A small Fabric mod that makes the shadows of shader packs in [Iris](https://modrinth.com/mod/iris) cheaper to draw.

Iris draws the whole shadow map again in every frame, although the shadows of the terrain hardly change. This mod

- **keeps the shadows of the terrain** until a block, the sun or the view has changed enough to be noticed,
- **draws the player and close entities on top in every frame**, so their shadows move smoothly,
- **leaves out shadows that cannot be seen**.

A shader pack cannot do this itself, because Iris decides what goes into the shadow map. The mod works with shader
packs in general.
[DH-cache-tweaks](https://github.com/minecraft-cubesmith/DH-cache-tweaks) does something similar for distant terrain, and
both work together. The mod is experimental and depends on internal parts of Iris.

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/installer/), Iris and
   [Sodium](https://modrinth.com/mod/sodium).
2. Find your versions in the table below, and download the JAR file of that release.
3. Put it into the `mods` folder of your Minecraft folder.
4. The settings are in the game under **Video Settings → Shadow Pause**.

## Which release to use

<!-- compatibility:begin (written by compat/run.py) -->
| Minecraft | Iris | Release to use | Checked with |
|---|---|---|---|
| **26.4.X** | **1.12.5** | [1.1.1](https://github.com/minecraft-cubesmith/iris-performance-tweaks/releases/tag/1.1.1) | Sodium 0.9.4, Fabric Loader 0.20.1 |
| **26.4** | **1.12.4** | [1.1.1](https://github.com/minecraft-cubesmith/iris-performance-tweaks/releases/tag/1.1.1) | Sodium 0.9.4, Fabric Loader 0.20.1 |

Last automatic check: 2026-12-27.
<!-- compatibility:end -->

`26.4.X` stands for every release that begins with 26.4 and exists at the time of the check. The check
starts the real Fabric Loader with the listed mods, applies all mixins, and looks up everything the mod uses. It does not
draw anything, so it cannot find wrong images. Minecraft 26.4.1 was also played with Iris 1.12.5, Distant Horizons 3.5.0
and Vulkan on an NVIDIA card.

On the first day of each month, [a workflow](../../actions/workflows/compatibility.yml) looks for new versions of
Minecraft and Iris. If the latest release passes with them, the workflow adds them to this table. If it does not,
the workflow fails, and a new release is needed. For that there is a
[prompt for a language model](prompt%20for%20compatibility%20update.md).

## Version numbers

A version has the form `A.B.C`, for example 1.1.1.

| Number | Increases when |
|---|---|
| **A** | the mod does something new or different |
| **B** | the code had to be adapted to a change in Iris, Distant Horizons or Vanilla Plus |
| **C** | it was only built again for new versions of them, without changes to the code, or a bug was fixed |

Numbers to the right of an increased one start again at 0. Versions 0.x are the development history from before the
first release.

## Use of AI

An AI assistant (a large language model) was used to develop this project.

- **Used for:** writing most of the code, tests, tools and documentation, studying the source code of the projects it
  works with, and analysing logs and measurements.
- **Not used for:** deciding what to optimise and how much image quality to give up for it, playing and judging the
  result in Minecraft, choosing the default settings, and deciding what to publish. A person did that.
- **Not included:** the mod contains no AI, no generated images or textures, and sends no data anywhere.

## What happens in a frame

- **The player and entities within 32 blocks** are drawn once in every frame.
- **Terrain, block entities, water and distant entities** are drawn again when one of these is true:
  - A chunk section was rebuilt, for example after a block change, or a distant entity went
    to another block. The wait is `time at chunk 0 x multiplier ^ distance in chunks`: 0.1
    seconds in the chunk of the player, 0.9 two chunks away, 8.1 four chunks away, and never more than 10.
  - The sun has moved the shadow of a tree of 8 blocks by a pixel of a block texture. A low
    sun casts longer shadows, so this takes over a second at noon and 0.33 seconds near sunset.
  - The camera moved more than 10 blocks, or looks at a place that was left out.
  - Nothing has happened for 10 seconds.
  - The shader pack or the shadow distance changed.
- **Shadows that cannot be seen** are not drawn. The mod uses the check of Iris, with a
  margin of 25 degrees so that turning a little needs no new map.

The saved map stays exact while the camera moves, because its matrix moves along.

## Settings

Video settings, "Shadow Pause". They are stored in `config/shadow-pause.properties`, and
changes of that file apply within a second.

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Off means that Iris works as usual |
| `seconds_at_chunk_0` | `0.10` | Wait for a change in the chunk of the player, 0 to 2 |
| `multiplier_per_chunk` | `3.00` | Each chunk of distance multiplies the wait by this, 1 to 3 |
| `longest_wait_seconds` | `10` | No wait is longer than this, 1 to 60 |
| `sun_pixels` | `1` | How far the sun may move a shadow in one step, 1 to 16 |
| `view_margin_degrees` | `25` | More means fewer but slower updates, 0 to 60 |
| `blocks` | `10` | Movement until the next update, 0 to 16 |
| `translucent_shadows` | `true` | Off removes shadows of water and glass |
| `entity_blocks` | `32` | Distance up to which entities are drawn in every frame, 8 to 128. 128 means all. |
| `draw_entities_twice` | `false` | For packs that lose shadows of entities without it, see below |

## Limits

- Iris has two shadow maps, `shadowtex0` with and `shadowtex1` without translucent blocks.
  Close entities are only drawn into the second one. That is enough for packs that ask it
  whether light is blocked. A pack that only reads the first one needs
  `draw_entities_twice`. Version 0.11.1 and older of vanilla-plus-dh-patcher need it too if
  *Faster Shadows* is on.
- Shadows of distant entities move in steps.

- A shader pack has one shadow map for all distances, and one position of the sun for the
  whole map. So the distance decides how long a change waits, but then all of the terrain is
  drawn, and steps of the sun are the same at all distances.
- A frame that updates the terrain costs more than a normal one.
- Between updates the sun does not move, and neither do shadows of moving leaves, chests
  and other block entities.
- Distant Horizons terrain is not in the saved map if the pack switches its shadows off.
- Packs without a `shadowcomp` pass may show traces of entities in coloured shadows.
- Packs that use voxelization are left alone.

## Cost of a frame without terrain

Close entities are drawn straight into `shadowtex1`, so such a frame copies one shadow map.
With `draw_entities_twice`, or without `translucent_shadows`, it needs two or three copies.

Every 30 seconds the log says how often the terrain was drawn, why, and how much time the
processor needed. It does not measure the graphics card.

## Build

`sh build.sh PATH_TO_joml-1.10.8.jar` needs only a JDK 21 or newer and
[JOML](https://repo1.maven.org/maven2/org/joml/joml/1.10.8/). It runs the tests and writes the mod to `build`. The folder
`stubs` has the few signatures of other projects that the compiler needs. They are not part of the mod.

To check new versions yourself, with a JDK 25:

```sh
python3 compat/run.py check --release 1.1.1 --artifact build/shadow-pause-1.1.1.jar
```

## Licence

[MIT](LICENSE). Not affiliated with Iris, Sodium, Mojang or any shader author.
