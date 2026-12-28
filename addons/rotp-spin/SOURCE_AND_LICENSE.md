# RotP Spin (`rotp_spin`): source and license

## Public release

- Module: `rotp-spin`, mod id `rotp_spin`, version `1.0-port.6`.
- Original 1.16.5 add-on: `RotP-Spin-1.0.jar` (RotP Spin Addon, mod id `rotp_spin`), by Loischsiy; declared license: GNU GPL v3.0; SHA-256 `2F6139AD48B5890D2E81EC5C1A2D162CB3D073F163CFE2579EE3948ED6323E35`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-06 to 2026-12-27); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## RotP Spin source and license

The 1.16.5 Forge donor is `RotP-Spin-1.0.jar` (365,822 bytes, SHA-256
`2F6139AD48B5890D2E81EC5C1A2D162CB3D073F163CFE2579EE3948ED6323E35`),
mod ID `rotp_spin`, display name **RotP Spin Addon**. The donor metadata
credits **Loischsiy** as author and **StandoByte** for the add-on template.
The donor's `META-INF/mods.toml` declares `GNU GPL v3.0`; no separate
license file is present in that JAR. This module uses `GPL-3.0-only`.

Donor source was recovered with Vineflower from the verified local JAR,
without executing donor code. Compatible art was transferred from the donor
in the original port. Java, data and rendering routes that require migration are
reviewed against the donor; see the migration inventory and handback for the
scope of the candidate and its verification.

The build and native test cores are the pinned 1.21.1 outputs of
`c7f733919b91aa1f125f66bbc5b882c2537050a4`. The tested core ABI and
namespaced ability resources are checked at mod initialization.

### Perfect Golden Spin and the Love Train (R773, our own addition)

Not from the donor. The owner's rule (2026-11-19): only the perfect Golden Spin crosses D4C's Love Train, and the
perfect Golden Spin is the horseback full-gallop Super Spin or a perfect steel ball, either one alone (after Gyro's
last steel ball and Tusk ACT4, SBR ch. 86). Ball Breaker therefore manifests from either half. With rotp_t, the blows
of the Tusk ACT4 Stand and its Infinite Rotation cross the Love Train while their user holds the horseback Super Spin;
that rotation then stays on the Love Train user. Neither D4C nor Tusk is compiled against.

### Steel Ball Run Spin techniques (R774)

The skill and technique logic adapts GPL v3 program mechanics from
`ROTP-SteelBallRun-NeoForge` (`ripples_balls`) 0.1.2, archive ID `F13wrEII`.
Copyright belongs to its authors. The archive credits Weever (Weever1337),
TiltoZavrium (HK47Bit), MakutaZeml, DikiyTechies, and StandoByte. The lesson
placements, mastery curve, migration, and Golden Rectangle references follow
the R774 Steel Ball Run design guidance, sections A1–A3.

The new actions use the existing RotP Spin icons, Minecraft particles and sounds,
and Minecraft player skins for the lens decoy. The stone sphere uses a Minecraft
stone texture. English text was written for the ROTP port.

The Right Eye Scan follows Steel Ball Run chapters 31, 34–35, and 40 and
the coordinator's R1 decision. The ball's eye uses an original procedural
texture on the existing sphere mesh.

### Steel Ball art (R775)

The redraw keeps RotP Spin's green steel and paired hexagonal engravings.
The sbraddon team credited above inspired the pixel treatment and dye option.
Four intersecting cuboids form a stepped four-unit ball in hand and in flight.
The 64 by 32 atlas maps each face at two pixels per model unit. The holster
draws this model at half size. A separate 16 by 16 sprite keeps a one-pixel
margin. Both versions use neutral masks for dyes. The stone sphere retains
the original item sprite. This redraw uses no sbraddon asset files or new audio.
