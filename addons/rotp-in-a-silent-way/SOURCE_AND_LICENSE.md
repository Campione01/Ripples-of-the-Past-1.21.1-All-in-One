# RotP In a Silent Way (`rotp_inasilentway`): source and license

## Public release

- Module: `rotp-in-a-silent-way`, mod id `rotp_inasilentway`, version `0.1.2-port.2`.
- Original add-on: the ROTP Steel Ball Run add-on (sbraddon, mod id `ripples_balls`) 0.1.2, Modrinth version `F13wrEII`, by Weever, TiltoZavrium, Makuta Zeml and DikiyTechies, with StandoByte credited; its code is GPL v3.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-12-12 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## In a Silent Way

### Code (GPL v3)

This NeoForge 1.21.1 add-on adapts the GPL v3 code of the sbraddon team, version 0.1.2 (F13wrEII), including StandInitDaSilentWay, the silent_way actions and effects, CaptureSoundUtil and DaSilentUtil. Credit to the SBR Team, especially Makuta Zeml for this Stand, Tilto, dikiytechies, Weever and StandoByte. The port uses the ROTP core's Stand, item tracking, input and projectile APIs. Code is licensed under GPL-3.0-only.

### Visuals and canon

The model, textures and motion clips are our own, and the guard pose is ROTP's own shared one. The sbraddon team's Stand was a reference for the design; no model, texture or clip of theirs is in this add-on. Thanks to the team. Clip names, clip lengths and the times of the blows stay as they were, because the code reads them. A single swept feather crown, articulated cloth, shaded pixel lettering and cast poses follow Soundman's Stand in Hirohiko Araki's JoJo's Bizarre Adventure Part 7, Steel Ball Run, volumes 10 and 11, chapters 40–44, and the JOJOVELLER Stand entry. The body texture below the neck was typed pixel by pixel for this port, after the coloured edition of volume 10; the head and the feathers are those of our own earlier texture. The Stand icon and the ability icons were typed pixel by pixel for this port. The face and the arm follow this Stand's own texture, the letters its own sound letters; people, creatures, items and blocks follow Minecraft's textures, the arrows, bursts, curls and signs follow RotP's icons. `guard.png` is RotP's shared guard icon, `item_use.png` its item icon at double size. No pixel was taken from sbraddon's icons. Original characters and artwork remain the property of their respective owners. The code license does not relicense media.

The donor's power 9, speed 10, effective range 2, maximum range 5, durability 20 and precision 7 represent C/C/D/A/D. The 2–5 block interval estimates the short reach of the body seen in chapter 44. Manual control uses core melee distance decay. The traveling sounds in chapters 41–43 are independent of that distance.

### Audio and voices

The two game clips come from assets/ripples_balls/sounds/silent_way in F13wrEII. The summon and unsummon events map respectively to summon.ogg and unsummon.ogg. The team identified JoJo's Bizarre Adventure: All-Star Battle, All-Star Battle R and Eyes of Heaven as the game sources for its sound collection. The supplied files do not identify an individual game for either clip. Game audio rights remain with the original publishers. No voice lines were imported.
