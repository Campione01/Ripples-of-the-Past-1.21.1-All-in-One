# RotP Boku no Rhythm wo Kiitekure (`rotp_bnrwk`): source and license

## Public release

- Module: `rotp-bnrwk`, mod id `rotp_bnrwk`, version `1.0.0-port.3`.
- Original 1.16.5 add-on: `RotP-BNRWK-1.0.0.jar` (RotP: Boku no Rhythm wo Kiitekure, mod id `rotp_bnrwk`), by Gocimenya, inkegg; declared license: GPL-3.0; SHA-256 `319B351A59B3B6EA0B355E819B4894CA57543C6DA406A925AE323F88846D9AE1`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-19 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Boku no Rhythm wo Kiitekure source and licence

The donor is Gocimenya and inkegg's `RotP-BNRWK-1.0.0.jar` for Forge 1.16.5
(180,316 bytes, SHA-256 `319B351A59B3B6EA0B355E819B4894CA57543C6DA406A925AE323F88846D9AE1`),
from the owner's `mods (2).zip`. Its `META-INF/mods.toml` declares `GPL-3.0`,
manifest version `1`; the JAR has no separate licence text. The port's version
`1.0.0-port.3` follows the donor's file name.

This NeoForge 1.21.1 port carries the donor's Stand, numbers, English and Russian
text, textures, sounds and model geometry. Registry ids (`rotp_bnrwk:bnrwk`,
`rotp_bnrwk:clock_bomb`, the five `bnrwk_*` actions, the nine sounds), the
`BnrwkPins` item record and every donor lang key are unchanged.

### Inventory Item Bomb

The inventory action adapts the sbraddon team's GPL-3.0 code from sbraddon
0.1.2 (F13wrEII), in particular `BNRWKPlaceBombOnInventoryItemAbility` and
`BNRWKPlaceBombOnItemAbility`. Credit goes to Weever (Weever1337),
TiltoZavrium (HK47Bit), MakutaZeml, DikiyTechies, StandoByte and the other
sbraddon contributors.

The action uses the core's inventory controls and unlocks with Item Bomb.
It arms one item in the selected slot of the user's own inventory. The
remaining items stay unarmed, and the original BNRWK pin records drive the
fuse, ownership, detonation and removal. This change reuses the existing
Item Bomb icon and planting sound. It imports no sbraddon visuals or audio.

### Changes forced by 1.21.1 or the 1.21.1 core

- The Stand texture moved from `textures/entity/stand/bnrwk.png` to the core's
  skin path `stand_skins/bnrwk/assets/rotp_bnrwk/textures/entity/bnrwk.png`; the
  power icon `textures/power/bnrwk.png` is the skin's `textures/stand_icon.png`;
  action icons moved from `textures/action/` to `textures/ability/`. Bytes are
  unchanged. Manual control reuses the power icon.
- `BnrwkModel` (Java cuboids over the 1.16 `HumanoidStandModel` base) is the
  generated `geo/bnrwk.geo.json` on the core Stand skeleton
  (`migration/bnrwk_donor_rig.py`): same cubes, uvs, pivots and rest angles. Head
  parts hang from `head_rot`, body parts from `torso_lower` (1.16 `body`, which
  never bent with `upperPart`); the trunk is cut at the core's waist. Elbow and
  knee joints turn half as far as the limb below, as 1.16 `rotateJoint` did.
- The core's ability keys `rotp_bnrwk.ability.<name>` (and `.desc`) alias the
  donor's `action.rotp_bnrwk.*` strings; `death.attack.bnrwk_bomb.player.item`
  was added because 1.21.1 asks for it when the killer's item is named.
  `zh_cn` and `zh_tw` were written for this port.
- The item record is kept under the stack's `minecraft:custom_data` (1.21.1 has
  no free item NBT).
- Controls: the core standard. Left click punches, right click held guards, and
  the five specials sit on the skill bar (C selects, X uses).
- Damage types `rotp_bnrwk:bnrwk_bomb` (explosion-tagged, the donor's player
  source) and `rotp_bnrwk:bnrwk_bomb_stand` (the donor's Stand damage source),
  both with message id `bnrwk_bomb`.
- The out-of-world blast height is the world bottom less 64, as 1.16's fixed -64
  was.

### Local fixes of 1.16 behaviour

- The blast hurts each entity once. 1.16 hit a player a second time with armor
  bypass when the first hurt failed, which defeated PvP teams and other mods'
  cancellations.
- Block breaking keeps the donor's `mobGriefing` gate and also asks the core's
  block-break rule and claims (`JojoModUtil.canEntityDestroy`) for the owner;
  with no loaded owner only the core's game rule applies.
- Stand damage is credited only while the owner's Stand is still this one.
- Pins in an item stack come back into the world on the item entity's first
  tick, so a cancelled toss or drop no longer loses or doubles them, and a
  refused pickup rearms them. Pickup waits for the pickup delay, as 1.16's event did.
- A placed armed block spawns its pins only after the placement has committed
  (checked on the next server tick), not inside the still-cancellable place event.
- Item Bomb takes the item only after its drop has spawned.
- A pin's age travels in its spawn packet, so a client that starts tracking late
  shows the right fuse and spring.
- A saved pin finds its host by UUID when the stored network id is stale.
- The Stand plays its summon sound once per summon even when its section is shown again.
