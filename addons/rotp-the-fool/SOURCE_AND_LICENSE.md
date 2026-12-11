# RotP The Fool (`rotp_the_fool`): source and license

## Public release

- Module: `rotp-the-fool`, mod id `rotp_the_fool`, version `1.0.0-port.1`.
- Original 1.16.5 add-on: `RotP-TheFool-1.0.0.jar` (The Fool (RotP Stand Addon), mod id `rotp_the_fool`), by Gocimenya, Inkegg; declared license: GNU GPL v3.0; SHA-256 `4AD64AC8933CF2606894F68AB9041FDB657C4F368505469D6C4EF00D92D33FD1`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-19 to 2026-12-05); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## The Fool source and licence

The donor is Gocimenya and Inkegg's `RotP-TheFool-1.0.0.jar` for Forge 1.16.5
(139,988 bytes, SHA-256 `4AD64AC8933CF2606894F68AB9041FDB657C4F368505469D6C4EF00D92D33FD1`),
from the owner's `mods (2).zip`. The donor declares GNU GPL v3.0 in
`META-INF/mods.toml` (credits: StandoByte) and does not include a separate licence text.

This NeoForge 1.21.1 port carries the donor's behaviour, config keys, ranges and defaults
(`rotp_the_fool-common.toml`), registry ids, English and Russian text, model and textures.
See the donor parity notes and the asset receipt.
No external audio or redesigned art has been added.

### Changes forced by 1.21.1 or the port's core

- Textures move to the core's skin layout: `textures/entity/stand/the_fool.png` is now
  `stand_skins/the_fool/assets/rotp_the_fool/textures/entity/the_fool.png`, the action icons
  `textures/action/*.png` are now `textures/ability/*.png`, and `textures/power/the_fool.png` is the skin's `stand_icon.png`.
- The geometry is the donor's, renamed and re-parented onto the core's Stand skeleton
  (`migration/convert_geo.py`); every cube and pivot is unchanged.
- The core's punch, barrage, heavy punch and guard are named `punch`, `barrage`, `heavy_punch` and `guard` in the
  moveset; the donor's `action.rotp_the_fool.the_fool_*` keys are kept beside the core's `rotp_the_fool.ability.*` keys.
  The donor's own ability type ids (`the_fool_punch`, `the_fool_heavy_punch`, `sand_*`) are kept.
- Controls follow the core's standard: LMB punch and barrage, RMB heavy punch and guard, the shared charged heavy,
  and the eight sand moves on the skill bar in the donor's order; the donor's Shift variations
  (Bullet Barrage, Spike Field, the attack clones) are the bar's variation key.
- The core's standard humanoid moveset carries a charged heavy punch; the donor had none. It costs what the donor's heavy
  punch costs (20 sand) and unlocks with it at Resolve 1.
- The armor and the prison break read the admitted hit (`LivingDamageEvent.Pre`); 1.21.1 has no event between admission
  and armour. The prison threshold and the armor's sand cost use the hit before armour as the donor did; the armor
  takes its share off the damage left after armour.

### Local safety corrections

- World sand is paid only for a block that is still sand and is really removed; a failed removal mints nothing and
  debits no inventory.
- A wall or prison with no block placed refunds its sand; constructs are placed only where the owner may build.
- Removing a construct group whose chunk is not loaded keeps the record until the chunk loads, so no block is stranded.
- The summon's 50 units are taken once the body has joined the level; a refused join costs nothing.
- An ordinary recall no longer releases the user's prisons (the owner's rule that a recall stops nothing already set
  going); forced unsummons (no sand left, a lost Stand) still do, as in the donor.
