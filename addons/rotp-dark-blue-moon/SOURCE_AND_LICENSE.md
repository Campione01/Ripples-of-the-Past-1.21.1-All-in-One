# Dark Blue Moon Stand (`darkbluemoon`): source and license

## Public release

- Module: `rotp-dark-blue-moon`, mod id `darkbluemoon`, version `1.0.0-port.3`.
- Original 1.16.5 add-on: see the record below (original authors: Grasshopper, Day_GeE).
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-10-29 to 2026-12-05); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Dark Blue Moon source and license

- Current donor `RotP-DarkBlueMoon-1.0-20261113.jar` is the author's re-release of `RotP-DarkBlueMoon-1.0.jar`,
  with a JAR manifest dated 2026-11-13. The workspace owner downloaded it under the original name.
  Its SHA-256 is `E297E4CD43F2A218B9B3A58A4E9F56269DAB7B244B95663DF64EDA2D415DCCF3`.
- The previous donor `RotP-DarkBlueMoon-1.0.jar` has a JAR manifest dated 2026-10-14.
  It came from `mods (2).zip` in `10.29rotp專項測試證據留存`,
  the add-on pack the author sent on 2026-10-29. Its SHA-256 is `57F65BD429E18FBD6EE0E6C97E2389AD7921BB622A6D4CB005C0C52CC9683733`.
  The donor workspace retains this build under its original filename for historical verification.
- The port follows the November build for the revised default Stand texture, eight re-encoded chop
  sounds and its Ukrainian locale. All 64 donor class files match the October build byte for byte.
- Donor platform: Minecraft 1.16.5 / Forge 36 / Ripples of the Past 0.2.2+ / GeckoLib 3
- Donor mod id and version: `darkbluemoon` / `1.0.0` ("Dark Blue Moon Stand")
- Donor authors: Grasshopper (author), Day_GeE (modeler); support
  https://ifdian.net/a/mazaNB666
- License: GNU GPL v3.0, as the donor's `META-INF/mods.toml` states (`license="GNU GPL v3.0"`)
- The author tested the 1.21.1 port on 2026-10-29 and sent the October build to the owner
  that day.

Not this donor: the same pack also holds `RotP-DarkBlueMoon-1.0.0.jar` (mod id `rotp_dbm`, "Dark Blue
Moon Addon") by another author, which this module does not use.

The Java implementation is a clean NeoForge 1.21.1 port onto the Ripples of the Past 1.21.1 core API.
The donor's models, animations, textures, sounds, sound declarations, language files, item models,
recipes, loot table and Stand skin are redistributed under the donor's GPL-3.0 license, the 1.21
layouts (Stand skin folder, ability icons, recipe and loot table folders) copied from them. In the Stand
skins' clips, the head's rotation is the look (`migration/head_follows_look.py`), which the donor's model
applied in code. Port code is provided under GPL-3.0-only.

### Push, from the other author's add-on (2026-11-19)

The `rotp_dbm` jar named above as not this donor (`RotP-DarkBlueMoon-1.0.0.jar`, author `Where`, GNU GPL v3.0,
56380 bytes, SHA-256 `AEA289F75A9289FCA0433CA14A2C4DBA0EDB1CC8875514461B2BA8D37306FB82`) contributes one ability to
this module, at the owner's request (「兩個都加」): Push. Its class `com.where.dbm.action.Push` and its registration
in `InitStands` give the rules, read from the bytecode and re-implemented as `DbmPushAbility` under this module's
ids (`dark_blue_moon_push`): usable only with the user in water; every living thing but the user within 6 blocks of
the Stand's box is set moving away from the Stand at 2.2 blocks a tick, its height 0.25 plus 0.3 of the line's, with
bubble particles and no damage and no sound; 100 stamina, a 15-tick cooldown. Differences: it is on the first
hotbar (C selects, X uses) with no key of its own, other Stands are not pushed, and, as every action of this module,
it is open from Resolve level 0 (the donor asked for 1). The icon is the donor's `push.png`, enlarged to 32x32.
Nothing else of that jar is used: its Breathing Training is not added, as this module has Water Breathing.
