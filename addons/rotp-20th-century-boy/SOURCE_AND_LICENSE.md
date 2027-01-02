# RotP 20th Century BOY (`rotp_20thcenturyboy`): source and license

## Public release

- Module: `rotp-20th-century-boy`, mod id `rotp_20thcenturyboy`, version `0.1.2`.
- Original add-on: the ROTP Steel Ball Run add-on (sbraddon, mod id `ripples_balls`) 0.1.2, Modrinth version `F13wrEII`, by Weever, TiltoZavrium, Makuta Zeml and DikiyTechies, with StandoByte credited; its code is GPL v3.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-12-12 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## 20th Century BOY

### Code

Copyright the ROTP Steel Ball Run Addon authors. Ported and modified for Ripples of the Past, NeoForge 1.21.1, on 2026-12-12 under GPL-3.0-only. See LICENSE. Credit to the sbraddon team (Tilto, dikiytechies, MakutaZeml, Weever, StandoByte and contributors). The original disc credits StandoByte and Weever for this Stand.

The source is sbraddon 0.1.2 (F13wrEII), StandInitTwentyCenturyBoy, TwentyCenturyBoyPowerType, TwentyCenturyBoyDefensivePoseAction, TwentyCenturyBoySummonedStand and TwentyEvents. This port uses the core's non-entity summon, input, stamina and damage APIs. The original test-only GiveSpinAbility was never part of the moveset.

### Canon and gameplay

Hirohiko Araki, Steel Ball Run, chapters 51–54 and 61–62, and JOJOVELLER STANDS. Magent Magent wears the armor directly. There is no reach away from his body. PHENOMENON, manual control off, distance decay off. The source's power 0, speed 10, effective and maximum range 0, durability 14 and precision 5 represent None/C/None/A/D. StandStats stores a minimum range of 1. No attack uses that minimum. The disc keeps story order 52 and the standard arrow weight of 2.

Chapters 52–54 motivate automatic bracing and vulnerability on release. Chapters 61–62 motivate indefinite underwater survival. This version replaces the source's stamina break with immobility. Regeneration is zero while worn and one quarter of normal while recalled. The wearer braces in two ticks and remains vulnerable for five ticks on release. Normal kneeling cancels knockback and blast impulse but permits currents, pistons and towing. Holding Anchor Lock for 40 ticks additionally resists forced movement. Redirected energy disturbs the supporting material or surrounding water without damaging terrain or striking nearby entities. A deflected projectile keeps its owner and travels outward and down at 60% speed with the donor minimum of 0.3 blocks per tick. Ordinary hits cannot exhaust the defense.

The stance requires contact with supporting terrain or water. During a fall the wearer can fold in preparation and remains vulnerable until contact. In water the suit sinks to the bed. With Stand-Bearing Creatures installed, its tactic anticipates heavy strikes, incoming shots and timed blasts. Bonded wearers can move into the line of an attack on their owner or a friend. The suit never projects immunity onto another body.

### Visual assets

The armour's model, textures and pose clips are our own. The sbraddon team's Stand was a reference for the design; no model, texture or clip of theirs is in this add-on. Thanks to the team. The player joints drive the plates. The armour texture was typed pixel by pixel for this port: periwinkle plates, sky blue straps with pale rivets, stars and slanted eyes after the coloured Steel Ball Run panel; no pixel comes from sbraddon. The Stand icon and the two move icons were typed pixel by pixel for this port. They show the repainted armour; Steve, the stone and its cracks follow Minecraft's own textures, the burst, the chain and the water follow ROTP's icons. The ground dust, material fragments and irregular bubbles use world-lit Minecraft particles. Anchor Lock settles with a low metallic sound. Asset rights remain with their respective owners. The GPL grant covers the code and game logic.

### Audio and voices

The reported source pool is JoJo's Bizarre Adventure: All-Star Battle, All-Star Battle R and Eyes of Heaven. The source pack does not identify a particular title for each recording. All nine files come from ripples_balls/sounds/twenty_century_boy and remain the property of their respective game rights holders. No voice lines are included.

| Event | Original recordings |
| --- | --- |
| stand_summon | summon.ogg |
| stand_unsummon | unsummon.ogg |
| twenty_redirect | deflect1.ogg, deflect2.ogg |
| twenty_redirect_projectile | redirect_projectile1.ogg through redirect_projectile5.ogg |
