# RotP: Light Rod (`guanggun`): source and license

## Public release

- Module: `rotp-guanggun`, mod id `guanggun`, version `1.0.0-port.8`.
- Original 1.16.5 add-on: `guanggun-1.0.0.jar` (RotP: Guanggun (åæ£), mod id `guanggun`), by Ultra Instinct; declared license: GNU GPL v3.0; SHA-256 `731BC473C40BF8F9FC0FEEDEF7CD93C5A701CE7E84F91DF50D687630ABC7C44B`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-08-22 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Source And License

This module is a NeoForge 1.21.1 migration of the GPL-3.0 donor
`guanggun-1.0.0.jar` supplied by the user.

- Donor SHA-256: `731BC473C40BF8F9FC0FEEDEF7CD93C5A701CE7E84F91DF50D687630ABC7C44B`
- Donor archive: `guanggun-1.0.0.jar`
- Decompiled source: `098_guanggun-1.0.0`
- Original author metadata: Ultra Instinct
- License: GNU GPL v3.0

The 1.21.1 implementation preserves the donor's reachable Stand, projectile,
controls, stats, geometry, textures, and localization while translating them
to current ROTP and NeoForge APIs.

The donor drew the Stand with GeckoLib 3 through an animation controller that
never set a clip, and it shipped no animation file, so the Stand never moved in
1.16. The skin's clip file keeps most of that: its punch, heavy punch and guard
clips hold the rest pose, so neither the look nor the core's default humanoid
clips turn its parts. Its idle breathes since R775, as the other Stands' do, over
8 seconds: the whole figure bobs once, and its outline, which the arm bones draw
from the hips to the neck, fills twice; the head rises with the shoulders and
does not turn.

The bow clip is one for both hands and keeps the figure whole: the figure turns
and the head nods with the look, the outline fills while the bow is drawn, and
the figure leans by 5 degrees at the draw and at the shot. For it the head's
pivot moved from the donor's place at the knees, (0, 5, 0), to the neck,
(0, 21, 0.5). The half of the outline that holds the bow swings 60 degrees
forward about the line from the hip to the neck: so it reaches out like an arm
and stays closed.

The clips for the other things a Stand can use (crossbow, throw, reach, trident,
shield, eating and drinking, horn and spyglass) follow the same plan, because the
core's shared ones turn arms and would tear the outline: one half swings and
swells to hold the thing out, and the whole figure leans, steps and nods. Each is
written for both hands. The item point moves so that the grip of the thing lies in
the outline's corner.

The barrage keeps the figure whole too. It jabs and turns as one, the halves of
the outline swell and swing forward in turn, and the core draws the strokes with
the arms of its own barrage clip. The core also turns a barrage's arms by the
look, which would tear the halves off the legs; it does that on the bones
`left_arm_xrot` and `right_arm_xrot` where a model has them, so they stand above
the halves here and no clip keys them.

What the Stand holds lies in the outer corners of the outline, on the bones
`left_item` and `right_item`. The two bones above each are for these clips: the
wrist turns back by plain numbers, which the core mirrors for the other hand, and
the hand aims by the look. None of these bones has geometry.

The skin's scale draws the model 2/3 as wide and 10/9 as high, so a turn by the
look alone would show too steep. The head nods by atan2(0.6 sin, cos) of the look,
0.6 being the width over the height, and points where the Stand looks. The hand
with the bow takes 0.7, because the swollen half stretches it as well.
