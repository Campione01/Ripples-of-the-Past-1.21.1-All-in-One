# RotP Burning Down the House (`burningdownthehouse`): source and license

## Public release

- Module: `rotp-burning-down-the-house`, mod id `burningdownthehouse`, version `1.0-port.1`.
- Original 1.16.5 add-on: `RotP-BurningDownTheHouse-1.0.jar` (RotP: Burning Down the House, mod id `burningdownthehouse`), by Gocimenya, inkegg; declared license: GNU GPL v3.0; SHA-256 `3D5D8C4C99BD53F6FA7397DC2976082C605DC779818182D9A13E7D9A802046D3`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-19 to 2026-12-05); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Burning Down the House source and licence

The donor is Gocimenya and inkegg's `RotP-BurningDownTheHouse-1.0.jar` for Forge 1.16.5
(164,537 bytes, SHA-256 `3D5D8C4C99BD53F6FA7397DC2976082C605DC779818182D9A13E7D9A802046D3`),
from the owner's `mods (2).zip`. The donor declares GNU GPL v3.0 in
`META-INF/mods.toml` and does not include a separate licence text. Credits: StandoByte (Ripples of the Past).

This NeoForge 1.21.1 port keeps the donor's mod id `burningdownthehouse`, registry ids, lang keys, resource
paths, numbers and art (all 24 PNGs, the procedural box shapes, the crack strip). See
the parity notes and the asset receipt.

### Changes forced by 1.21.1

- Actions are core `Ability` types under the same names (`bdth_open_crack` ...); their icons moved from
  `textures/action/` to `textures/ability/`, and the Stand icon from `textures/power/` to the default skin's
  `textures/stand_icon.png` (the donor file is also kept at its old path). The core reads ability names from
  `burningdownthehouse.ability.<name>`; those keys alias the donor's `action.burningdownthehouse.<name>` strings.
- The two hotbars become the one skill bar (C selects, X uses): Open Crack (Shift: Close Crack), Pocket, Invite.
  Enter Room and Take/Put Down Ghost Object had no default slot in the donor and stay unbound but bindable.
- The player capability is a NeoForge attachment (`ghost_user`, versioned, copied on death); the ghost world
  capability is a `SavedData` of the ghost dimension (`burningdownthehouse_ghost_rooms`, versioned). Each owner's
  active crack id is a separate server-wide `SavedData` kept with the overworld (`burningdownthehouse_ghost_cracks`).
- The dimension JSONs use the 1.21 fields (`min_y`, `height`, tag-form `infiniburn`, monster light fields,
  `structure_overrides`). The blocks' translucent layer moved into their block models (`render_type`).
- The Forge channel became four NeoForge payloads; the client book uses the vanilla book screen with the donor's
  four pages; the pocket is a chest menu of its own type drawn by the vanilla chest screen.

### Fixes made locally (none filed upstream)

- **Computer queries** are answered only inside a server-side computer session: the sender used the ghost
  computer, still holds it in that hand in the same dimension, can touch ghosts, sends at most one query per 4
  ticks and at most 64 characters. Answers are capped at the 11 lines the donor's screen keeps. The donor answered
  any Stand-seeing sender's bare packet.
- **Entering** re-checks at the end of the 16-tick squeeze: same player, same dimension, the exact crack still
  alive, within reach and still its owner's active crack, and the owner's current invitation. The return record is
  written only after the move into the room succeeded. A second request during a squeeze changes nothing.
- **Staying**: a stored return position is no longer permission (the donor's `isGuestOf`); a revoked guest is
  sent back to where he came from.
- **Cracks**: the owner's one active crack is recorded by entity id; an old endpoint that loads back from an
  unloaded chunk removes itself and cannot be used. A new crack that the level refuses leaves the old one.
- **Item custody**: pocket slots admit only ghost items on every click route; Release, placing and tossing take
  the item away only after its ghost object was really added; a stored pocket accepts only single ghost stacks in
  slot range.
- **Restock** waits until the room's entities are loaded, so a due restock never duplicates present objects.
