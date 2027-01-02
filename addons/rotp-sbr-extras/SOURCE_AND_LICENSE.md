# RotP SBR Extras (`rotp_sbr_extras`): source and license

## Public release

- Module: `rotp-sbr-extras`, mod id `rotp_sbr_extras`, version `0.1.1`.
- Origin: this project's own add-on, written by Campione01 for NeoForge 1.21.1 (work dated 2026-12-12 to 2027-01-01); it is not a port of a 1.16.5 add-on.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The record below is the one kept with the module; local file-system paths in it were reduced to file names, and links into the private workspace to their titles.

## RotP SBR Extras

### Code and game data

Based on the design of ROTP Steel Ball Run Addon (sbraddon 0.1.2, ripples_balls,
F13wrEII). Copyright the ROTP Steel Ball Run Addon authors. Credit to Weever
(Weever1337), TiltoZavrium (HK47Bit), MakutaZeml, DikiyTechies, StandoByte and
the sbraddon team. Code, build scripts and gameplay data are under GNU GPL v3
(GPL-3.0-only). The shared configuration and synchronization code is new.

### Visual assets and structures

The models, textures and motion clips are our own; the sbraddon team's were a
reference for the design. Where a section below names a file under
assets/ripples_balls, it is the one we looked at. Thanks to the team. The code license does not cover
artwork, translations, sound recordings or structure templates.

### Audio and voices

Rights remain with
their original holders. Record the source game for each event and file as
features land. Mark any unconfirmed origin explicitly.

| Feature | Event / file and original game |
| --- | --- |
| Camps | None added |
| Guns and enchantments | None added. Source game for the donor recordings unconfirmed |
| Explosives | None added |
| Cigarettes | None added |
| Teddy bear | None added |
| Mount slots | None added |
| Number plates | None added |
| Clothing and tack | None added |

### Camps

World generation, resident behavior and the seven chest tables adapt the
sbraddon team's 0.1.2 jojoimpl/camp and data/ripples_balls resources under
GPL v3. The four rebuilt templates credit the same team's camp designs.
They omit the teacher, equip the bandits, repair the fences and footprint,
add a signal fire, rail, irrigation and lighting, and refine the ruins.
Processor lists vary the canvas and ground and blend snowy ruin edges.
The jump sound is Minecraft's built-in horse jump. No audio files are bundled.

### X2 guns and enchantments

This entry supersedes the empty gun row above. The sbraddon 0.1.2 team credited
above supplied the gameplay reference in ripples_balls/item/guns, GunInput,
the gun fire packet and data/ripples_balls/enchantment. The port is GPL-3.0-only.
It uses the core TommyGunItem ammo API and TommyGunBulletEntity. The table
bindings, live supply checks, Fast Reload effect, projectile notification and
outpost draw are implemented here.

#### Adapted visual assets

Source under assets/ripples_balls for revolver, shotgun and winchester_rifle:
geo_rotp/misc/<id>.geo.json, textures/item/<id>.png and <id>_sprite.png.
The original shapes were rebuilt for Minecraft item JSON with hand-centered
pivots and a separate 16 by 16 GUI sprite. The three models went from 27, 37
and 25 boxes to 15, 18 and 18. New texture atlases use stepped highlights,
dark lower edges and star inlays. Pearl and silver, cherry and dark steel,
and brass and blue-green distinguish the three silhouettes. Both hands use
new transforms. GunPoses calculates lift, recovery, support-arm movement
and reload transitions from the synchronized stack instead of playing the
source animation clips. No original textures or animation files ship.

#### Sound sources

The 19 OGG files in sounds/gun are unchanged
from assets/ripples_balls/sounds/gun. The supplied project guidance identifies
JoJo's Bizarre Adventure: All-Star Battle, All-Star Battle R and Eyes of Heaven
as sources for the pack overall. The exact original game for each recording
below is unconfirmed. Neither the supplied credits nor the Vorbis comments
identify individual games. The original rights holders retain audio rights.

| Event | Source file or reference | Original game |
| --- | --- | --- |
| gun_shot | jojo_ripples:bearing_shot_1 through _4 | Core resource, original game unconfirmed |
| gun_no_ammo | jojo_ripples:tommy_gun_trigger | Core resource, original game unconfirmed |
| gun_reload | minecraft:item/crossbow/loading_end | Minecraft Java Edition |
| revolver_shot | revolver_shot1.ogg through revolver_shot6.ogg | Unconfirmed |
| revolver_no_ammo | revolver_no_ammo.ogg | Unconfirmed |
| revolver_reload | revolver_reload_open.ogg | Unconfirmed |
| revolver_round_load | revolver_round1.ogg through revolver_round3.ogg | Unconfirmed |
| revolver_reload_close | revolver_reload_close.ogg | Unconfirmed |
| shotgun_shot | shotgun_shot.ogg | Unconfirmed |
| shotgun_no_ammo | shotgun_no_ammo.ogg | Unconfirmed |
| shotgun_reload | shell_load.ogg | Unconfirmed |
| winchester_shot | winchester_shot1.ogg and winchester_shot2.ogg | Unconfirmed |
| winchester_no_ammo | winchester_no_ammo.ogg | Unconfirmed |
| winchester_reload | winchester_lever.ogg | Unconfirmed |
| winchester_round_load | shell_load.ogg | Unconfirmed |

