# RotP Tomb of the Boom (`rotp_tomboftheboom`): source and license

## Public release

- Module: `rotp-tomb-of-the-boom`, mod id `rotp_tomboftheboom`, version `0.1.0`.
- Original add-on: the ROTP Steel Ball Run add-on (sbraddon, mod id `ripples_balls`) 0.1.2, Modrinth version `F13wrEII`, by Weever, TiltoZavrium, Makuta Zeml and DikiyTechies, with StandoByte credited; its code is GPL v3.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-12-12 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Tomb of the Boom

### Code

This NeoForge 1.21.1 add-on adapts the GPL v3 code of the sbraddon team, Steel Ball Run 0.1.2 (F13wrEII). Credit to Stand authors dikiytechies and Tilto, and to MakutaZeml, Weever, StandoByte and the SBR team. The code is distributed under GPL-3.0-only. The source features are StandInitTombOfTheBoom, TombOfTheBoomPowerType, the Tomb ability, effect, projectile and disguise classes, and the projectile launch and hit hooks. The port uses ROTP controls, Stand actions, ownership and combat, NeoForge attachments and player skin profiles.

### Canon and gameplay interpretation

Hirohiko Araki, Steel Ball Run volumes 3 and 4, chapters 15-19, and JOJOVELLER STANDS, Tomb of the Boom 1, 2 and 3. One playable Stand combines Andre's magnetic attraction, Benjamin's disguise and blades, and L.A.'s iron sand. The three looks have identical gameplay. In chapters 16-17 Benjamin impersonates Johnny Joestar to deceive Mountain Tim.

The body uses the donor's 5 power, 8 speed, 6.5 effective and 10 maximum range, 11 durability and 8 precision. The ranks are D/C/C/B/C with C potential. The two distances are the donor's estimates for a mid-range desert encounter. No exact distances are stated in these chapters. O-key control follows the donor's manually steered chase branch. The core CLOSE_RANGE_DIRECT policy applies distance decay only to a remote physical claw strike. The automated pursuit has its own 16-block reach. Marks and coatings reach 20 blocks, nearby metal 6-15 by blood tier, and shards travel 18. These are gameplay choices. Magnetic effects, iron extraction and projectiles do not inherit remote melee decay.

### Visuals

The models, textures and motion clips are our own. The sbraddon team's Stand was a reference for the design; no model, texture or clip of theirs is in this add-on. Thanks to the team. The three bodies have a ribbed hood or an open head cage, articulated crouching legs and studded overalls, and the iron-sand particles are sharp. Clip names, clip lengths and the times of the shots stay as they were, because the code reads them. The three body textures were typed pixel by pixel for this port after the coloured manga (volume 3); nothing was copied or traced from the initial atlases. The Stand icons, the ability icons and the effect icon were typed pixel by pixel for this port. The people, creatures, blocks and items in them follow Minecraft's own textures, the iron sand this add-on's particle, the faces and the hand the Stand's own texture; the blue arrow, stamina bolt, blood drops and green minus follow RotP's icons. guard.png and item_use.png are RotP's own icons. No pixel comes from sbraddon. The design remains credited to the sbraddon team. The code license does not grant separate rights to the original art or characters.

### Audio and voices

The summon and unsummon events use the corresponding unchanged ripples_balls sounds/tomb_of_the_boom/summon.ogg and unsummon.ogg clips. The credited game pool is JoJo's Bizarre Adventure All-Star Battle, All-Star Battle R and Eyes of Heaven. The available metadata does not identify an individual title for either clip. Rights remain with the respective game owners. No additional voice lines are bundled.
