# RotP Hey Ya! (`rotp_heyya`): source and license

## Public release

- Module: `rotp-hey-ya`, mod id `rotp_heyya`, version `0.1.1`.
- Original add-on: the ROTP Steel Ball Run add-on (sbraddon, mod id `ripples_balls`) 0.1.2, Modrinth version `F13wrEII`, by Weever, TiltoZavrium, Makuta Zeml and DikiyTechies, with StandoByte credited; its code is GPL v3.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-12-12 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Hey Ya!

### Code (GPL v3)

Adapted under GPL-3.0-only from Steel Ball Run Add-on (sbraddon) 0.1.2, build F13wrEII. Credit to the SBR Team including Tilto, dikiytechies, MakutaZeml, Weever (Hey Ya!), StandoByte and contributors. StandInitHeyYa, HeyYaPowerType, HeyYaEvents and HeyYaLayer are the donor references. This module uses ROTP's Stand, input, skin, ability and stamina systems.

### Visuals

The model, textures and motion clips are our own. The SBR Team's Stand was a reference for the design; no model, texture or clip of theirs is in this add-on. Thanks to the team. The body texture was typed pixel by pixel for this port; the drawing of the face (eyes, brows, studs, mouth, teeth) is that of our own earlier texture. The Stand icon and the five skill icons were typed pixel by pixel for this port. The mask and the hand follow the Stand's repainted texture; the cow, the horse, the ore, the rabbit's foot and the nugget follow Minecraft's own textures; the green plus and the dashes follow ROTP's icons. The code license does not relicense the artwork.

### Audio and voices

The original publishers retain their rights. The team's game source pool is JoJo's Bizarre Adventure: All-Star Battle, All-Star Battle R and Eyes of Heaven. The donor does not attribute individual recordings to a specific game.

| Event | Source under ripples_balls/sounds/hey_ya |
| --- | --- |
| stand_summon, cheer | summon1.ogg, summon2.ogg |
| stand_unsummon | unsummon1.ogg, unsummon2.ogg |

### Canon and game values

Hirohiko Araki, Steel Ball Run vol. 2 ch. 7–11, vol. 24 ch. 95 and JOJOVELLER STANDS, Hey Ya! Pocoloco supplies the luck. His companion talks him through danger. The drop rolls and last-second rescues represent his streak, while active encouragement, the opportunity marker, the downhill escape and the ride are game interpretations.

Power 1, speed 1 and durability 13 follow the donor. Precision 1 represents rank E. The back-mounted PHENOMENON has no separate body, generic manual control or distance decay. The donor's 0–1 block perch is stored as 1/1 by StandStats, the minimum supported range. The 24-block advice search does not extend that body range. The normal ROTP disc and random acquisition paths are available. All skills start unlocked.