#### X2 visual revision, 2026-12-12

This revision supersedes the visual palette and box counts above. The three
handheld models now use 12, 15 and 15 cuboids in item order. Flat blocks of
colour replace reflective strips, surface patterns and decorative inlays.
Both the 64 by 64 atlases and the redrawn 16 by 16 icons use swatches from
Minecraft Java Edition 1.21.1. Wood uses dark oak and spruce planks. Metal
uses iron sword, iron ingot, anvil and hopper colours. The faces use about
two texels per model unit. Original Minecraft texture files are not bundled.
Both hands keep the previous pose transforms.

#### X2 visual follow-up, G-1 to G-3

The new item textures adapt the previous dark oak, spruce and iron swatches.
The two long items now have distinct inventory silhouettes. The shotgun
uses twin grey ridges and walnut. The Winchester uses a small matte antique
brass block and warmer wood. The revolver keeps its sprite and gains two
dark slots on each side of the drum. The original 12, 15 and 15 cuboids,
UV rectangles, first-person transforms and standard item glint are unchanged.
Only the two long models use revised third-person hand transforms.

### Explosives (X3)

The sbraddon team credited above provided the 0.1.2 item, component, projectile,
equipment and recipe designs. The six recipes and matching advancements derive
from data/ripples_balls, with our namespace and live supply serializers. The
ordinary explosion classification is separate from Stand damage. The optional
dinosaur integration uses core creature ownership and the existing equipment
sync. No other add-on is required.

The visual references are assets/ripples_balls/models/item and textures/item
(explosive, explosive_bunch, kamikaze_belt, detonator, detonator_activated and
layer/kamikaze_belt). The five 16 by 16 sprites keep the donor's red
silhouettes, with brick-red faces, dark outlines and a small muted violet end
on the remote. The pressed button changes height. The worn layer uses one texel
per unit on a 32 by 16 sheet. Four leather strips, four paired packs and a
single iron clasp form a hollow nine-box waist accessory. A painted groove
separates the paired sticks. The belly mount on the winged rig keeps the
packs above and below the body. Both hands retain the donor-inspired item
silhouettes with their own display transforms.

Audio uses Minecraft Java Edition's built-in TNT_PRIMED, STONE_BUTTON_CLICK_ON,
STONE_BUTTON_CLICK_OFF, generic armor equip and explosion sounds. No recordings
or custom sound events were added.

### X4 cigarettes

Gameplay and data adapt the sbraddon 0.1.2 team's CigaretteItem,
CigarettePackItem, CigaretteArmPose, the cigarette and cigarette_pack
recipes and their recipe advancements (GPL v3, credits above). The port uses
NeoForge item components and a temporary synced player attachment. The
optional smoke trail and mouth-layer integration are new.

After assets/ripples_balls/models/item/cigarette*.json and
textures/item/cigarette*.png, the 25 count models share two atlases of our
own. Each stick is a single cuboid with matte paper and an ochre filter.
The eight-piece open carton keeps the donor's red wrapper, two-tone square
mark and two rows of sticks. Its lowered front shows the contents. Each
count has a separate 16 by 16 inventory sprite. The icons of 5 to 8
cigarettes, the pack icons and the pack texture were typed pixel by pixel
for this port. The seven-tick hand motion
keeps the stick close to the palm until the filter meets the mouth.
The synced exhale and optional trail use small clusters of world-lit
Minecraft smoke particles.

Audio uses Minecraft's flint and steel, fire extinguish, bundle insert and
bundle remove-one events. No recordings or voices were copied.

### Kuma-chan

The sleep hook follows the sbraddon 0.1.2 team's ServerPlayerMixin and
AddonItems.KUMA_CHAN (GPL v3). The plains house roll is new. The ordinary
villager camp table owns the separate camp roll. No audio is used.

After assets/ripples_balls/geo_rotp/misc/kuma_chan.geo.json and the
matching models/item/kuma_chan.json and textures/item/kuma_chan.png, we
built the seated pink bear as 12 baked cuboids instead of 16. One solid
head replaces overlapping shells. Ear insets and the bib are painted into
the plush instead of using separate planes. The wider ears, offset muzzle,
angled paws and grip transforms keep the outline readable in hand. The new
32 x 32 atlas keeps the donor's pink fur, pale belly and small tongue.
Muted rose blocks and plum shadows define the cloth at one pixel
per model unit. A soft seam runs down the nape and back. The separate
16 x 16 icon has a transparent one-pixel margin and uses the same
palette. The visual asset terms above apply.

