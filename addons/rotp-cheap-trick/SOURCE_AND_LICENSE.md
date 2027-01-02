# Cheap Trick Addon (Ripples of the Past) (`cheaptrickaddon`): source and license

## Public release

- Module: `rotp-cheap-trick`, mod id `cheaptrickaddon`, version `1.0.0-port.4`.
- Original 1.16.5 add-on: `Rotp-廉价把戏-1.16.5-1.0.0.jar` (Cheap Trick Addon (Ripples of the Past), mod id `cheaptrickaddon`), by Gocimenya; declared license: GNU GPL v3.0; SHA-256 `744862A88BAD3399E5A8006B15B2FE510B69242FCC54558AB33611C962F3721A`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-21 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Cheap Trick source and license

Gocimenya wrote Cheap Trick Addon (Ripples of the Past). The donor's
`META-INF/mods.toml` declares GNU GPL v3.0. This derived port uses the same
license and credits StandoByte for Ripples of the Past.

- Donor file `Rotp-廉价把戏-1.16.5-1.0.0.jar`
- SHA-256 `744862a88bad3399e5a8006b15b2fe510b69242fcc54558ab33611c962f3721a`
- Archive size 70,735 bytes on disk and 144,217 bytes uncompressed
- Donor dependency `jojo [0.2.2,0.3)`. Port dependency follows the workspace's
  pinned ROTP ABI 1 and weighted-arrow API on NeoForge 21.1.197.

The donor JAR was inspected as data and decompiled with the installed Vineflower
1.10.1. The textures and the donor's three language keys keep their original
content. The donor hard-coded its Russian phrase, whisper, chat and command text
in Java; that text now lives unchanged in `ru_ru.json` under `cheaptrickaddon.*`
keys. The port adds English, Simplified Chinese and Taiwan Traditional Chinese
translations of all of it, with the Stand name 『廉价把戏』 / 『便宜把戲』.

### Changes for 1.21.1

- The NeoForge mod metadata, deferred registry and lifecycle event APIs replace
  Forge 1.16.5's equivalents. Gradle generates the manifest and NeoForge metadata. The Stand remains `cheaptrickaddon:cheap_trick`.
- The core's `NoSummonStandType` has automatic control, range 1/1, zero physical
  stats and an empty moveset. It needs no add-on shortcuts. The player-arrow
  pool uses the pinned core's public SimpleTagKey registration and the live `general.arrowWeight` option. An
  existing carrier, including an offline one, or `general.enabled=false`
  silences that weight.
- The carrier is independent of the core Stand slot. The core family
  declaration exempts only this registry ID from its generic holder count so
  a former offline mirror cannot block a legitimate assignment. The mod's
  server-side grant veto and carrier record enforce the curse's one-holder
  rule. An equipped different Stand stays in the slot if coexistence is allowed.
- The core now takes Stand color and story part from skin metadata.
  `stand_skins/cheap_trick_original/skin.json` supplies donor color `#6E5A7A`
  and Part 4. The donor icon also serves as the icon of that look. Both original
  textures remain at their donor paths.
- Forge config becomes a NeoForge COMMON spec under
  `cheaptrickaddon-common.toml`. Sections, keys, defaults and numeric ranges
  are kept. The MobCategory list accepts current enum names and an intentionally
  empty list. The option comments are translated from Russian to English.
- The curse now uses the data-driven damage type `cheaptrickaddon:curse`.
  Since R778 it is 120 % of the maximum health, through armor, effects and hurt
  cooldown, but not through creative, a totem or a Stand that wards off a hit;
  the donor killed by force. The death-message ID
  `cheaptrickaddon.curse` and both original translation keys remain.
- World data uses the current `SavedData` API. The file name
  `cheaptrickaddon_carrier` and keys `Carrier`, `CarrierName` and `Transfers`
  stay compatible. `RevokedMirrors` records an offline clear or reassignment.
  On the former carrier's login, the server removes their stale mirror before
  it can reclaim the curse. Grace and same-tick resolution state live only in memory.
- The server still ranks eligible player gazes before mob gazes. Ineligible
  people no longer hide the next eligible observer. The ray uses the carrier's
  body yaw and actual standing/crouching/swimming/fall-flying pose, the observer's
  eye and head look, and the vanilla visual block ray. A transfer
  counts once, whether a player or a creature looked. The
  donor left the curse with the player after a creature's look; it moves to the
  creature since R775. Only creatures of human shape are observers since R778.
- Since R778 Cheap Trick has a body of its own, on a back and off it, that can be
  struck; the donor's was drawn only.
- Mob retargeting uses the current mob targeting and brain memory APIs. The selected
  target and refreshed anger agree even when multiple players' radii overlap.
  Piglins and brutes use the 600-tick anger memory. Hoglins use their attack
  target memory.
- The original chat is still sent as system chat, with the donor's phrase pools,
  context weighting, timing, cooldowns, and carrier coordinates. Dimension
  changes are visible in whispers delivered across worlds. The
  permission-level-2 `/cheaptrick info|set|clear` command uses Brigadier.
  Phrases, whispers, chat lines and command replies are sent as translatable
  components, so every client reads them in its own language.
- The old Forge channel becomes a NeoForge clientbound play payload with the
  same `cheaptrickaddon:main` ID and presence-bit/UUID encoding, followed by the
  look the carrier picked. The common packet-state holder tracks both. The port rebuilds
  the donor's CheapTrickLayer and CheapTrickModel to draw the model on the
  carrier's back for both default (wide) and slim players. The baked model
  keeps the original geometry, 64×64 UVs and head sway. The layer preserves
  the visual toggle, visibility and spectator gates, torso attachment,
  chest-armor offset and scale. The port adds a logout hook that clears
  the cached carrier.

### The new model (R776)

The default skin is a new model by Gocimenya, the author of the add-on, who sent
it on 2026-12-28 as `cheap trick.bbmodel` (SHA-256
`28021d8d70a4e4579d5f226de619c842fd421002b9aabe0b02f6642b06b7083c`): 15 bones,
24 cubes and one 64x64 picture. `migration/author-model-r776/install_author_model.py`
writes the geometry with every cube as sent and the picture byte for byte. The
file holds no motion: the pose on the carrier's back is this port's, with the
donor's sway of the head. The skin's icon is the EchoesTeam's, below.

The 1.16.5 donor's model stays as the look "Cheap Trick (Original)",
`stand_skins/cheap_trick_original`: `CheapTrickLayer` draws it with the donor's
`CheapTrickModel`, texture, place and size.

### The EchoesTeam 1.21.1 model (R775 PFB-8)

The look `stand_skins/cheap_trick_echoes`, the default skin of R775, is the
Cheap Trick of `RipplesofthePast-EchoesACT-1.21.1-1.0.0.jar`
by the EchoesTeam (the skin's own credit: "Eces - model, texture & code"):
its model, texture, idle clip and Stand icon, read as data and installed by
`migration/author-1211-skin/install_author_skin.py`, which records every input
and output. The posing dummy the author hid in his renderer is left out, and
the skin credits Eces. `CheapTrickLayer` draws the skin's model where the
author placed it, on the carrier's back, and plays its idle. The mechanics are
unchanged.
