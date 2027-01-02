# RotP 新月 (`rotp_cm`): source and license

## Public release

- Module: `rotp-c-moon`, mod id `rotp_cm`, version `1.4.3-port.22`.
- Original 1.16.5 add-on: `RotP-新月-1.4.3.jar` (RotP 新月, mod id `rotp_cm`), by Weever; declared license: GNU GPL v3.0; SHA-256 `2FE56D6E10234C855DE5D9A4ADA939EC656EF6A8C3B26F79010DFFE24ADD9E99`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-27 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## RotP C-Moon source and license

This module migrates Weever's legacy `RotP-新月-1.4.3.jar` addon.
Its metadata declares `GNU GPL v3.0`; this migration packages the code
under `GPL-3.0-only`.

Locked source artifact:

- Physical inventory row: `63`
- Size: `590909` bytes
- SHA-256:
  `2FE56D6E10234C855DE5D9A4ADA939EC656EF6A8C3B26F79010DFFE24ADD9E99`
- Mod ID: `rotp_cm`
- Display name: `RotP 新月`
- Version: `1.4.3`
- Author: `Weever`

The selected decompile is `053_RotP-新月-1.4.3`. Mirrors `055` and
`056` contain the same 24 Java files byte for byte. The selected tree
contains 85025 Java bytes. All 32 physical class entries, 24 top-level
Java units, and 47 resources are disposed in
`migration/full-scope.json`; the exact 79-entry artifact inventory is
in `migration/physical-entry-inventory.json`.

The canonical 256x256 Stand texture is used byte for byte. Bedrock
geometry is deterministically regenerated from the locked 57-cuboid
`CMModel.java`. Its per-face UVs preserve the donor's mixed renderer
state: 37 cuboids attached to humanoid renderers created at 128x128 are
mapped at 2x onto the physical atlas, while 20 later arrow cuboids created
at 256x256 remain at 1x. The existing current-core animation library is
retained only as a clip-name compatibility layer.

The port repairs three legacy implementation defects without changing
the intended feature set: C-Moon's global static barrier state is now
per-Stand synchronized state; the cumulative global inversion-duration
leak is now a per-hit 45-tick barrier bonus; and amplifier zero cannot
divide the inversion tick cadence by zero. The obsolete custom config
packets were unreachable and are replaced by server-owned NeoForge
common config.

The donor-registered `rotp_cm:buy_my_patreon` compatibility ID remains
registered with the current core `TimeStopAbility`. It is intentionally
absent from the moveset and both control schemes, matching the donor
stand's zero-tick time-stop configuration and its lack of a hotbar
entry. No icon, language entry, sound, or other payload was present in
the locked donor artifact, so none is fabricated here.

The donor's internal `rotp_cm:cm_destroy_barrage` ID is also restored as
a hidden compatibility registration. It instantiates the existing
`DestroyAbility`, which only selects the target and delegates all movement,
barrage cadence, damage, sound, reward, and cleanup to the single
`CMoonStandEntity` pursuit loop. It is not added to either control scheme, so
the restored registry identity cannot execute a second attack loop.

For current-core interoperability, the canonical gravity-shift toggle
also owns a loaded-player gravity binding under `rotp_cm:gravity_shift`.
The same C-Moon entity instance performs bind and unbind operations, and
stale-owner, retract, removal, and Stand-replacement paths clear it. This
does not import another addon's registry IDs or action implementation.

No legacy ROTP core code is copied. The module consumes the pinned core
coordinate
`RipplesOfThePast-Unofficial-NeoForge:1.21.1-0.2.2.2-260128-a`,
runtime SHA-256
`43D49425BE55A3558B3C291020A94705B38F6764C9935477B061B4FC242436AA`,
and metadata range `[0.2.2.2]`.

The canonical missing `cm_heavy_punch.ogg` and
`cm_inversion_hit1/2.ogg` are not invented. Heavy impact uses the
current core fallback; the donor never registered an inversion-hit
`SoundEvent`, so its dangling `sounds.json` row is omitted. The canonical
purple custom-particle definitions and textures are active through
addon-owned registrations and the current public core Hamon factories.

### The default skin: 蚂蚱 (HC_Maza)'s 1.21.1 C-Moon

