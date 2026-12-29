# RotP Mandom (`rotp_mandom`): source and license

## Public release

- Module: `rotp-mandom`, mod id `rotp_mandom`, version `1.1.2-port.18`.
- Original 1.16.5 add-on: `RotP-Mandom-1.1.2.jar` (RotP-Mandom, mod id `rotp_mandom`), by Weever; declared license: GNU GPL v3.0; SHA-256 `79B77F092C703BC4907F671DC6F18B2764A9B512E52D9687E07CFB850DC92BD4`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-26 to 2026-12-29); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## RotP Mandom source and license

This module is a clean NeoForge 1.21.1 port derived from the canonical
`RotP-Mandom-1.1.2.jar` by Weever.

Canonical artifact:

- File: `[RotP:Mandom addon] RotP-Mandom-1.1.2.jar` (the actual local
  filename contains the original Chinese punctuation)
- Size: `814259` bytes
- SHA-256:
  `79B77F092C703BC4907F671DC6F18B2764A9B512E52D9687E07CFB850DC92BD4`
- Legacy metadata license: `GNU GPL v3.0`
- Legacy author: `Weever`
- Legacy credits: `StandoByte, Makuta Zeml, TheDoGGys`
- Decompiled for semantic audit with CFR `0.152`

The summon and rewind-start clips are mixed to mono. The listener-relative void recording retains stereo.
The migration manifest records each source entry, destination, size, and
digest.

All 17 rewind resources retain their active paths. Byte-identical copies remain under
`assets/rotp_mandom/legacy_archive` solely as provenance evidence. The three
canonical rewind sound events are registered, and all four post chains and
ten skin-aware action icons are available to the runtime implementation.

The generated `MandomAttachmentModel` is a mechanical API translation of
the canonical `MandomLayerModel`: node hierarchy, pivots, rotations, UVs,
cube dimensions, mirror flags, and the subtle idle motion are preserved.
Mandom's own zero-offset controller retains its entity renderer identity,
while the donor user attachment is rendered from the parent living model
root after copying the right-arm pose. The canonical paired arm clock
geometry is consolidated into one custom item renderer with the animated
hand. In the original texture the four hour marks and the hand were darkened,
so that the time can be read; the dial sits on the strap, faces the player from
their own arm in first person and lies on the outer side of the wrist in third
person. The clock's flat icon (`textures/item/ringo_clock_icon.png`) was drawn
for this port after that clock; the original's icon is not shipped.

The base Stand, skins, cosmetic stats, clock item, recipe, and pillager
outpost loot are migrated. The time-rewind action is registered and included
in the default hotbar by
MandomAddon.createStand.
The module-local gate is exposed by `REWIND_EXPOSED` and
`moduleSupportsAtomicRewind()` in
MandomRollbackGate.
The donor's `mandom_ost` constructs seven generated sound events and attaches
them to the Mandom Stand. Those registry semantics are restored without adding
sound definitions or audio payloads absent from the canonical JAR.
TimeRewindAbility.TimeRewindAction.actionPerformStart
calls the module's
MandomRewindService.rewind.
History capture is driven by
MandomEvents.onServerTick,
and RewindEffectPayload.register
registers the client effect message. The core `RollbackTransactions` support
matrix remains unavailable for world-history rollback; that separate result,
reported by `coreSupportsAtomicRewind()`, does not disable Mandom's module-local
path.

The rewind presentation added in this port (the user's view retracing his
path, the afterimages, the backward watch hand, the ground pulse, and the use
of the registered `void` sound) is this module's own code, shader and pixel
art: MandomRewindTrail
sends the trace and the classes under `client/rewind` draw it. The camera
retrace and the block-grid pulse were inspired by the clock skills of the
XianStory mod; that mod carries no license, so it served as a design
reference only and none of its code, shaders or assets were copied. The crown
click is the vanilla lever click, pitched up.

This port is distributed under `GPL-3.0-only`.

### Aevum

The transfer journal and menu staging adapt boundary and inventory logic in
[Aevum](https://github.com/quasar2333/aevum), revision `9143a5fb9127`,
`src/main/java/dev/aevum/Boundary.java` and `PlayerState.java`. The following notice applies
to those portions.

MIT License

Copyright (c) 2026 Aevum contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
