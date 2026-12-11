# RotP Maid in Heaven (`rotp_maid_in_heaven`): source and license

## Public release

- Module: `rotp-maid-in-heaven`, mod id `rotp_maid_in_heaven`, version `1.0.0`.
- Origin: this project's own add-on, written by Campione01 for NeoForge 1.21.1 (work dated 2026-11-25 to 2026-12-10); it is not a port of a 1.16.5 add-on.
- License of this module: GPL-3.0-only (see `LICENSE`).
- Shipped as its own jar; not in the add-on bundle or the all-in-one of this repository.
- The record below is the one kept with the module; local file-system paths in it were reduced to file names, and links into the private workspace to their titles.

## RotP Maid in Heaven source and license

Own add-on, not a port: written for the ROTP 1.21.1 core and its Whitesnake add-on (`rotp_whitesnake`). It has no donor
in 1.16.5 and contains no code or asset of Touhou Little Maid (TartaricAcid and contributors; MIT code, CC BY-NC-SA 4.0
assets): it compiles against stand-ins of the Touhou Little Maid members it uses and uses Touhou Little Maid at run time
only, when it is installed. The `src/stubs` source set holds those empty compile-time stand-ins and is not packaged; a
contract check compares each of their members with the real Touhou Little Maid 1.5.3 jar.

It uses `GPL-3.0-only`, the licence of the Whitesnake add-on it extends.

The monologue text (`assets/rotp_maid_in_heaven/monologue/lines.txt`) and voice
(`assets/rotp_maid_in_heaven/sounds/monologue.ogg`) were prepared by Campione01 for this add-on. The voice is off by
default; each player turns it on in the client config. The three fallback lines in the lang files are the add-on's own.

The test fixtures under `src/test/resources/monologue` are synthetic (made-up text and silent audio) and are not packaged.
