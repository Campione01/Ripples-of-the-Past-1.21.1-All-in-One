# RotP Oasis (`rotp_oasis`): source and license

## Public release

- Module: `rotp-oasis`, mod id `rotp_oasis`, version `0.1.1`.
- Original 1.16.5 add-on: see the record below (original authors: Gocimenya).
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-12-28 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Oasis

### Code

After Oasis by Gocimenya (GPL-3.0). Written anew for Ripples of the Past, NeoForge 1.21.1, from 2026-12-28 on, under GPL-3.0-only. See LICENSE. Thanks to Gocimenya, whose add-on brought Secco's Stand to ROTP, to Grasshopper, whose Oasis for Minecraft 1.16.5 brought the domain, the liquefied items, the guard that melts and the weakness to loud sounds, and to StandoByte and the Ripples of the Past contributors.

The idea of the suit, its set of moves and some of its numbers follow these two add-ons. The rules of the soft ground, the moves' code, the damage over time and the ends are our own. No source file of either is in this module.

### Pictures and sounds by Grasshopper

They come from "Ripples of the Past: Oasis" 1.0.0 by Grasshopper, whose file says "All Rights Reserved", and are used here with the author's permission (December 2026). They stay Grasshopper's and are not under the GPL.

Below `src/main/resources/assets/rotp_oasis/`; in both skins the path goes on with `assets/rotp_oasis/textures/`.

| File | In the add-on | Changed |
|---|---|---|
| `stand_skins/bigeyes/`, `stand_skins/ironman/`: `entity/stand/oasis.png` | `entity/stand/oasis_user.png` | no |
| both: `entity/stand/oasis_slim.png` | `entity/stand/oasis_user_slim.png` | no |
| both: `stand_icon.png` | `power/oasis.png` | no |
| `stand_skins/ironman/`: `ability/oasis_punch.png` | `action/oasis_punch.png` | no |
| `ability/oasis_barrage.png` | `action/oasis_barrage.png` | no |
| `ability/oasis_heavy_punch.png` | `action/oasis_heavy_punch.png` | no |
| `ability/oasis_finisher.png` | `action/oasis_finisher_punch.png` | no |
| `ability/oasis_guard.png` | `action/oasis_defense.png` | no |
| `sounds/oasis_stand_summon.ogg` | the same | one channel, 4.9 dB quieter |
| `sounds/oasis_barrage.ogg` | the same | one channel, 4.3 dB quieter |
| `sounds/oasis_stand_bgm.ogg` | the same | one channel, 4.1 dB quieter |

The add-on names no other source for its sounds.

To take one of them out: a skin is its folder; a sound is its file and the line in `sounds.json` that names it.

### Canon and gameplay

Hirohiko Araki, JoJo's Bizarre Adventure part 5, Golden Wind, chapters 555 to 567, and the Stand page of Oasis: power A, speed A, durability A, precision E. Secco wears the Stand. Whatever ground he touches turns to mud for him; he swims in it, strikes with his elbows against it, spits it and hears through it.

Changed against Gocimenya's add-on: the ground takes others to the waist and no further unless he holds them or his domain is open, worn armour stays on, he spits the ground he stands on and not blocks from his pack, and whoever is dragged under comes out again. Changed against Grasshopper's: no block of the ground is ever changed, things that have sunk come up again, melting wears off, and buildings rise when the domain ends. Drag Under is no move of the manga; its end follows chapter 566, where he drives a slab of hardened ground upwards.

### Visual assets

All that the list above does not name was made for this module. The suit, its raised stitches, the Stand's icon (also shown in the list of mods), the icons of the moves and of the effect were drawn pixel by pixel after the coloured manga. The mud on the guard is made from Minecraft's packed mud. The look of the soft ground, its waves and bubbles are made of the ground's own pixels while the game runs, and what runs down a liquefied thing of the thing's own. Drops and haze use Minecraft's particle pictures. Stones and spikes wear the texture of the block they come from. The barrage and the heavy punch use clips of ROTP, the other clips are our own.

### Audio and voices

The ringing in burst ears was synthesised for this module. Every other event but the three sounds named above uses a sound of Minecraft or of ROTP's core at another pitch or volume.
