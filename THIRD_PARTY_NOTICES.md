# Third-Party Code Notices

This project incorporates or adapts code from the components below. Fixed
upstream revisions are recorded so later license changes do not obscure the
terms under which the relevant code was received.

## StandAuraFx

- Project: StandAuraFx by KINnaoinza
- Revision: `6f36008b37bc7165a8c1fd594b246923557dc417`
- Source: <https://github.com/KINnao087/StandAuraFx/tree/6f36008b37bc7165a8c1fd594b246923557dc417>
- License at that revision: GNU GPL version 3
- Local use: the automatic Stand/player aura modes, exact-target request API,
  configuration defaults, color treatment, animated 16-direction by 48-step
  mask SDF, and scene-depth-aware compositor were adapted into the core on
  2026-08-23 and changed there since then, last on 2026-12-29. Rendering now uses the existing core-owned exact-entity mask,
  Stand lifecycle opacity, and Stand translucent fallback material. The
  band's 16-direction by 48-step search has been replaced by the core's own
  jump flooding search; the mist keeps a search in 16 directions.

The upstream root `LICENSE` is GPLv3. Its legacy `mods.toml` still says
`All Rights Reserved`; this integration relies on the repository-level GPLv3
grant fixed at the revision above. The complete GPLv3 text is in `LICENSE`.

## Mocha

- Project: Unnamed Team Mocha
- Revision: `eac679c71a1c4211ccf5ec2ff9a31b25c52e7509` (v3.0.1)
- Source: <https://github.com/unnamed/mocha/tree/eac679c71a1c4211ccf5ec2ff9a31b25c52e7509>
- License: MIT
- Copyright: 2021-2025 Unnamed Team
- Local use: the interpreter from the published 3.0.1 sources lives in
  `src/main/java/rotp/core/libs/mocha`. Its factories use the existing
  `MochaEngineWithoutJavassist` implementation. The bytecode compiler and
  Javassist dependency are omitted.

The complete MIT text is in `licenses/MIT-MOCHA.txt`.

## JLayer

- Project: JLayer, the MP3 decoder by JavaZoom
- Version: 1.0.1, Maven `javazoom:jlayer:1.0.1`
  (jar SHA-1 `2bfef7a5a4c9af2184ff74b460b6d7d24349b98a`)
- Source: <http://www.javazoom.net/javalayer/javalayer.html>
- License: GNU LGPL, version 2 or later; the 2.1 text is included
  (the release's pom names the GNU Lesser General Public License and links
  <http://www.gnu.org/copyleft/lesser.html>)
- Local use: decodes the player's own MP3 files for the Resolve music
  setting. The jar is shipped unmodified, as a separate library inside the mod
  jar (jar-in-jar), so it can be replaced by another build of the same
  library. The copy the build uses is in `libs/maven/javazoom/jlayer/1.0.1/`.

The complete LGPL 2.1 text is in `licenses/LGPL-2.1.txt`.

## React Native

- Project: React Native
- Revision: `c20070f10458d48d6ac1eaac49e681e932bfb9fd`
  (v0.59.10)
- Source:
  <https://github.com/facebook/react-native/blob/c20070f10458d48d6ac1eaac49e681e932bfb9fd/Libraries/Animated/src/Easing.js>
- License: MIT
- Copyright: Facebook, Inc. and its affiliates
- Local use: easing functions adapted for Gecko-based entity animations

The complete MIT text is in `licenses/MIT-REACT-NATIVE.txt`.

## Better Combat

- Project: Better Combat by Zsolt Molnar
- Revision: `f3cd35d0b26a1a029fbfb577999391f6e530bfef`
- Source: <https://github.com/ZsoltMolnarrr/BetterCombat/tree/f3cd35d0b26a1a029fbfb577999391f6e530bfef>
- License at that revision: GNU GPL version 3
- Local use: oriented bounding-box implementation, adapted for this project

The fixed historical revision is intentional. A later Better Combat revision
uses different licensing; this project relies only on the GPL-licensed
revision identified above. The complete GPLv3 text is in `LICENSE`.

## Lithium

- Project: Lithium
- Revision: `0fe3cfd526300d11f72f2a00dcb0dc09d847d500`
- Source: <https://github.com/CaffeineMC/lithium/tree/0fe3cfd526300d11f72f2a00dcb0dc09d847d500>
- License: GNU Lesser General Public License version 3
- Relevant authors recorded upstream: JellySquid and 2No2Name
- Local use: adapted explosion block-raycast logic

The complete LGPLv3 text is in `licenses/LGPL-3.0.txt`.

## Blockbench

- Project: Blockbench by JannisX11 and contributors
- Revision: `368efc7c8275d11fac355efa90720ebcd850f3b8`
- Source: <https://github.com/JannisX11/blockbench/tree/368efc7c8275d11fac355efa90720ebcd850f3b8>
- License: GNU GPL version 3 or later
- Local use: mesh intersection/vertex helper logic

For this combined work the GPL version 3 option is used; its text is in
`LICENSE`.

## three.js

- Project: three.js
- Revision: `8540d9f9a6818db6879d8a92abe162ea7efa3475`
- Source: <https://github.com/mrdoob/three.js/tree/8540d9f9a6818db6879d8a92abe162ea7efa3475>
- License: MIT
- Copyright: 2010-2025 three.js authors
- Local use: line/segment mathematics adapted for mesh helpers

The complete MIT text is in `licenses/MIT-THREEJS.txt`.

## PneumaticCraft: Repressurized

- Project: PneumaticCraft: Repressurized by Team Pneumatic/desht
- Revision: `9f722043d49d248222e0117a7eea6afef75af069`
- Source: <https://github.com/TeamPneumatic/pnc-repressurized/tree/9f722043d49d248222e0117a7eea6afef75af069>
- License: GNU GPL version 3 or later
- Local use: particle render-type behavior adapted for Hamon aura particles

For this combined work the GPL version 3 option is used; its text is in
`LICENSE`.

## Design reference: Roundabout

- Project: Roundabout by Hydraheads, read at `2d413436`
- Source: <https://github.com/Hydraheads/RoundaboutMod>
- Local use: the idea of which values of each Stand a server can tune (its damage, cooldowns, stamina costs, block
  breaking and its own special values) informed the settings screen's Stands page (2026-11-10). Design only: no
  Roundabout code, text or asset is used; the names, code and text are this project's own.
- Local use: the design of The World's oxygen tank (a reserve used under water before the user's own air, that gives
  his air back and refills out of the water while the Stand is out, shown above the air bar) informed the Stand oxygen
  reserve (`StandOxygenTanks`, `StandOxygenTank`, 2026-11-26). Design reference to Roundabout (Hydraheads/RoundaboutMod,
  Roundabout License v1.2); the code is written for this project, and no Roundabout code, text or asset is used.

## Design reference: RuOK

- Project: RuOK Mod 1.7.4 by MCTeamPotato and Awei (GPL version 3)
- Local use: the interaction of its HUD position editor (the live world behind a transparent screen, dragging a
  stand-in for each HUD item, and keeping items on the screen both while dragging and when drawing) informed the HUD
  layout editor (`HudLayoutScreen`, `HudLayoutEditScreen`, 2026-12-12). Design only: no RuOK code, text or asset is
  used; the code and text are this project's own.

## Independently rewritten prior-art path

The Crazy Diamond translucent block-preview renderer was rewritten on
2026-07-26 using Minecraft/NeoForge rendering APIs. The current implementation
does not include Patchouli code. Patchouli is therefore not a component of the
published source and its CC BY-NC-SA license is not applied to this repository.

These notices supplement, and do not replace, copyright and license notices in
individual source files.
