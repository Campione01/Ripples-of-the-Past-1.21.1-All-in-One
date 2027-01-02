# RotP - Diego's The World (`rotp_theworld`): source and license

## Public release

- Module: `rotp-diegos-the-world`, mod id `rotp_theworld`, version `1.2.1-mc1.21.1-phase17`.
- Original 1.16.5 add-on: `RotP-The-World-Alternative-Universe-1.2.1.jar` (RotP THE WORLD, mod id `rotp_theworld`), by Solkree, August_dr feat.Pr1tcha, StandoByte; declared license: GNU GPL v3.0; SHA-256 `17D2C9DDE44928BEA726FBCD883731C74C336D2BD899DC6DF52D114160719B52`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-27 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Diego's The World source and license

This NeoForge 1.21.1 migration is derived from the replacement donor:

- File: `RotP-The-World-Alternative-Universe-1.2.1.jar`
- Size: `1244424` bytes
- SHA-256: `17D2C9DDE44928BEA726FBCD883731C74C336D2BD899DC6DF52D114160719B52`
- Manifest implementation version: `1.2.1`
- Mod id: `rotp_theworld`
- Authors: `Solkree, August_dr feat.Pr1tcha, StandoByte`
- License declaration: `GNU GPL v3.0`

CFR 0.152 reconstructed 30 top-level Java source files from the donor's
33 class entries. The closure inventory maps every donor source owner to a
current implementation, a current ROTP core facility, or a current resource
surface. No donor Java source owner is deferred or dead.

Of the 43 donor OGG files, 42 retain their original bytes and
`the_world_muda_muda_muda_4.ogg` is downmixed to mono. All 39 donor PNG
files retain their original bytes. The current skin loader requires
`skin_a`, `skin_b`, and `skin_c`. The donor has no packaged logo despite its
legacy metadata reference, so the current metadata intentionally has no logo.

The default skin's body is our own since R775, and so are its texture and its Stand
icon. It is built after ROTP's The World and The World Over Heaven on the core's
Stand skeleton: the limb blocks and the helmet's mesh, here with its rear corners
spread, are those of the core's The World. Its geometry hash is
`28871A67DA6CE9CEF467E5F1873375A5B590042DBFE050C64397D2FDEB05F18A`.
The sbraddon team's Stand was a reference for the proportions and the way of
painting; no file of theirs is part of this add-on. Thanks to the team.

The three colour skins keep the donor's own `THEWORLDModel` on that skeleton
(`migration/diego_donor_rig.py`, from `migration/donor-model-theworld.json`), one
copy each, because their textures are drawn for it: only the trunk and the two boxes
across the waist are cut at the core's bend plane. Its geometry hash is
`B686F9DA4350FD0F2781DCFEBB48A3BBB9F87147588E4E2210023EA78AC17222`.

The idle, the three summons, the heavy, the knockback and the time stop are the
donor's own poses (`migration/diego_donor_poses.py`, THEWORLDModel's numbers); the
other clips are retained from the existing 1.21.1 conversion and are the core
The World's poses. The animation hash is
`E217F5D45046A7BEAFA838981D7374F7CC77A7FF8A94670C2C29C8541EC381DB`.
The idle clip carries the donor renderer's idle sway on `stand_pos` with the
core's `idleSway = legacy` mark, in place of the conversion's body bob.
Time-stop shaders and sound substitutions remain skin-scoped and use the
current ROTP pipeline; the module does not hook Iris or Super Resolution.

The donor's knife barrage, time-stop punch, barbed-wire trap, bleeding effect,
time-stop lifecycle voices, overlap immobilization, vehicle continuity, and
client barrage-voice filtering are represented through current NeoForge and
ROTP APIs. The donor's obsolete custom knife entity surface is replaced by the
current core `KnifeEntity`.

The donor references audio that it does not contain for `the_world_muda` and
the OST family. The punch uses the donor’s audible `diego_muda`. The unused
`the_world_muda` registration is omitted. The OST slots stay explicitly silent.

The migrated source code is distributed under GNU GPL v3.0. Reused assets
remain subject to the donor package's GPL v3.0 declaration and applicable
third-party rights.

<!-- R773 grab-series icons -->
### Grab-series icons

The release icon
`assets/rotp_theworld/stand_skins/the_world/assets/rotp_theworld/textures/ability/stand_grab_release.png`
is pixel art drawn for this port on the skin's own grab icon (`grab.png`): the same sleeve, pulled
back, ends in an open hand in the grab hand's own colours, and the zombie drops below it under three
fall lines; the zombie is the one of the grab icon, which comes from the grab icon of the GPLv3 RotP
Echoes add-on by Day_GeE; the parts of it that the gripping hand hides there (its collar and hanging
arm) are taken from the release icon of the same add-on. It replaces an earlier release icon made
for this port that was not pixel art.
