# RotP: Sex Pistols (`rotp_sex_pistols`): source and license

## Public release

- Module: `rotp-sex-pistols`, mod id `rotp_sex_pistols`, version `0.1.13-port.23`.
- Original 1.16.5 add-on: `RotP-Next-Album-0.1.11.jar` (RotP:NextAlbum, mod id `rotp_nextalbum`), by Babelmoth; declared license: GNU GPL v3.0; SHA-256 `749AF3B9F710490534BDA502BCE4A2A734921FF2A1C84CB1007EF892EF2FB19D`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-27 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Source and license

This module is a NeoForge 1.21.1 migration of the Sex Pistols, revolver, bullet,
and Mista hat logical unit from `RotP-Next-Album-0.1.11.jar`.

The canonical legacy artifact identifies Babelmoth as author and StandoByte in
its credits. Its metadata declares GNU General Public License version 3. This
module therefore uses `GPL-3.0-only`.

The migration preserves canonical art, including the revolver model and
texture, and all 28 shipped sound files where
their ownership is within this logical unit. The legacy OST directories are
empty and the registered `sex_pistols_hungry_2` file is absent from the
canonical JAR, so neither can be redistributed. The Java implementation was
adapted to the current Ripples of the Past API and is not a verbatim
decompile.

### Revolver model

The revolver uses the canonical `RotP-Next-Album-0.1.11.jar` geometry and
32x32 texture, byte for byte. A Blockbench remodel shipped from 2026-09-14
until R775 and was retired at a player's request; only its held-direction
and aiming corrections, which live in the item display JSON and
`RevolverRenderer`, remain. The heavy revolver uses the canonical
`RotP-Next-Album-0.1.13.jar` revolver geometry, texture and item model
unchanged.
