# RotP Soft And Wet (`rotp_sw`): source and license

## Public release

- Module: `rotp-soft-and-wet`, mod id `rotp_sw`, version `1.1.0-port.16`.
- Original 1.16.5 add-on: `RotP-软又湿-1.1.jar` (RotP Soft And Wet, mod id `rotp_sw`), by Top1545, StandoByte; declared license: GNU GPL v3.0; SHA-256 `E77115599B127F5ABE8CE83BF1CBE8265A67B9F9D1246C17DCDDA521808A5610`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-26 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Soft And Wet source and license

- Canonical source: `RotP-软又湿-1.1.jar`
- Canonical inventory row: 75 of the 91-row Stage 0 inventory
- Source SHA-256: `E77115599B127F5ABE8CE83BF1CBE8265A67B9F9D1246C17DCDDA521808A5610`
- Original mod id: `rotp_sw`
- Original authors: Top1545 and StandoByte
- Original license: GNU GPL v3.0

The original 1.21.1 port covered all ten canonical action owners in the
full reachable public-API closure. The R773 gameplay revision keeps the melee
controls and incorporates the charged bomb into shooting mode. The plunder
system, shooting mode, Go Beyond, water shield, encasement, and bubble ladder
are local implementations under GPL-3.0-only.

- Design references: Roundabout (Hydraheads/RoundaboutMod, Roundabout License v1.2) - gameplay designs only, among them where the Stand stands while it shoots; no code or sounds
- Default skin model and texture: adapted from Roundabout (see the section below); the earlier skin is kept as `rotp_sw:soft_and_wet_original`
- Manga reference: JoJolion (Hirohiko Araki), via JoJo Wiki

The existing 1.21.1 stand-skin geometry/animation conversion, core shared
charged-heavy control and corrected world visual context are retained, and so
are the donor's icons and audio for the moves that still exist. Josuke's two
recordings of "Bubbles!" (`josuke_bubble_shoot`, `josuke_bubble_shoot_2`) are the
original authors' too. The donor's bubble projectile, its other sounds and the
icons of removed moves are not included: the bubbles of this port are its own. The source artifact contains three unused
shield and Go Beyond icons.
Their exact PNG payloads are packaged under
`assets/rotp_sw/legacy_archive/source/` as inert donor assets. Both built
artifacts include the locked retention evidence.

### Port-authored HUD art (R775)

`assets/rotp_sw/textures/gui/v1/shooting_meter.png` is not from the donor. It
was drawn for this port from the core's own R775 bar art in antique bronze: the
core's mini bar at the meter's length of 41 pixels, and under it a grey fill
that takes the meter's colour. The classic look still draws the official
port's mini bar.

### Default skin: model adapted from Roundabout

The default skin `rotp_sw:soft_and_wet` uses a model adapted from the Soft & Wet model of Roundabout
(Hydraheads/RoundaboutMod), which is published under the Roundabout License v1.2. Original author: Hydraheads.

- The cuboid geometry and the UV layout were read as data from Roundabout's model class and converted to a Bedrock
  `geo.json` by this module's own script. No Roundabout program code is copied, compiled or shipped.
- The converted cuboids are put on this module's own skeleton (bone names, parents and pivots as before) and modified by us:
  the legs are moved half a unit toward the hip pivots, the four heart plates are moved down 0.6 units, five cuboids that show
  nothing in any texture are left out, and Roundabout's extra barrage arms are not used.
- The texture of the default skin is Roundabout's `manga.png`, redrawn by us at 256 x 256 (twice its resolution) and modified:
  the face slot, the stars and the eyes are redrawn on the finer grid, plate edges carry a one-texel shadow, and the purple rings
  have a lighter top row and a darker bottom row. Model and texture are adapted from Roundabout and modified by us.
- We do not claim ownership of the Roundabout material. If its author asks for anything about how it is distributed, we do it.
- The Roundabout-derived model file stays under the Roundabout License v1.2. It is not relicensed under GPL-3.0-only, which covers
  this module's own code.
