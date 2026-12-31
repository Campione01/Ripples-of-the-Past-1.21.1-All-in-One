# Asset Provenance and Publication Scope

The Molang interpreter used by animations lives in `src/main/java/rotp/core/libs/mocha`.
See [the Mocha notice](THIRD_PARTY_NOTICES.md#mocha) for its revision and licence.

## Retained assets

The retained models, animations, textures, sprites, structures, language files,
data files, sound effects, and voice assets were inherited from the two
upstream Ripples of the Past repositories or were developed in this independent
working tree.

Known upstream asset contributors are:

- Yujin
- WhiteMind
- August_dr
- KWiNTA
- iIIiBlackiIIi
- Motvik

Detailed contribution roles are preserved in [NOTICE.md](NOTICE.md).
Campione01 does not claim original authorship of inherited upstream assets.

## Stand Aura FX shader source

The `stand_aura_composite` shader is a Minecraft 1.21.1/GLSL 150 adaptation
of the GPLv3 StandAuraFx shader by KINnaoinza, fixed at revision
`6f36008b37bc7165a8c1fd594b246923557dc417`:
<https://github.com/KINnao087/StandAuraFx/tree/6f36008b37bc7165a8c1fd594b246923557dc417>.
The adaptation retains the upstream SDF/noise/color algorithm and moves
framebuffer ownership into ROTP's existing exact-entity mask compositor.

<!-- SOUL-REAL -->
## Realistic soul clouds shader source

The shaders of the realistic look of the golden ascension and of the soul
descent are our own code, written for this port; no shader pack's or other
third-party shader code is used. They follow these published techniques:

- Schneider and Vos, "The Real-Time Volumetric Cloudscapes of Horizon: Zero
  Dawn" (SIGGRAPH 2015) and Schneider, "Nubis: Authoring Real-Time Volumetric
  Cloudscapes with the Decima Engine" (SIGGRAPH 2017): Perlin-Worley noise,
  the height profile and the erosion by inverted Worley noise;
- Schneider, "Nubis, Evolved" (SIGGRAPH 2022) and "Nubis Cubed" (SIGGRAPH
  2023): the cloud held as a dimensional profile;
- Hillaire, "Physically Based Sky, Atmosphere and Cloud Rendering in
  Frostbite" (SIGGRAPH 2016): the analytic integration of each march step;
- Wrenninge, Kulla and Lundqvist, "Oz: The Great and Volumetric" (SIGGRAPH
  2013 talk): the octaves of multiple scattering;
- Karis, "High Quality Temporal Supersampling" (SIGGRAPH 2014): the time
  blend with the history held inside the neighbourhood;
- Kopf, Cohen, Lischinski and Uyttendaele, "Joint Bilateral Upsampling"
  (SIGGRAPH 2007): the volume layer brought up to the frame by depth;
- Ulichney, "The void-and-cluster method for dither array generation" (SPIE
  1993): the blue noise that jitters the march.

| Path under `src/main/resources/assets/jojo_ripples/shaders/soul_real/` | Source |
| --- | --- |
| `fullscreen.vsh` | our own code: one triangle over the target |
| `shape.fsh`, `light.fsh` | our own code: the shape grid and the light grid round each soul (Schneider and Vos; Schneider) |
| `volume.fsh`, `include/soul_cloud.glsl`, `include/soul_shape.glsl`, `include/soul_noise.glsl` | our own code: the clouds' march, shape, noise and lights, and a descent's flash at the landing (Schneider and Vos; Schneider; Hillaire; Wrenninge, Kulla and Lundqvist; Ulichney) |
| `resolve.fsh` | our own code: the time blend of the volume layer, weight 0.65 (Karis) |
| `prefilter.fsh`, `blur.fsh`, `composite.fsh`, `include/soul_common.glsl`, `include/soul_lines.glsl`, `include/soul_tone.glsl` | our own code: the bloom, the filaments, the tone curve and the composite over the frame (Kopf et al.) |

The noise volume and the blue-noise tile ship as no file: `SoulRealNoise`
bakes them in the game, a port of the lane tool `tools/real_noise.py` that
gives the same bytes (checked by `SoulRealSmokeTest`).
<!-- end SOUL-REAL -->

## Soul light under a shader pack

`shaders/core/soul_light_late.json`, `.vsh` and `.fsh` under
`src/main/resources/assets/jojo_ripples/` are our own code: the golden
ascension's pixel light drawn after a shader pack's final image and hidden
behind the scene's depth copies. Its vertex stage passes the colour through as
vanilla's eyes stage does.

## Grab ability icons

The grab icons of Star Platinum, The World and Crazy Diamond
(`stand_skins/<stand>/assets/jojo_ripples/textures/ability/grab.png`) adapt
the grab icon of the GPLv3 RotP Echoes add-on for 1.21.1 by Grasshopper and
Day_GeE: its zombie is kept, and the gripping arm is redrawn with each Stand's
arm from its own punch icon.

Their release icons
(`stand_skins/<stand>/assets/jojo_ripples/textures/ability/stand_grab_release.png`)
are pixel art drawn for this port on the same grab icon: the same forearm,
pulled back, ends in an open hand drawn in the colours of the Stand's own
punch icon, and the same zombie drops below it under three fall lines. The
parts of the zombie that the gripping hand hides in the grab icon (its collar
and hanging arm) are taken from the release icon of the same Echoes add-on by
Day_GeE. They replace earlier release icons that were not pixel art. The
shared fallback `textures/ability/stand_grab_release.png` is unchanged.

## Deliberately excluded assets

The Git snapshot excludes:

| Path | Reason |
| --- | --- |
| `src/main/resources/User content templates/` | Optional Blockbench and clothes-pack development examples that are not required at runtime. |

The exclusions are implemented in `.gitignore`; the local development copies
are not deleted.

## Historical sound sources

The original 1.16.5 metadata records these sound-effect sources:

- Spybreak001: <https://youtube.com/user/Spybreak001>
- dendy: <https://www.youtube.com/channel/UCfFQSPN-Zxx8jEALchUPpPw>
- Folzy SFX Sound Design
- Supah X:
  <https://www.youtube.com/channel/UCMmaTmRcF9UYb_Kf-wGT1eA/videos>
- JoJo SFX Green Screen & Blue Screen:
  <https://www.youtube.com/channel/UCkxl6FSocj8mHEIJRw5KjYg>
- PassioneSound: <https://www.youtube.com/@PassioneSound>
- JoJo's Sound Design Discord server

The original metadata identifies voice lines from *Eyes of Heaven* and
*All Star Battle*, sourced through <https://sounds-resource.com/>.

<!-- OFFCLOTH -->
## Clothes (official sources of 2026-11-12)

Taken from the official Ripples of the Past for NeoForge 1.21.1 sources the
owner received on 2026-11-12, with the owner's permission to use official
assets directly:

| Path | Source and author |
| --- | --- |
| `assets/jojo_rotp_clothes/geo/clothes/jotaro_p3_anime.geo.json` | official `geo_rotp/clothes/jotaro_p3_anime.geo.json`, model by Motvik (moved to this port's `geo` path) |
| `assets/jojo_ripples/textures/gui/container/clothes/inventory_clothes.png` | official clothes screen texture, 12 pixels taller for the character's name |
| `data/jojo_ripples/ripples_clothes/character/*.json` (60 added files) | official character files; Stand ids mapped to this port's core and add-ons |
| `data/jojo_ripples/ripples_clothes/clothes/jotaro_p3_{anime,manga}.json` | official files with `"authors": "Motvik"` |
| `assets/jojo_rotp_clothes/lang/{en_us,ru_ru}.json` character names | official; `josefumi.short` corrected to "Josefumi" |
| `assets/jojo_rotp_clothes/lang/{de_de,es_es,fr_fr,ja_jp,ko_kr,uk_ua,zh_cn,zh_tw}.json` | written for this port |

<!-- OFFVOICE -->
## Voice packs (official sources of 2026-11-12)

Taken from the official Ripples of the Past for NeoForge 1.21.1 sources the
owner received on 2026-11-12:

| Path | Source |
| --- | --- |
| `assets/jojo_ripples/sounds/stand_user/jotaro_yare_yare_{1,2,3,4}.ogg` | official clips, unchanged |
| `assets/jojo_ripples/sounds/stand_user/jotaro_yare_yare_daze_{1,2,3}.ogg` | official clips, unchanged |
| `assets/jojo_ripples/sounds/hamon_user/joseph_scream_shooting.ogg` | official clip, unchanged |
| `assets/jojo_ripples/voicelines/{jotaro_p3,josuke4,joseph_p2}/data.json` | official files, unchanged |
| `assets/jojo_ripples/voicelines/{jotaro_p3,josuke4,joseph_p2}/sounds.json` | official files; subtitles point to this port's existing keys, and `vl_time_stop` is limited to Star Platinum |
| `jojo_ripples.subtitle.{star_finger,yare_yare,yare_yare_daze}` (en_us, zh_cn, zh_tw) | written for this port |

<!-- OFFMENUS -->
## HUD and menus (official sources of 2026-11-12)

Taken unchanged from the official Ripples of the Past for NeoForge 1.21.1
sources the owner received on 2026-11-12, with the owner's permission to use
official assets directly:

| Path | Source and author |
| --- | --- |
| `assets/jojo_ripples/textures/hud/stand_resolve/stand_resolve_{stages_h,stage_[1-4]_h,stage_unlocked[1-4]_h,lvl_[1-4]_h}.png` (13 files) | official `textures/hud/stand_resolve/`, same names; the vertical and `_tph` files the official never draws were not taken |
| `assets/jojo_ripples/textures/gui/container/cartography_table2.png`, `cartography_table2_name_field.png` | official explorer map table screen |
| `assets/jojo_ripples/textures/gui/cartography_vanilla.png`, `cartography_explorer.png` | official cartography table mode icons |
| `assets/jojo_ripples/textures/map/decorations/hamon_temple.png` | official hamon temple map icon |

<!-- lane OFFART (R772.1) -->
## Official Stand art of 2026-11-12

These files follow the official 1.21.1 port by StandoByte and its asset
contributors, as in the archive of its resources received on 2026-11-12, in
place of the `1a681255` baseline:

| Path under `src/main/resources/assets/jojo_ripples/stand_skins/` | What was taken |
| --- | --- |
| `the_world/assets/jojo_ripples/geo/the_world.geo.json` | The elbow cubes of `left_arm_bend` and `right_arm_bend`; the rest of the model kept this tree's changes until "Official Stand models of 2026-12-16" below took the whole file. |
| `gold_experience/assets/jojo_ripples/geo/gold_experience.geo.json` | The elbow cubes of `left_arm_bend` and `right_arm_bend`; the rest of the model kept this tree's changes until "Official Stand models of 2026-12-16" below took the whole file. |
| `star_platinum/assets/jojo_ripples/textures/ability/heavy_charged.png` | The charged heavy punch icon, unchanged. |
| `crazy_diamond/assets/jojo_ripples/textures/ability/heavy_charged.png` | The charged heavy punch icon, unchanged. |
| `{star_platinum,the_world,crazy_diamond,gold_experience}/assets/jojo_ripples/sounds.json` | The `stand_punch_heavy_charged` entry: the charged heavy punch lands with the Stand's own heavy punch sounds. |
| `crazy_diamond/assets/jojo_ripples/animations/crazy_diamond.animation.json` | The `idle`, `summon2` and `barrage` clips, unchanged. |
| `crazy_diamond/assets/jojo_ripples/geo/crazy_diamond.geo.json` and `textures/entity/crazy_diamond.png` | The model and its texture, unchanged; the helmet's top is a polygon mesh, kept at the maintainer's choice. |
| `{magicians_red,silver_chariot}/assets/jojo_ripples/geo/*.geo.json` and `textures/entity/*.png` | The models with their UV edits and the repainted textures, unchanged. |
| `*/assets/jojo_ripples/textures/stand_icon.png` and `textures/ability/manual_control.png` (all seven Stands) | The Stand icons, unchanged; the manual control icon is the same image. |
| `the_world/assets/jojo_ripples/animations/the_world.animation.json` | The `time_stop` clip's bones; its timeline markers are this tree's. |
<!-- end lane OFFART -->

<!-- lane OFFICIAL-MODELS (R775) -->
## Official Stand models of 2026-12-16

Where a core Stand's model or texture differed from the official Ripples of the
Past for NeoForge 1.21.1 port, the official file is now the default (owner,
2026-12-16). Taken unchanged, byte for byte, from StandoByte's repository at
commit `58a8a215e85823a12966e75db352fb0167109c15` (branch `1.21.1`, 2026-12-03),
with the owner's permission to use official assets directly. The git blob
hashes are pinned in `OfficialStandModelsSmokeTest`.

| Path under `src/main/resources/assets/jojo_ripples/stand_skins/` | Official blob | What changed against this tree's file |
| --- | --- | --- |
| `the_world/assets/jojo_ripples/geo/the_world.geo.json` | `85d80c6d` | The `inflate` of the second cube of `torso_lower` and of `torso_no_arms`: 0.1, not 0.14. |
| `gold_experience/assets/jojo_ripples/geo/gold_experience.geo.json` | `e30f40e9` | No `inflate` on the second wing cube of `left_wing`, the third of `right_wing` and the cubes of `loincloth`, `loincloth_left` and `loincloth_right`; this tree had 0.04. |
| `star_platinum/assets/jojo_ripples/geo/star_platinum.geo.json` | `1aa3f526` | White space only. |
| `hierophant_green/assets/jojo_ripples/geo/hierophant_green.geo.json` | `c25930f8` | The `uv` of the fourth `head_rot` cube, the down face of the first `torso_no_arms` cube and the up face of the first `torso_lower` cube, which this tree had switched off. |
| `hierophant_green/assets/jojo_ripples/textures/entity/hierophant_green.png` | `01f8177f` | 541 pixels, in the head area and the two torso faces the model now draws. |
| `crazy_diamond/assets/jojo_ripples/geo/block_bullet.geo.json` | `ece31fba` | The two halves' pivots and the right half's box (the official's is the narrower one). |
| `crazy_diamond/assets/jojo_ripples/geo/blood_cutter.geo.json` | `9e8043c6` | The cutter's cube sits on the root bone, which the renderer lifts by half the entity's height as the official one does, in place of this tree's bone `cutter`. |
| `assets/jojo_ripples/geo/{block_bullet,blood_cutter}.geo.json` (outside the skins) | same two files | The fallback copies of an entity with no skin follow Crazy Diamond's two files. |

Already the official files, unchanged: Crazy Diamond's, Magician's Red's and
Silver Chariot's models and textures, and the textures of The World, Gold
Experience and Star Platinum.

Hierophant Green's earlier model and texture, which were the default until then,
stay as the optional skin `hierophant_green_r775` (`stand_skins/hierophant_green_r775/`:
`skin.json`, `geo/hierophant_green.geo.json`, `textures/entity/hierophant_green.png`,
this tree's files, unchanged); the skin takes the rest (animations, glow layer, icons,
sounds) from the default skin.
<!-- end lane OFFICIAL-MODELS -->

<!-- OFFPOSES -->
## JoJo poses (official sources of 2026-11-12)

Taken from the official Ripples of the Past for NeoForge 1.21.1 sources the
owner received on 2026-11-12, with the owner's permission to use official
assets directly:

| Path | Source |
| --- | --- |
| `assets/jojo_rotp_clothes/jojo_pose/jotaro_p3/animation.json` | official file, unchanged |
| `assets/jojo_rotp_clothes/jojo_pose/jotaro_p3/data.json` | official file without the cap pose's `voice_line` (moved to the voice pack below) |
| `assets/jojo_rotp_clothes/voicelines/jotaro_p3/{data,sounds}.json` | the official cap pose's two lines and clips, as a voice pack under the trigger `vl_jojo_pose/jotaro_p3/cap`; subtitles point to this port's existing keys |
| `assets/jojo_ripples/textures/gui/sprites/widget/pose_slot.png`, `pose_slot_selection.png` | official pose list slot sprites, unchanged |
<!-- end OFFPOSES -->

<!-- lane HUD-V1 (R775) -->
## Classic HUD (official 1.21.1 port at 47ca1ce1)

The classic UI style shows the official Ripples of the Past for NeoForge 1.21.1
port's HUD (owner, 2026-12-16). Taken unchanged from StandoByte's repository at
commit `47ca1ce16aea68dff286756f6d47aba40f8235c7`, with the owner's permission to
use official assets directly:

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/hud/bars/bar_{horizontal,horizontal_mini,vertical,vertical_mini}_{empty,fill,stamina,scale}.png` (16 files) | official files of the same names, unchanged (202 x 8, 152 x 5, 8 x 102, 5 x 77); they replace the R773 files below |
| `textures/gui/overlay_hotbar_green.png` | official file of that name, unchanged (512 x 512): the classic skill bar's green slots and selection |
| `textures/gui/experience_bar_stand_{background,progress}.png` | official files of those names, unchanged (182 x 5): the classic Stand exp bar |

## HUD bars, gauges, Resolve, ability wheel and skill frames (R775 new look)

Drawn for this port in R775. The owner first chose design v1 ("均勻冷鋼邊框"); on 2026-12-20 the new look moved to
direction C ("暗金古銅・荒木紋章", antique bronze): an ink outline, basalt rails with bronze end brackets, a dark
translucent trough, fills in four stepped tones. The pixels were set by scripts of lane HUD-P13 from that direction's
binding spec and its reference sprites, mended where a sprite broke the spec (the Resolve kanji keeps the official
strokes). On 2026-12-22 the ability bars, the skill frames and the wheel were drawn anew, each picture a sprite of its own
in the GUI atlas; what a skill slot holds stays as it was, and the abilities' and powers' icons stay the 1.16 files. This
look is the default; the classic look (client setting `uiStyle`) shows the official port's files (see "Classic HUD" above).

Ability wheel and skill frames (R775) — original ROTP pixel art inspired by Iron's Spells 'n Spellbooks (no textures copied or traced)

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/gui/sprites/bars/*.png` (74 files) | drawn for this port: the ability bars' slim rims in four metals (at rest, alert, resolve mode, locked) with the notch of the middle, the troughs, each power's fill with its bright leading edge (the stamina bar's inside is painted by the code, `StaminaPaint`), the emblem at its left end and the forged piece at its right one, Hamon's reserve and the light on the rim in resolve mode; `emblem_*_round` (3), the round emblems of the Spin, Speedwagon and the Ultimate Lifeform; `*_short` for screens under 640 GUI units, `*_156` and `*_164` for the pages of Hamon and the vampire |
| `textures/hud/v1/bars/bar_horizontal_mini_{empty,stamina,scale}.png` | drawn for this port: the 152 x 5 mini bar, its fill and its notches |
| `textures/hud/v1/resolve/kanji_{empty,full}.png` | drawn for this port: the Resolve kanji, 34 x 18: the official 32 x 16 file's own strokes (`textures/hud/stand_resolve_horizontal_full.png`), in two roses (empty) or three reds (full), framed in ink |
| `textures/hud/v1/resolve/{mode_ring,level_strip,pips}.png` | drawn for this port: the Resolve mode ring (40 x 40, no soft pixels, four bronze studs), the level strip (32 x 5 and its notch column) and the four 6 x 6 pip cells (empty, reached once, filled, Resolve mode) |
| `textures/hud/v1/gauges/{stand_exp,soul}.png` | drawn for this port: the 152 x 5 Stand exp and soul gauges in the experience bar's place, each over its fill (grey for the skin's tint; olive gold): the mini bar's housing in ten equal cells |
| `textures/hud/v1/gauges/stand_movement_speed.png` | drawn for this port: the remote Stand's 6 x 16 speed gauge, empty and full, the fill in three steps of cyan blue |
| `textures/hud/v1/gauges/hamon_exercise.png` | drawn for this port: the 92 x 7 Hamon exercise bar and its fill, a file of its own in place of the strip of 1.16's `textures/gui/hamon_window.png`, which the classic look draws; the exercise icons stay 1.16's |
| `textures/gui/frames/slot_frames.png` | drawn for this port: the 18 x 18 paper slots of the control and skill screens with their padlock, and the paper rings drawn again over an icon |
| `textures/gui/sprites/skillbar/*.png` (27 files) | drawn for this port: the skill bar's connected row in stone and, for an add-on's, in platinum with their ends, the slots' frames by state (pressed, held, active, recalled, unusable, locked, chosen, chosen and pressed), the padlock, the lamps, the lower edge's wait and time left, the arrows, the ink round the arrow of a ready Temporary Cancel, and, cut from the official `left_click.png` and `right_click.png`, the grey of the mouse for the arms' mode; the 16 x 16 inside of every slot is the official skill bar's, unchanged |
| `shaders/core/icon_cooling.{json,fsh}` | written for this port: the rows of an ability's icon that its cooldown still holds back, grey and dark |
| (no file) the ability wheel's sectors | painted at run time by `WheelRingArt` from the radii and colours of `WheelRingStyle` |
<!-- end lane HUD-V1 -->

<!-- lane ICONS (R773) -->
## Boy II Man and Mr. President icons (R773 redraw)

The player Boy II Man and Mr. President follow the 1.16.5 add-ons
`rotp_boyiiman` 1.0.0 (MIT) and RotP-MrPresident 1.0 (GPL-3.0) by Gocimenya
and inkegg. The icons first taken over from them were painted or rendered
art: Mr. President's seven were 128 x 128 grey 3D renders, its two effect
icons were those renders shrunk to 18 x 18 in this port, and Boy II Man's
were paintings shrunk to 32 x 32 with half-transparent edges. Under the
owner's rule that the interface keeps ROTP's own pixel art, they were
replaced as follows. "1.16" is the 1.16.5 Ripples of the Past
(`assets/jojo/textures/`); Minecraft's own textures appear in them as in
1.16's action icons.

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `stand_skins/mr_president/assets/jojo_ripples/textures/stand_icon.png` | 1.16's `power/mr_president.png`, unchanged |
| `stand_skins/mr_president/assets/jojo_ripples/textures/ability/mr_president_key.png` | 1.16's `item/mr_president_key.png` at twice its size, otherwise unchanged |
| `stand_skins/mr_president/assets/jojo_ripples/textures/ability/mr_president_shake_key.png` | the same doubled key, with afterimage edges drawn for this port |
| `stand_skins/mr_president/assets/jojo_ripples/textures/ability/mr_president_turtle_form.png` | drawn for this port: Coco Jumbo in the colours of 1.16's `item/turtle_model.png`, with the head of 1.16's key in its shell |
| `stand_skins/mr_president/assets/jojo_ripples/textures/ability/mr_president_{enter_room,kidnap,empty_room,restock}.png` | drawn for this port: the room in 1.16's `block/coco_jumbo_shell.png` (a step lighter or darker per wall) with its gem window in the colours of 1.16's `block/mr_president_exit*.png`, and arrows in the yellows of 1.16's action icons; Minecraft's zombie face (kidnap) and bread (restock) |
| `textures/mob_effect/mr_president_turtle_form.png` | drawn for this port: a small Coco Jumbo |
| `textures/mob_effect/mr_president_key_removed.png` | 1.16's `item/mr_president_key.png`, unchanged, on an 18 x 18 canvas |
| `stand_skins/boy_ii_man/assets/jojo_ripples/textures/stand_icon.png` and `textures/ability/manual_control.png` | drawn for this port after the add-on's model and the colours of its texture; one image, as for the other Stands |
| `stand_skins/boy_ii_man/assets/jojo_ripples/textures/ability/punch.png` | drawn for this port on the outline of the core Stands' punch icons, in the model's colours |
| `stand_skins/boy_ii_man/assets/jojo_ripples/textures/ability/guard.png` | 1.16's `action/stand_entity_block.png`, unchanged: the guard icon of every core Stand |
| `stand_skins/boy_ii_man/assets/jojo_ripples/textures/ability/rps_{challenge,forced_challenge}.png` | 1.16's `particle/rps_{rock,paper,scissors}.png` hands, unchanged, on one icon with a question mark or an exclamation mark drawn for this port |
| `stand_skins/boy_ii_man/assets/jojo_ripples/textures/ability/stolen_ability{,_second,_third}.png` | drawn for this port |

Boy II Man's model and its texture (`geo/boy_ii_man.geo.json`,
`textures/entity/boy_ii_man.png`) remain the add-on's, by inkegg and
Gocimenya, unchanged.
<!-- end lane ICONS -->

<!-- lane TUSK-ICONS (R773 HUD bars) -->
## HUD bars (R773 unified style)

Drawn for this port on 2026-12-03 by a script (`gen_unified.py` of lane
TUSK-ICONS), after the owner chose the textured style of the 0.8.x Tusk bars
for every ROTP bar: a textured frame, a dark bed, light and shade in pixel
blocks, square corners. The rules were taken from those bars by eye; no
pixels were copied from them or from Minecraft's boss bars. Each bar keeps
its own colour and what changes in it: the stamina gradient is read column
by column from the bars it replaces, the grey fills stay grey for the code's
tint, and the scale marks stay where they were. On the owner's word "都縮短" every
long bar takes the mini bar's length: 152 across (stamina, energy, Stand exp, soul)
and 77 up (the vertical bars), with the mini bars' colours and marks.

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/entity/soul/soul_ascension.png` | drawn for this port: the pixel soul ascension's 128 x 128 atlas (the golden clouds, curtains and strands, and the light cells: the glow, the light and its backing, the veil, the filaments), in the five gold tones of the soul's guide, hard pixels with stepped alpha and ordered dither; painted by a script of the soul lane, `make_soul_textures.py`, which draws every cell itself |
| `textures/entity/soul/soul_ascension_glow.png` | drawn for this port: the glow atlas of the same ascension, 128 x 128, holding the cloud, curtain and strand cells again at the same places, premultiplied by their alpha, which the pixel look screens on as the light the clouds give off while they fade; painted by the same script |

The 16 stamina and energy bar files of this style
(`textures/hud/bars/bar_{horizontal,horizontal_mini,vertical,vertical_mini}_{empty,fill,stamina,scale}.png`)
were retired on 2026-12-16: the classic UI style draws the official port's files
of those names (see "Classic HUD" above), the R775 style its own.
`textures/hud/stand_resolve/stand_resolve_level_strip.png` was retired on 2026-12-20: the classic look draws the
official pips, the R775 look its own strip under `textures/hud/v1/resolve/`.
`textures/hud/soul_bar_{background,progress}.png` were retired on 2026-12-20: the classic look draws 1.16's strip in
`textures/gui/additional.png`, the R775 look its own gauge under `textures/hud/v1/gauges/`.
`textures/hud/bars/stand_exp_bar_{background,progress}.png` were retired on 2026-12-20: the classic look draws the
official port's Stand exp bar (see "Classic HUD" above), the R775 look its own gauge under `textures/hud/v1/gauges/`.
<!-- end lane TUSK-ICONS -->

<!-- lane HUD-EDITOR (R775) -->
## Hamon window kit (R775)

The play screens' window is the 1.16.5 Ripples of the Past Hamon window in the
colours of the player's Stand. These 1.16.5 core files are used unchanged; the
game tints and grains them as it draws:

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/gui/hamon_window.png`, `textures/gui/hamon_window_2.png` | 1.16.5 core, same names, unchanged |
| `textures/gui/vanilla/screen_tabs.png` | 1.16.5 core `textures/gui/screen_tabs.png`, unchanged |
| `textures/gui/advancements/jojo.png` | 1.16.5 core, unchanged: the inside of the 1.16 window |

Drawn for this port on 2026-12-13 by a script of lane HUD-EDITOR, after the
concept sheet the owner approved; no other mod's pixels were copied:

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/gui/hamon_kit/pattern/{quilt,spots,stars,stripes,rain,tiles,waves,leather,cloth,stone,slate,jade}.png` (12 files) | quilt: 1.16's `advancements/jojo.png` in grey; the others drawn for this port as grey 16 x 16 tiles |
| `textures/gui/hamon_kit/bar_fill.png` | the full and part fills of 1.16's `hamon_window.png` long bar (at 1, 234 and 1, 239) in grey |
| `textures/gui/hamon_kit/slot_hover.png` | the hover ring of 1.16's `hamon_window_2.png` (at 26, 0) in white, its alpha unchanged |
| `ui_themes/gold_experience.json` | written for this port: Gold Experience's window in leather |
| `textures/gui/hamon_kit/silhouette.png` | drawn for this port: a grey four-legged shape, Choose Lifeform's slot for a creature with no model, icon or spawn egg |

The kit also draws Minecraft's own `widget/scroller` sprite, which this mod
does not ship.

## Rock-Paper-Scissors window (R775)

The Rock-Paper-Scissors match is drawn in its 1.16.5 window again, from the
1.16.5 core file, unchanged:

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/gui/rock_paper_scissors.png` | 1.16.5 core `assets/jojo/textures/gui/rock_paper_scissors.png`, unchanged (256 x 256, SHA-256 80da8e85...62619d1) |
<!-- end lane HUD-EDITOR -->

<!-- lane CORE-UI classic (R775) -->
## Classic look (official 0.4)

The classic look (`uiStyle` CLASSIC) draws the screens the official Ripples of
the Past for NeoForge 1.21.1 also has as its version 0.4 draws them (StandoByte,
commit 47ca1ce1), with the owner's permission to use official assets directly.
Textures it needs that differ from this port's are taken unchanged and kept
beside this port's own:

| Path under `src/main/resources/assets/jojo_ripples/` | Source |
| --- | --- |
| `textures/gui/classic/container/clothes/clothes_button.png` | official `textures/gui/container/clothes/clothes_button.png`, unchanged (16 x 16, SHA-256 4c52a4d2...7325ffca) |
| `textures/gui/classic/container/clothes/clothes_button_hovered.png` | official `textures/gui/container/clothes/clothes_button_hovered.png`, unchanged (16 x 16, SHA-256 463b454a...168f047c) |
| `stand_skins/the_world/skin.json` `color` | official `stand_skins/the_world/skin.json`: the named colours, `text_white_bg` among them |
| `textures/gui/classic/sprites/widget/toggle_switch_h_on.png` | official `textures/gui/sprites/widget/toggle_switch_h_on.png`, unchanged (32 x 16) |
| `textures/gui/classic/sprites/widget/toggle_switch_h_off.png` | official `textures/gui/sprites/widget/toggle_switch_h_off.png`, unchanged (32 x 16) |
| `textures/gui/classic/sprites/widget/toggle_switch_h_on_hovered.png` | official `textures/gui/sprites/widget/toggle_switch_h_on_hovered.png`, unchanged (32 x 16) |
| `textures/gui/classic/sprites/widget/toggle_switch_h_off_hovered.png` | official `textures/gui/sprites/widget/toggle_switch_h_off_hovered.png`, unchanged (32 x 16) |
| `textures/gui/classic/sprites/widget/toggle_switch_h_on_inactive.png` | official `textures/gui/sprites/widget/toggle_switch_h_on_inactive.png`, unchanged (32 x 16) |
| `textures/gui/classic/sprites/widget/toggle_switch_h_off_inactive.png` | official `textures/gui/sprites/widget/toggle_switch_h_off_inactive.png`, unchanged (32 x 16) |
| `textures/gui/classic/sprites/widget/visibility_toggle_on.png` | official `textures/gui/sprites/widget/visibility_toggle_on.png`, unchanged (10 x 10) |
| `textures/gui/classic/sprites/widget/visibility_toggle_off.png` | official `textures/gui/sprites/widget/visibility_toggle_off.png`, unchanged (10 x 10) |
| `textures/gui/classic/sprites/widget/visibility_toggle_on_hovered.png` | official `textures/gui/sprites/widget/visibility_toggle_on_hovered.png`, unchanged (10 x 10) |
| `textures/gui/classic/sprites/widget/visibility_toggle_off_hovered.png` | official `textures/gui/sprites/widget/visibility_toggle_off_hovered.png`, unchanged (10 x 10) |
| `textures/gui/classic/sprites/settings/stands_break_blocks.png` | official `textures/gui/sprites/settings/stands_break_blocks.png`, unchanged (16 x 16) |
| `textures/gui/classic/sprites/settings/stand_pick_up_items.png` | official `textures/gui/sprites/settings/stand_pick_up_items.png`, unchanged (16 x 16) |
| `textures/gui/classic/sprites/settings/stand_range_max.png` | official `textures/gui/sprites/settings/stand_range_max.png`, unchanged (16 x 16) |
| `textures/gui/classic/sprites/settings/stand_range_effective.png` | official `textures/gui/sprites/settings/stand_range_effective.png`, unchanged (16 x 16) |
| `textures/gui/classic/sprites/hud_switch_disabled.png` | official `textures/gui/sprites/hud_switch_disabled.png`, unchanged (20 x 20) |
| `textures/gui/classic/stand_toggles.png` | official `textures/gui/stand_toggles.png` (Stand toggles tab icon), unchanged (16 x 16) |
| `textures/gui/classic/stand_skills.png` | official `textures/gui/stand_skills.png` (Stand skills tab icon), unchanged (16 x 16) |
| `textures/gui/classic/container/creative_stands.png` | official `textures/gui/container/creative_stands.png` (creative tab section band), unchanged (256 x 32) |
| `textures/gui/classic/container/creative_clothes.png` | official `textures/gui/container/creative_clothes.png` (creative tab section band, the same pixels), unchanged (256 x 32) |

The SHA-256 of each file above is checked by `ClassicLookSmokeTest` (`src/test/java/rotp/core/client/ui/`).
<!-- end lane CORE-UI classic -->

<!-- CLASSICSETTINGS -->
## Classic settings screen (official commit 47ca1ce1)

Taken unchanged from the official Ripples of the Past for NeoForge 1.21.1
sources at commit `47ca1ce1`, with the owner's permission to use official
assets directly:

| Path under `src/main/resources/assets/jojo_ripples/textures/gui/sprites/` | Source |
| --- | --- |
| `widget/button_blue.png`, `widget/button_blue.png.mcmeta`, `widget/button_blue_highlighted.png`, `widget/button_blue_highlighted.png.mcmeta` | official selected-tab and selected-Stand button sprites, unchanged (the `.mcmeta` text with LF line ends) |
| `widget/button_pressable.png`, `button_pressable_disabled.png`, `button_pressable_highlighted.png`, `button_pressable_selected.png` | official mod column button sprites, unchanged |
| `settings/stand_disc.png`, `settings/stand_stamina.png`, `settings/stands_break_blocks.png`, `settings/vampire_glowing_eyes.png` | official setting row icons, unchanged; `ability_selection_wheel.png` and `stand_aim_marker.png` were already here, identical |
<!-- end CLASSICSETTINGS -->
