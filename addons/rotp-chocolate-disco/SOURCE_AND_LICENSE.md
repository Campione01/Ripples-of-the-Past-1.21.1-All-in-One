# RotP Chocolate Disco (`rotp_chocolatedisco`): source and license

## Public release

- Module: `rotp-chocolate-disco`, mod id `rotp_chocolatedisco`, version `0.1.0`.
- Original add-on: the ROTP Steel Ball Run add-on (sbraddon, mod id `ripples_balls`) 0.1.2, Modrinth version `F13wrEII`, by Weever, TiltoZavrium, Makuta Zeml and DikiyTechies, with StandoByte credited; its code is GPL v3.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-12-12 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Chocolate Disco

### Code and canon

This GPL-3.0-only port credits the Steel Ball Run add-on (sbraddon) 0.1.2 team, including Weever (Chocolate Disco), Tilto, dikiytechies, MakutaZeml and StandoByte. The reference is build F13wrEII, specifically StandInitChocolateDisco, ChocolateDiscoPowerType, ChocolateDiscoStandEffect, its selection actions and its bracer and grid renderers.

Hirohiko Araki's Steel Ball Run, volume 17, chapters 64–65 and JOJOVELLER STANDS inform the wearable keypad, physical transfers and deception by a Spin image. The None/C/C/B/A parameters use the donor's 0 power, 10 speed, 20 maximum range, 11 durability and 14 precision. The core floors effective range at one. The 11 by 10 board begins at the wearer's feet. No separate body, manual flight or distance-based melee scaling applies. A weight of two follows Mandom. Automatic visual tracking, the anchor and numerical costs are game adaptations.

### Visual assets

The model, textures and motion clips are our own. The sbraddon team's bracer was a reference for the design; no model, texture or clip of theirs is in this add-on. Thanks to the team. The arm rig carries two gold bands and a fixed, exposed keypad with twenty-five raised buttons. A 64 by 64 atlas uses two texels per model unit on the cuff, including the A, F and K landmarks and paired row and column indicators. Each inset key has a two by two face. Both straps carry a shaded bronze clasp. The cuff has a muted gold, sage, clay red and slate blue palette, and the 16 by 16 Stand icon takes its colours from it. The Stand icon and the five move icons were typed pixel by pixel for this port: the grid has the colours of the grid in the world, the hand, the zombie, the arrow and the iron follow Minecraft's own textures, the chain and the blue arrow follow ROTP's icons. The gold ramp draws on the darker tones of Minecraft gold blocks and ingots. All keys use scene lighting. The grid uses terrain-aware edges, perimeter coordinates and vertical transfer columns. Iron nails use original geometry and Minecraft's iron block texture at runtime. Asset rights remain with their respective owners.

### Audio and voices

The supplied game source list names JoJo's Bizarre Adventure: All-Star Battle, All-Star Battle R and Eyes of Heaven. It does not attribute these three clips to individual games. No separate voice recording was imported. Rights remain with the original game publishers.

| Event | Unmodified sbraddon path under assets/ripples_balls/sounds/ |
| --- | --- |
| stand_summon | chocolate_disco/summon.ogg |
| stand_unsummon | chocolate_disco/unsummon.ogg |
| chocolate_disco_slot_change | chocolate_disco/slot_change.ogg |
