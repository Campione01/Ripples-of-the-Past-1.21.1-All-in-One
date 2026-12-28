# RotP November Rain (`rotp_november_rain`): source and license

## Public release

- Module: `rotp-november-rain`, mod id `rotp_november_rain`, version `1.0.7-mc1.21.1`.
- Original 1.16.5 add-on: `November-Rain-1.0.jar` (RotP Stand Addon, mod id `november-rain-addon`), by Ptitboo83,the one who will make the texture; declared license: GNU GPL v3.0; SHA-256 `EE86C1E4922B419AE5640538293CF732A50C8B1DEF1433A42DD4C560A9D1C109`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-26 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Source and license

This module ports the November Rain addon from:

- Source artifact: `[十一月雨]November-Rain-1.0.jar`
- SHA-256: `EE86C1E4922B419AE5640538293CF732A50C8B1DEF1433A42DD4C560A9D1C109`
- Original mod ID: `november-rain-addon`
- Original authors: `Ptitboo83, the one who will make the texture`
- Original metadata license: `GNU GPL v3.0`

The 1.21.1 port normalizes the mod ID to `rotp_november_rain`, migrates the
registration and action lifecycle to NeoForge 21.1, and adapts the original
resource model to the current ROTP stand-skin renderer.

November Rain plays as the 1.16.5 remake below (owner decision 2026-11-04),
which supersedes the 1.0 prototype's single Light Rain action.

The Stand's model, textures and poses come from the 1.16.5 remake of the
same addon, which supersedes the 1.0 prototype geometry (`geometry.unknown`,
six flat placeholder bones) and the stand-in model this port used before:

- Source artifact: `RotP-NovemberRain-Addon-1.0.4.jar` (from a player's 1.16.5 pack)
- SHA-256: `AC94F1CED51500AACC2622EDEB2DF5BEA24A2F7227E170A8517E44F33910DABA`
- Mod ID: `rotp_nr`
- Authors: `Ptitboo83 & Where`
- Metadata license: `GNU GPL v3.0`

`migration/convert-remake-geometry.py` converts the remake's
`assets/rotp_nr/geo/november_rain.geo.json` (bones named after the legacy
`HumanoidStandModel` fields) to the current Stand rig: every cube, pivot, UV
and per-cube rotation is kept, and the rig's helper bones are added at the
pivots of the parts they move. The Stand icon (`textures/power/november_rain.png`)
and the Light Rain icon (`textures/action/light_rain.png`) are the remake's
bytes; the model and its texture were reworked in R775 (below). The clips in
`animations/november_rain.animation.json` restate the remake's
`NovemberRainModel` poses: the summon pose with the head following the look,
and the RAIN_ANIM pose Light Rain holds while it rains, easing back to the idle
pose over the recovery. The remake's idle stood still in that pose; here it
breathes (Model rework, below).

The gameplay is the remake's (`com.ptitboo83.nr`, read from its class files):
its seven actions with their numbers (`light_rain` with the roof check, the
anvil damage and Slowness V; `heavy_rain`; `rain_shield`; `rain_barrier`;
`destroy_item`; `barrage_rain`; `precision_drop`), the `rain_drop` projectile
(its `RainDropModel` cube and `textures/entity/rain_drop.png`), the
`cut_eyelid` effect (colour 7997962, `textures/mob_effect/cut_eyelid.png`) with
its HUD overlay (`textures/effect/cut_eyelid.png` over the right half of the
screen), the summon sound (`sound/november_rain_summon.ogg`, here under
`sounds/` so that it resolves, and downmixed from stereo to one channel, the
average of the two, so that it is heard where the Stand is and fades with
distance), the action icons (`textures/action/*.png`) and
the Stand colour (1856637, `#1C547D`). The remake's LMB and RMB hotbars become
the core's standard controls: Light Rain on the left and Rain Shield on the
right mouse button, the other five actions in the skill bar, no other key bound.
Heavy Rain, Rain Shield and Large Rain Shield hold the RAIN_ANIM pose of the
`light_rain` clip; the other actions keep the idle pose, as their builders did.
Rain drops and Precision Drop break blocks only where the server allows it
(the core's block-breaking game rule and `JojoModUtil.canEntityDestroy`); the
remake did not ask.
Not ported: the remake's unused `rain_drop.geo.json`, `textures/misc/cut_eyelid.png`
and `textures/action/rain_drop.png` (no code reads them), its unused
`igniteTNT` helper and its empty `example_stand_ost` sound list.

### Model rework (R775)

The owner asked for the remake's upper body on new legs (2026-12-13). The
shipped `geo/november_rain.geo.json` keeps the converted head and torso cubes,
lifted 9.5 units with two torso cubes dropped, and adds new segmented front
and rear legs made for this port. `textures/entity/november_rain.png` keeps the
remake's pixels on the head and torso, with the feather blades and the head
brightened to cobalt (owner 2026-12-15), paints the new legs, and clears every
pixel that no cube face maps. The walk, hover and glide clips are regenerated
for the new legs (`migration/november-rain-move-clips.py`), and Light Rain
also lowers the body while the legs spread so that a foot stays planted
(`migration/november-rain-light-rain-sink.py`). The idle breathes as the other
Stands' do, over 8 seconds: the body rises and sinks once on its legs, the
plate with the cone and the feathers leans back twice, and the four feet stay
where they stand (`migration/november-rain-idle-breath.py`, measured on this
model).

### Command icons (R775)

The remake has no icons for Rain at a Spot, Follow and Protect and Follow and
Crush, so `textures/ability/rain_at_spot.png`, `follow_rain.png` and
`follow_rain_crush.png` are painted for this port at 16x16 in the palette of
the remake's action icons: a cone of rain over a ground marker, a figure under
a curtain of rain, and a figure pinned flat by dense drops. The rain thread
(Light Rain's digging variation) has `textures/ability/rain_thread.png`, painted
the same way: a fine slanted thread chipping and cracking a block. The core's
manual control has `textures/ability/manual_control.png`: as other add-ons show
their Stand icon there, it is the Stand icon redrawn by hand at 16x16 in its own
palette.

### Zone rain (R775)

The rain under the Stand is drawn on the client through vanilla's own weather
pass: the streaks use vanilla's `textures/environment/rain.png`, its particle
shader and vertex format, and start at the model's underside. With a shader
pack that hides its weather pass, the module draws its own rain with shaders
written for this port (`assets/rotp_november_rain/shaders/rainfx/`), structured
after the realistic effects of The World Over Heaven in this project. No shader
pack file or texture is shipped or read: the choice between the two looks reads
only the program texts Iris already holds in memory, and the test fixtures
under `src/gametest/resources/rainfx_fixtures/` are text written for these tests.