### Number plates and race entries

Based on the sbraddon 0.1.2 team's GPL v3 NumberPlate, NumberPlateItem,
NumberPlateRecipe, NumberPlateDyeRecipe and AddonItemsCreativeTab in ripples_balls.
The shaped recipe, dye recipe and saddle advancement use this module's namespace.
The world roster, registration IDs and two-party handover are new.

Visual references under assets/ripples_balls include geo_rotp/misc/{horse,camel,pig}/number_plate.geo.json,
textures/clothes/{horse,camel,pig}/number_plate.png, models/item/number_plate.json
and textures/item/number_plate.png. Rebuilt the drape with simple cloth folds, matte hems
and a short fit forward of mule panniers. A single 64x32
atlas replaces per-number textures. Separate tinted cloth, panel and pixel
digits retain leading zeros and read left to right on both sides. The item has
a 16x16 icon. All fits use the parent light and the same 3x5 pixel digits.
The 15x11 cloth and 13x7 card match the digit grid, with a top-lit fold and a
single dark hem. Presets use vanilla wool and carpet dyes. Valkyrie uses a cyan
cloth, white card and blue ink. No sound or voice assets were added.

### Poses

The six pose clips in jojo_pose/gyro_zeppeli, jojo_pose/johnny_joestar and
jojo_pose/hot_pants are made by this port, after the way the three stand, aim
and sit in Steel Ball Run. No clip of the sbraddon team is used. The idea of a
pose set for each of the three and the pose IDs (wide_stance, steel_ball, kneel,
thinking, cover_57, character_shit) come from the team's 0.1.2 add-on. An ID
names a pose in the code and does not say which panel it follows. Thanks to the
team. Each set's data.json names the core's character IDs for Gyro, Johnny and
Hot Pants. The core draws the poses on the official player rig.

### Clothing and tack

The idea of the three riding outfits, of the steel balls at Gyro's hips and of
the horse and camel sets comes from the sbraddon team's 0.1.2 add-on, under
the GPL-3.0 grant above. Thanks to the team. The three riding
outfits are shapes and paint of our own, see the last paragraph of this
section. The five sets use the core clothing component and sewing machine. The
add-on supplies the missing camel pieces and a display-only Spin bridge. No
new sound files or voices. Headwear uses the Minecraft equipment sound.

The files we looked at, relative to assets/ripples_balls in F13wrEII:

- geo_rotp/misc/horse/valkyrie.geo.json and textures/clothes/horse.
  Our bridle fits around the eyes, with a stepped crest and a folded blanket
  hem, the saddle pockets inside the plate edges and the wraps split by
  leg. Horse and mule share the fit. Pig has a separate short-body mesh.
- textures/clothes/horse/valkyrie_coat.png and
  textures/clothes/camel/urmds_camel_coat.png. Both coats and the tack are
  painted anew on their vanilla UV layouts, see the R775 hand repaint below.
  Our camel geometry and atlas use an elongated bridle, a patterned rug around
  the hump and shorter leg wraps.
- items, models/item and textures/item. Redrew the human and horse icons
  and added the three camel icons. The optional ball display uses Spin's
  existing texture IDs and Minecraft stone at runtime.

The riding outfits use muted plum, olive, slate blue and rose in hard-edged
patches. Skin-scale cloth keeps small two-pixel-per-unit marks for the lenses
and insignia. The belt, cap and shoulder pieces use fewer raised fittings.
The named coats and six tack pieces use quieter colours.

#### Final racing gear revision

The following changes supersede the earlier fitting studies above. All six
meshes use one texture pixel per model unit, including the lenses and pins.
Gyro's new arm and cape angles leave the face and belt visible. Johnny's white
and blue racing outfit adds the folded hood, spotted feather, trouser stars and
heel spurs. Hot Pants has single-piece shoulder ornaments and a dark peaked
helmet icon.

Valkyrie's purple hood leaves an opening for the mount's own mane. The raised
crest is gone. The short western pad has brown rear saddlebags. The same fit
applies to mules, with a separate short-body version for pigs. The camel has
a leather halter and reins, a saddle over a striped cloth and unbleached leg
wraps. The wraps are an optional game addition. Both named coat textures
are unchanged in this revision.

#### R775 hand repaint

These repaints supersede the colour and shading notes above.

