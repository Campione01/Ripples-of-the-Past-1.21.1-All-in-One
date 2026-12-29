# RotP Scary Monsters (`scary_monsters`): source and license

## Public release

- Module: `rotp-scary-monsters`, mod id `scary_monsters`, version `1.0.3-port.39`.
- Original 1.16.5 add-on: `RotP-scary-monsters-1.0.3.jar` (Scary Monsters, mod id `scary_monsters`), by jiutoh; declared license: GNU GPL v3.0; SHA-256 `BB98A0201F7346EC392512BA263F78B4A59E2285ACCBCFCD5BF5579B76F50CDB`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-08-22 to 2026-12-28); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Source and license

- Donor: `RotP-scary-monsters-1.0.3.jar`
- Archive: `RotP-scary-monsters-1.0.3.jar`
- Decompiled source: `096_RotP-scary-monsters-1.0.3`
- Bytes: `11575752`
- SHA-256: `BB98A0201F7346EC392512BA263F78B4A59E2285ACCBCFCD5BF5579B76F50CDB`
- Original mod ID/version: `scary_monsters`, `1.0.3`

The port retains all 17 action IDs, dinosaur and morph ownership, three effects,
three items, coffee recipe, sounds, models, animations, and cleanup.
The donor embeds and uses undeclared GeckoLib 3 classes; the port instead uses
the current core resource-model loader and introduces no new prerequisite.

Scary Monsters is `HYBRID_FORM`. Generic Stand O-key control is disabled.
Player morph and controlled-dinosaur movement use dedicated ownership, and
target dinosaurification is an independently reversible state. Donor range
4/4 is retained only as supplementary evidence; canonical distance is unclear.

### Default dinosaur skins

The small, medium and large minions now have original two-texel-per-unit
skins drawn for the existing box UVs. The raptor palette, dorsal markings,
light undersides, amber eyes and dark claws follow this port's species art.
All three meshes, bone names, pivots, animations and player skins are unchanged.

### Steel Ball Run Add-on 0.1.2

Code (GPL v3) credits go to the sbraddon team (Tilto, dikiytechies,
MakutaZeml, Weever, StandoByte and contributors). The head, trunk and tail
groups follow ScaryMonstersHitboxPart. The walking, swimming and flying
minion families inform a new per-part choice for the existing player morph.
The original possession controller and species roster remain in use.

Visuals and audio remain those of this module. This change imports no
sbraddon models, textures, effects, animations, sounds or voices.

### Move icons (R775)

The five move icons `textures/ability/example_stand_{punch,barrage,heavy_punch,finisher_punch,block}.png` and the five
dinosaur icons `textures/ability/{make_dinosaur,choose_dinosaur,dinosaur_orders,dinosaurize_tool,dinosaurize_tool_revert}.png`
were typed pixel by pixel for this port (32x32). The arm is the player's own with the hand of this module's suit, the
dinosaurs follow this module's textures, pig and pickaxe follow Minecraft's; burst, shield, blue arrow, question mark,
flag and green minus follow RotP's icons. No pixel comes from sbraddon. The donor's move icons were the
add-on template's placeholder icons (diamond fists and a shield). The donor bytes stay in `textures/action/`, and
`migration/update-from-donor.ps1` no longer copies them over the drawn icons. The tail-sweep finisher icon is the
donor's own art and is unchanged.
