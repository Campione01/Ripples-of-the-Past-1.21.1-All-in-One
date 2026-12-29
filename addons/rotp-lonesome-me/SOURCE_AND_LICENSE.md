# RotP Oh! Lonesome Me (`rotp_lonesomeme`): source and license

## Public release

- Module: `rotp-lonesome-me`, mod id `rotp_lonesomeme`, version `1.0-port.5`.
- Original 1.16.5 add-on: `RotP-OhLonesomeMe-1.0.jar` (Oh! Lonesome Me (RotP addon), mod id `rotp_lonesomeme`); author not stated in the original release; declared license: GNU GPL v3.0; SHA-256 `728105BC8A45EF02718FD0B082B6BC545438E2BA466AAF0710A4C9D04A0BB31F`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-19 to 2026-12-29); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Oh! Lonesome Me source and licence

The donor is `RotP-OhLonesomeMe-1.0.jar` for Forge 1.16.5 (85,509 bytes, SHA-256
`728105BC8A45EF02718FD0B082B6BC545438E2BA466AAF0710A4C9D04A0BB31F`), from the owner's `mods (2).zip`.
Its `META-INF/mods.toml` declares GNU GPL v3.0, leaves `authors` blank and credits StandoByte; the jar has no
separate licence text. This port keeps the blank author field and the StandoByte credit.

This NeoForge 1.21.1 port carries the donor's six actions with their cooldowns, stamina costs and conditions,
its common config (same sections, keys, defaults and ranges), its two entities, two Stand effects, English and
Russian lang values, and its seven PNGs byte for byte. Simplified and Traditional Chinese were added.

### Changes forced by 1.21.1 or made for normal play

- Ability icons moved from `textures/action/` to the core's `textures/ability/`, the power icon to the skin's
  `stand_icon.png`; each 1.16 `action.*` lang key also exists as the core's `rotp_lonesomeme.ability.*` key.
- The rope renderer: 1.16 `RenderType.getLeash()` drew GL quads, 1.21 `leash()` is a triangle strip, so the
  rope uses its own quads render type with the leash shader, no texture, no culling and the lightmap.
- The detached arm's held item is hidden by a client mixin on `PlayerItemInHandLayer` instead of emptying the
  selected inventory slot while drawing; all touched model part states are restored after drawing.
- The arm input packet names the arm it is for (its UUID); input for any other arm is ignored. The arm acts
  only while its rope stays attached, returns when the anchor is lost, and checks spawn protection, world
  border, loaded chunks and game mode before it mines or uses a block.
- Body Travel refuses an occupied or unloaded destination instead of moving into it, and on an abnormal end
  leaves the user at a safe position instead of snapping to the destination; gravity and physics are restored
  exactly once.
- Body Travel follows a slack rope along its curve, where the donor flew straight to the hook; meanwhile the rope is
  drawn where the body still has to go.
- Ownership is kept by UUID (owner pointer `rotp_lonesomeme.active_rope`) instead of an area search on the server.
- Bind stop no longer removes a short IMMOBILIZE it may not own; its own 3-tick refresh runs out.

See `migration/donor-parity.md` for the action table and the other notes in `migration/`.
