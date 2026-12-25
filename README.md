# Shadow Pause

A small Fabric mod for Minecraft 26.4 with Iris 1.12.4 and Sodium 0.9.4. Iris draws the
whole shadow map in every frame. This mod keeps the terrain part and draws only the
entities on top, until something makes the old terrain shadows wrong.

**Experimental.** The logic has tests, but this version was compiled without the game and
has not been run in it. No frame rates have been measured.

## What happens in a frame

- **The player and entities within 32 blocks** are drawn once in every frame.
- **Terrain, block entities, water and distant entities** are drawn again when one of these is true:
  - The saved map is too old. A shadow 64 chunks away may be 5 seconds old, and closer
    ones less, in proportion. A pack that draws 8 chunks gets a new map every 0.6 seconds.
  - A chunk section in the area was rebuilt, for example after a block change. Next to
    the player this counts at once, farther away after the time for that distance.
  - The camera moved more than 4 blocks, or looks at a place that was left out.
  - The sun jumped, or the shader pack or the shadow distance changed.
- **Shadows that cannot be seen** are not drawn. The mod uses the check of Iris, with a
  margin of 25 degrees so that turning a little needs no new map.

The saved map stays exact while the camera moves, because its matrix moves along.

## Settings

Video settings, "Shadow Pause". They are stored in `config/shadow-pause.properties`, and
changes of that file apply within a second.

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Off means that Iris works as usual |
| `seconds_at_64_chunks` | `5` | Longest wait at 64 chunks, 0 to 60 |
| `view_margin_degrees` | `25` | More means fewer but slower updates, 0 to 60 |
| `blocks` | `4` | Movement until the next update, 0 to 16 |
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

- A shader pack has one shadow map for all distances, so all of the terrain is updated
  together. The largest distance in the map sets the pace.
- A frame that updates the terrain costs more than a normal one.
- Between updates the sun does not move, and neither do shadows of moving leaves, chests
  and other block entities.
- Distant Horizons terrain is not in the saved map if the pack switches its shadows off.
- Packs without a `shadowcomp` pass may show traces of entities in coloured shadows.
- Packs that use voxelization are left alone.

## Build

`sh build.sh PATH_TO_JOML_1.10.8` needs only a JDK. The folder `stubs` has the few
signatures of other projects that the compiler needs. They are not part of the mod.

## Licence

MIT. Not affiliated with Iris, Sodium, Mojang or any shader author.