Riding outfits (R775): textures/clothes/gyro_zeppeli.png, johnny_joestar.png
and hot_pants.png, and the twelve outfit icons in textures/item. Repainted by
hand on our own UV layouts after studying the sbraddon 0.1.2 outfit textures
for technique only; no pixels were copied. Cloth uses four-tone ramps with
hand-placed drape folds, stripes wrap the limbs without corner seams, and dark
lines stay where garments overlap. Gyro's holster cups swing out clear of the
hands, his back bar is narrower and lower, and two small tabs round off the
side corners of the hat brim. Hot Pants' chest clasps and belt buckle sit clear
of her arms in the poses. Johnny's mesh is unchanged.

Mount coats and tack (R775): textures/clothes/horse/valkyrie.png and valkyrie_coat.png, textures/clothes/camel/urmds_camel.png and urmds_camel_coat.png, textures/clothes/pig/valkyrie.png, and the six mount tack icons in textures/item. Repainted by hand on our own UV layouts after studying the sbraddon 0.1.2 horse and camel coats for technique only; no pixels were copied. The coats follow the vanilla horse and camel fur manner, the tack uses woven linen, lilac strips, leather and plain silver fittings. The camel rug carries two woven stripe bands in place of the lozenge, the Valkyrie neck strap is a throatlatch with a collar ring, and the saddle reins are leather. Meshes and UV layouts are unchanged.

Valkyrie and camel tack (R775 live re-check): textures/clothes/horse/valkyrie.png,
textures/clothes/pig/valkyrie.png and textures/clothes/camel/urmds_camel.png
were repainted again by hand on the same UV layouts, with the vanilla saddle,
horse and camel textures and the official Jotaro Part 3 skins as shading
references; the sbraddon 0.1.2 Valkyrie texture was compared for colour only and
no pixels were copied. The three share one palette: purple cloth with hanging
folds and a lilac hem, a golden leather seat with gold binding and a small
concho, silver rings and stirrups, a linen camel rug with madder bands and a
tasselled hem, a russet camel saddle with a stitched seam, and spiral leg
bandages. Alpha masks, meshes and UV layouts are unchanged. This replaces the
tack description in the paragraph above; the two coats keep it.

Outfits and coats (R775 live re-check): textures/clothes/johnny_joestar.png,
textures/clothes/hot_pants.png, textures/clothes/horse/valkyrie_coat.png and
textures/clothes/camel/urmds_camel_coat.png were repainted again by hand on the
same UV layouts. The outfits take the official Jotaro Part 3 skins as the cloth
reference: large calm areas, a few creases that gather into the hem or the belt,
and no outlines. Johnny keeps the white hoodie, red and white sleeve band, star
beanie with horseshoe and starred jeans; his stars differ in size from face to
face, and the feather
has barbs along a pale shaft. Hot Pants keeps the rose tunic, cream sleeves and
leggings, dark cap and gold fittings; the brim's gold edge has a centre
highlight. The coats follow the vanilla horse and camel fur manner, with the
sbraddon 0.1.2 coats studied for technique only. Valkyrie has a warm band along
the spine, a silver mane and tail in locks with wrapped bindings, and a plain
gold-leather seat on the vanilla saddle. The camel loses the dark patch under
the hump, darkens toward the middle of the belly and ends its flanks and neck
in hanging tufts; the tack half of its texture is unchanged. No pixels were
copied and alpha masks are unchanged. Johnny's feather now lies on the back
with its top inside the hood, and his four sleeve shoulder blocks sit 0.33
lower so their tops meet the shoulder line; sizes and UVs are unchanged. This
replaces the descriptions above for these four textures and the note that
Johnny's mesh is unchanged.

Outfits in bent poses (R775): in textures/clothes/gyro_zeppeli.png,
johnny_joestar.png and hot_pants.png the empty texels under the shoulder
pieces, collars and belts, and the open faces of the shirts, now continue our
own cloth beside them, so the wearer's skin no longer shows at a sharp elbow, a
tilted head or a deep lean. Standing, the outfits look the same.

Riding outfits of our own (R775): the boxes that had kept the size and place of
the team's 0.1.2 outfits are made anew after the manga and on the measure of
ROTP's Jotaro Part 3 outfit. Sleeves and trousers use the player's own 4 by 12
by 4 limb with empty texels at hand and ankle. Gyro has six small rivets, one
rivet on each shoulder, a straight belt with a two-plate buckle and a leather
cup under each hand that carries the steel ball. Hot Pants' rose cloth hangs
off the shoulder over the pale undershirt, with straight clasps, a square
buckle, a holster on each thigh and a black fur hem. Johnny's short sleeve with
the red and white band is a cloth of its own over the blue sleeve. The belts
bend with the waist. The team's outfits were a reference only; no box, texture,
icon or pose of theirs is part of this add-on. This replaces what the paragraphs
above say about the shapes of the three outfits.
