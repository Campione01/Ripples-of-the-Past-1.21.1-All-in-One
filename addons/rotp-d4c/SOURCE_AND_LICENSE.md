# RotP D4C - Dirty Deeds Done Dirt Cheap (`rotp_d4c`): source and license

## Public release

- Module: `rotp-d4c`, mod id `rotp_d4c`, version `0.8.65-port.39`.
- Original 1.16.5 add-on: `RotP-d4c-0.8.65-Alpha.jar` (RotP D4C - 恶行易施, mod id `rotp_d4c`), by Core:LL,浪浪,ResSupport:Denis; declared license: LGPL3.0-only; SHA-256 `76F58BF70F15262697992DB25E9A60D5AC4FED690827A0683FCC7E84A770063C`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-26 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: LGPL-3.0-only (see `LICENSE` and `LICENSE-GPL-3.0.txt`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## D4C source and license record

Canonical input:

`../rotp-addons-1.16.5/rotp/RotP-d4c-0.8.65-Alpha.jar`

The path label above is an ASCII description of the sibling legacy workspace.
The build resolves the real sibling path by replacing the current workspace
version suffix, so no copied or alternate donor is accepted.

Canonical identity:

- Bytes: `6101786`
- SHA-256:
  `76F58BF70F15262697992DB25E9A60D5AC4FED690827A0683FCC7E84A770063C`
- ZIP entries: `454`
- Class entries: `218`
- Non-class entries audited: `236`

The legacy metadata declares `LGPL3.0-only` and contains contributor credits.
It also contains a test-build redistribution notice that is not reconciled
with the declared SPDX-style license. This port preserves the declared LGPL
license and records the unresolved notice instead of broadening the asset
grant.

### Resource disposition

Every donor non-class entry has one exhaustive row in
`META-INF/migration/d4c-resource-closure.json`.

- `92` entries remain active at their original path with exact donor bytes.
- `11` entries, nine of the donor's item models of the Saint's Corpse and its two
  golden pictures, are not shipped. Models and pictures made for this port took
  their place (see "Models of the Saint's Corpse").
- `1` entry, the donor's model of the complete corpse, was taken out by the owner
  in R778 with the item itself. It is not to be brought back.
- `67` positional recordings use mono Vorbis. The closure records both the
  donor and runtime sizes and hashes.
- `32` entries remain active at legal modern paths with exact donor bytes.
- `2` relocated resources differ in bytes: the `skin1` texture is the author's
  own 128x128 atlas saved at 256x256, every texel a flat 2x2 block, and the
  Devil's Palm structure carries adapted data.
- `1` invalid uppercase particle path is active at a lowercase legal path with
  exact donor bytes.
- `8` entries are active adaptations required by current data formats.
- `9` model, animation, or loot entries have an active repaired derivative and an
  exact donor snapshot in the owner archive.
- `2` entries have replacements and a matching owner archive snapshot.
- `11` incompatible, superseded, unregistered, or removed entries (the recipe of the
  complete corpse among them) are retained only as exact donor snapshots in the
  owner archive.

The single invalid donor path,
`assets/rotp_d4c/textures/particle/OLDwide_golden_light_pillar.png`, is not
deleted or moved into that archive. Its exact 678 bytes are packaged at the
legal active path
`assets/rotp_d4c/textures/particle/oldwide_golden_light_pillar.png`. Donor
class and JSON scans prove the backup name was unregistered and unreferenced;
the separately registered `wide_golden_light_pillar` particle continues to
use its distinct 2105-byte texture.

The source-only owner archive contains `43` entries and `3918070` donor bytes under
`assets/rotp_d4c/legacy_archive/source/`. Some archived source rows also have
active exact or adapted targets; production Java never loads the archive
paths.

### Behavior disposition

The six donor mixins and the historical disabled/deleted/placeholder material
are audited separately in
`META-INF/migration/legacy-mixin-disposition.json` and
`META-INF/migration/historical-restoration-audit.json`. Both manifests are
regenerated from the hash-pinned donor JAR and packaged byte-for-byte in the
runtime and sources artifacts.

The module-owned core v3 veto restores Love Train protection for `CLEAR`,
`EXTRACT`, `FULL_RESET`, `INSERT`, and `REPLACE` transitions. Its contextual
transition and mutation preflights close the donor direct-give and replacement
branches, while contextual extraction also replaces the donor Whitesnake
memory-disc mixin after target normalization. Love Train Light Wall restores
the donor five-tick, 40-block yaw-axis water/lava clearing behavior.

The donor D4C Stand builder explicitly declares random weight `1.0`. The
current builder now preserves it with `.randomWeight(1.0D)` instead of
inheriting the newer core default of `2.0`. Its additive Stand Arrow tag remains
active with `replace: false` and exactly `rotp_d4c:d4c`; the generated
historical audit records the prior implicit-default downgrade as repaired.

Inactive retention is limited to evidenced private, unreachable, unregistered,
duplicate, development-only, or inert material. The donor's private client Ctrl+R
key for Devil's Palm placement returns unbound for all corpse part holders.
The U-key X-ray stays retired. Both legacy ability types retain their icons.
`textures/hud/d4c_sandstorm.png` has zero donor text references while the active
overlay uses four particle textures. The Curios `charm` tag has zero values and
no membership effect.

### Active repairs

The current runtime restores the donor Portuguese and Russian translations,
which are retained key-for-key and extended with the port-era keys,
the original gold Curios slot texture, three omitted D4C skin variants, the
default donor animation set, all nine portal resource sets, the low-health
harm layer, the sandstorm overlay, player-profile rendering, the donor corpse
loot pool, Love Train destructive-transition protection, and Light Wall fluid
clearing.

Each skin model keeps its original cube geometry and texture bytes. The model
repair removes embedded authoring materials and animation payloads, then adds
the canonical renderer wrapper bones. The default external animation repair
retains all `20` named animations, maps legacy bone names to current canonical
bones, and removes only seven stale channels that target no bone in the
source-derived active model. Seven clips are added under the current core
ability IDs — six exact aliases of donor clips and the distinct
`heavy_charged` hold — for a `27`-clip active set. The exact original
animation JSON and each original model file remain in the owner archive.

The low-health `d4c_harm` material remains a health-driven second model layer,
not a selectable skin. Its 88-cube model and `25`-clip animation set, the 18
donor clips plus the same seven core-ability-ID clips, are repaired to
the current canonical bone hierarchy, while its texture remains exact donor
bytes. The nine portal blockstates, models, and shared translucent texture are
also active at their exact donor paths. The two donor vanilla loot overrides
are adapted to NeoForge add-table modifiers so vanilla tables are extended
rather than replaced.

Live client/server validation is still `not_run`. Pending checks cover restored
skins and animations, all portal destinations, low-health harm rendering,
profile skin rendering, corpse loot sampling, the Curios slot icon, and client
logs for missing resources.

### Test-build notice of the donor (2026-11-18)

The unreconciled test-build redistribution notice recorded at the top of this file is 「未公开的测试版禁止二次分发、商用或整合至服务器/整合包」:
it forbids redistributing, commercial use and packing into a server or modpack for an unreleased test build. The
owner said on 2026-11-17: 「我拿到的是公開發布版，維持現狀」. The canonical jar (`RotP-d4c-0.8.65-Alpha.jar`, pinned
above) is the owner's copy of the publicly released version, so the test-build notice does not apply to it, and the
declared LGPL license stays as the only grant this module relies on. This is the owner's statement about his own
copy; it is not something this repository checks.

### Love Train breakthrough (R773, our own addition)

Not from the donor: after Steel Ball Run chapter 86 ("Tusk ACT4 forces the dimensional wall open"). D4C still cancels
every hit on a Love Train user and refuses every harmful effect; what an add-on lets through (Spin's perfect Golden
Spin, by its own hooks) is not known here. Where such a hit or harm first meets the user, a short breach of his wall
of light is drawn with D4C's own gold light, portal particles and light sound (D4CLoveTrainBreach).

<!-- R773 grab-series icons -->
### Grab-series icons

The release icon
`assets/rotp_d4c/stand_skins/d4c/assets/rotp_d4c/textures/ability/stand_grab_release.png`,
`assets/rotp_d4c/stand_skins/skin4/assets/rotp_d4c/textures/ability/stand_grab_release.png` is pixel
art drawn for this port on the skin's own grab icon (`grab.png`): the same sleeve, pulled back, ends
in an open hand in the grab hand's own colours, and the zombie drops below it under three fall
lines; the zombie is the one of the grab icon, which comes from the grab icon of the GPLv3 RotP
Echoes add-on by Day_GeE; the parts of it that the gripping hand hides there (its collar and hanging
arm) are taken from the release icon of the same add-on. It replaces an earlier release icon made
for this port that was not pixel art.

<!-- R773 port-made icon redraws -->
### Redrawn port-made icons

The X-ray Toggle icon
`assets/rotp_d4c/stand_skins/d4c/assets/rotp_d4c/textures/ability/saint_corpse_xray.png`,
`assets/rotp_d4c/stand_skins/skin4/assets/rotp_d4c/textures/ability/saint_corpse_xray.png` is pixel
art drawn for this port at the 48 x 48, two-pixel-cell size of the add-on's Saint Corpse icons: a
dried Saint Corpse eye in the gold of `corpse_finder.png` and `corpse_extract.png`, and beside it a
wall of Minecraft's stone bricks with a zombie seen through it as the game's white glowing outline.
It replaces an icon made for this port from the Saint Corpse eyes item model, which read as two
yellow cubes.

### Models of the Saint's Corpse

The models `assets/rotp_d4c/models/item/saint_corpse_*.json` (eleven single parts, built of cubes) and
their 22 pictures of the same names under `assets/rotp_d4c/textures/item/` (one for each, and a grey one
for its replica) were made for this port; spine, arms and legs follow the human body's own proportions.
Colours and material, dried flesh on bone, are those of the flat 16 x 16 pictures this port drew before
them, whose manner followed the sbraddon team's Steel Ball Run add-on; none of its files, shapes, outlines
or colours is used. They replace the donor's models with their golden picture.

### NPC custody of the Saint's Corpse

The sbraddon team (Tilto, dikiytechies, MakutaZeml, Weever, StandoByte and contributors) is credited for the corpse slot and inventory design reference in sbraddon 0.1.2. The NPC custody and reversible overwrite integration uses original code. No sbraddon code, art or audio is bundled by this change.
