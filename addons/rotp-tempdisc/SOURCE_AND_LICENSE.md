# RotP Temporary Stand Disc (`rotp_tempdisc`): source and license

## Public release

- Module: `rotp-tempdisc`, mod id `rotp_tempdisc`, version `1.0.0-port.2`.
- Original 1.16.5 add-on: `RotP-TempDisc-1.16.5-1.0.0.jar` (RotP: Temporary Stand Disc, mod id `rotp_tempdisc`); author not stated in the original release; declared license: MIT; SHA-256 `E08784D3FD20E6613C3021C8823CE97278D0E4EB50EAF8BA09677FE919315902`.
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-11-10 to 2026-12-10); it is a modified version of the original add-on, not the original.
- License of this module: MIT (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## Temporary Stand Disc source and licence

The donor is `RotP-TempDisc-1.16.5-1.0.0.jar` for Forge 1.16.5 (8,733 bytes,
SHA-256 `E08784D3FD20E6613C3021C8823CE97278D0E4EB50EAF8BA09677FE919315902`),
from the owner's `mods (2).zip`. Mod ID `rotp_tempdisc`. The donor declares
MIT in `META-INF/mods.toml` and does not include a separate licence text.
Its metadata author is the placeholder `You`; no real name was established,
so no author or credit is named here. This module does not add a new disc
item or an author tooltip.

The donor used a server right-click, 300-second loan, 60-second cooldown,
and its exact disc on return. The port preserves those defaults, Resolve
and unlock/training copying onto the borrowed type, and offline/death state.
It replaces the donor's orphaned count and discard-before-restore behavior
with the core's preflighted reservation. A loan that a Stand command ends
early gives the disc back at once with no cooldown. No
donor classes, models, sounds or textures are bundled; the settings texts
are the port's own.