**蚂蚱 (HC_Maza)** is the author of the 1.21.1 model, animations and texture of
the default skin `rotp_cm:cmoon`. He made them on this core's skeleton and sent
them on 2026-12-12 (R775). Thanks to him for all three. They ship as he made
them:

- `geo/cmoon.geo.json`: 25 bones and 112 cubes on a 128x128 UV canvas, byte for
  byte;
- `textures/entity/cmoon.png`: his 512x512 texture, byte for byte;
- `animations/cmoon.animation.json`: all 25 of his clips. Two changes are made
  because this core needs them. Channels for bones that his rig does not have
  are dropped. The heavy punch and the finisher enter their recovery one tick
  after the strike, as every heavy clip of this core does.

The moves play his clips. Heart Inversion plays his `finisher`.

Three groups of moves have no clip of his and play `rotp_cm:cmoon_classic`'s
clips, with their seams moved onto his idle:

- the guard and Gravity Counter (`block`);
- the three gravity moves (`gravity_change`);
- Destroy (`attack1`).

No move of this module plays his `repair_item`, `uncraft`, `block_bullet`,
`bearing_shot`, `grab`, `grab_miss`, `grab_punch`, `grab_barrage`,
`grab_heavy_punch`, `grab_finisher` or `block_toss`. They ship under their own
names.

`migration/player-model-1211/install_player_model_1211.py` installs his three
files, and `player-model-1211.json` records its inputs and outputs.

Everything above about the locked 57-cuboid geometry, the 256x256 texture and
the byte-preserved icons describes the skin `rotp_cm:cmoon_classic`. It stays
selectable in game.

#### From R772.1 to R774: his modified 1.4.3 build

From R772.1 to R774 the default skin used the model of his modified 1.4.3 build,
fitted to this core's skeleton by
`migration/player-model-1.4.3-gravity/install_player_model.py`, whose
`player-model.json` records that install.

That build is `RotP-CMoon-gravity-1.4.3.jar` (SHA-256
`F1E1B86D5E83CCB5DD91A5DD8F0ACE035518A76BDCF52EEFD52BCDF7B487F587`). Its twin
`RotP-cmoon_gravity新月加强版-1.4.3.jar` (SHA-256
`C3D7BD2D0A0EFBA726D1BBAB12CA299F18C3B8319F606C9293EC7D5945C63A18`) carries the
same bytes for everything listed here. These files still come from it, byte for
byte:

- the punch, barrage and destroy icons and the head icon of the default skin;
- `textures/mob_effect/cm_shift.png`, the Gravity Shift effect icon. He redrew
  it with the new head. An effect has one icon, so it also shows under
  `rotp_cm:cmoon_classic`.

The build's gravity-direction system and all of its code are not used. Of its
translations, only the two below are used.

### The Gravity Field: the same player's design

Since R772.1 this module has the Gravity Field of that build, also with thanks
to the player. Taken from the build:

- what the skill does and all its numbers: the 100-block field around the user,
  the nearest wall or ceiling within 50 blocks as the new down, the floor only
  when there is neither, the fall at six times its speed, the 100 ticks of Slow
  Falling when it ends, the 25-tick hold, 200 stamina and the 10 + 5 tick
  cooldown (`CMoonGravityField`, `CMEntity`, `InitStands`,
  `GravityLivingEntityMixin`), written anew in
  `src/main/java/rotp/addons/cmoon/field/GravityField.java`;
- `textures/action/cm_gravity_field.png`, byte for byte, as
  `textures/ability/gravity_field.png` in both skins;
- `action.rotp_cm.cm_gravity_field` and its `.param` in `en_us`, `ru_ru`,
  `uk_ua` and `zh_cn`, under this module's key names.

The build uses Weever's `cm_gravity_shift.ogg`. This port uses a mono mix
of that recording. The turning of gravity itself is this pack's own directional
gravity, not the build's 1.20.1 gravity API.

Licence: his model is a modified work of Weever's GNU GPL v3 addon. He offered
it under GNU GPL v3, as the project owner relayed on 2026-11-05. His 1.21.1
files of 2026-12-12 are used under the same terms.

Until R774 he was credited by no name, at his wish. Since R775 he is credited as
蚂蚱 (HC_Maza). The skin still carries the Stand's own name.

The 1.4.3 build has no licence file or notice of its own. Its metadata declares
`GNU GPL v3.0` and names Weever as author, and that also covers what else is
taken from it above.
