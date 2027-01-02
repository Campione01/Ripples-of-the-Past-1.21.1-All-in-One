# RotP - Gold Experience Requiem (`geraddon`): source and license

## Public release

- Module: `rotp-gold-experience-requiem`, mod id `geraddon`, version `1.0.0-port.5-candidate.39`.
- Original 1.16.5 add-on: see the record below (original authors: Inza).
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-27 to 2027-01-01); it is a modified version of the original add-on, not the original.
- License of this module: GPL-3.0-only (see `LICENSE`).
- The port record below is the one kept with the port; local file-system paths in it were reduced to file names, and links into the private port workspace to their titles.

## RotP Gold Experience Requiem source and license

### Canonical merged source

- Logical unit: production rows 90 and 91, merged as one addon
- Legacy mod id: `geraddon`
- Legacy version: `1.0.0-AMDFix`
- Canonical merged decompile: `RotP-GoldExperienceRequiem-1.0.0-AMDFix-Canonical-Merged`
- Canonical visual donor JAR SHA-256: `441DBB27E1A113983EF17D656EC56538B5AD91DB257C51C103A239A8EA6833CC`
- Canonical gameplay donor JAR SHA-256: `1318E2C318DA50084A5E0152EA213E313AB3687C36EB4F729170706D7569460C`
- Canonical visual evidence tree SHA-256: `BEDD3E25193D29DBE9DC35B3E9DF963F3DAF7F04FC3909F99377DEB700C430C8`
- Canonical gameplay evidence tree SHA-256: `E90A68E07CFF70663F1BF5BC5B2F195F40D07919C732688D77DA6822A3DCE6BD`
- Decompiler: CFR 0.152
- Legacy author: Inza
- Legacy license: GNU GPL v3
- Visual donor author: dikiytechies (credit StandoByte), see "Visual donor credit"

The gameplay donor is authoritative for registrations, mechanics, sounds,
language, and non-model resources. The visual donor is authoritative only for
the GER geometry, skeleton motion, and active Stand texture. Duplicate
evidence directories are byte-identical copies and do not create additional
modules.

From the add-on's version 1.2.3 (Inza, GNU GPL v3): the size of the Stand's
body, 0.7 x 2.1 blocks (`init/InitEntities`), that in creative one item is
enough for the triple Life Shot (`action/lifeshot/ShotPattern`), that the
Beetle Arrow comes back whenever the evolution is broken off
(`action/evolution/EvolutionAttempt`), the lengths of Life Shot and Disabler,
which take effect as the key goes down (`init/GerActions`), that a Life Shot's
item takes shape at the beam's end instead of being the creature at once, and
lies there if the chosen lifeform cannot come of it
(`action/lifeshot/LifeformSpawner`), and that a loop death is told to those who
see its victim, also when they come in the middle
(`action/undiepunch/UndieManager`), and that Return to Zero is two moves without
a limit of time (`action/returntozero`, `rewind/MarkBook`) and that a stop of time
nearby gives a mark by itself (`mixin/TimeStopMixin`).

Also from 1.2.3, for a Return to Zero that ended a King Crimson Time Erase: the
cosmos (`shaders/program/rtz_cosmic_sky.fsh`, here
`shaders/include/rtz_cosmos.glsl`; names prefixed, brought from GLSL 1.20 to
3.30, the golden modes left out, ray and envelope passed as arguments) and the
bad signal (`shaders/program/rtz_bad_signal.fsh`, line for line).

### Port scope

This module preserves the ten legacy action registry IDs, one Stand, sixteen
direct sound assets, the complete current Gold Experience utility suite, the
legacy evolution trigger, Life Shot variants, Disabler, the Undie death loop,
resolve-gated flight, Return to Zero, and every reachable resource surface.
Gold Experience evolution remains a server-owned Beetle Arrow interaction
through `StandPowerTransitions`.

The current core humanoid contract owns punch, barrage, heavy punch, charged
heavy, guard, grab, grabbed attacks, throw, and automatic release. Life Shot
uses the public selected-lifeform API. Disabler is bounded to loaded entities
and public action state. No unrelated action or leap class is injected.

### Return to Zero

Return to Zero is two moves again, as the donor has it (the owner, 2026-12-29):
its variation sets the mark, the move itself zeroes. The mark notes the square of
chunks around its user, six chunks each way from the user's own (13 by 13; the
donor has eight), at the level's full height. It costs nothing and has no limit of
time. While one stands, letting go of the variation sets a new one in its place,
and holding it for 20 ticks wipes the mark. It goes without changing anything when
its user leaves the square or the level, dies, logs out or loses Requiem, when
another Requiem's Disabler meets the square, and when it is the oldest and all
marks together hold more than half of what the core allows such sessions
(128 MiB of 256 by default); then its user is told. Somebody else's rewind does
not end it. A user whom such a rewind has put outside the square, or into another
level, has not left it: they may zero from there, and only then the zero puts them
back too, where they stood at the mark.

As somebody stops time, every holder within eight chunks of them who has no mark
gets one by itself (the donor's `TimeStopMixin`), whoever stops it and whatever
stop it is. The owner added King Crimson's erases and steps to it, and every
rewind of somebody else (2026-12-29): the core tells of one as it is set off
(`RewindStartEvent`), so the mark is of the moment before it. Another Requiem's
zero and Made in Heaven's reset give none.
What the mark comes for counts as begun after it, although the core takes its
sample at the end of that tick: a zero ends the stop or the erase as it ends any
begun since, and whoever erased or stepped stands where they stood before. What a
zero may end stays as it was, a stop or an erase within four chunks and never an
absolute stop. No mark can be set while its user is frozen.

The zero happens at the end of the tick of its press and asks for 200 stamina.
The core's session over the square (`WorldHistory.openWholeWorld`) holds blocks,
beings, things and the players who were in it; the module adds the day time, the
user's own condition, who died or changed on which side, and the way each living
being has gone (`GerRtzPath`: 256 of them, players first, at most 400 places
each).

The zero is all or nothing. Others are asked first (`ZeroingStartEvent`), and
one who cannot be zeroed cancels it; then the core prepares the whole rewind and
runs it in one piece. Only a zero that happened takes the 200 stamina and sets
the 160 ticks of cooldown, and only it uses up the mark.

The world is back at once. In the show that follows the user's opponents (hostile
creatures, other players and their Stands) are led back along the way they came:
at its own speed for a mark up to 200 ticks old, the whole way in 200 ticks for an
older one, without its loops. Who has not moved, rides or is ridden stands at
their goal. Everybody else is free. Walls, lava and falls on the way do no harm,
blows count. Whatever ends it puts them at their goal first: its time, another
press of the user, which costs nothing and does nothing in the first 20 ticks (ours),
a logout, the unloading of their chunk; only the dead stay where they fall. A led player looks round freely while others
see them facing as they did then. Upstream plays the way back without a limit
(`rewind/RewindPlayback`); 200 ticks are ours. The end sound comes 200 ticks after
the zero of a mark older than that, unless the show was ended early. The running sound comes once, from the Stand, for
those who can hear Stands, and stops with the show (the owner, 2026-12-29, as in
the add-on's 1.2.3).

#### GER and time stop gameplay extrapolation

The manga does not establish how Return to Zero resolves simultaneous core
time-stop fields. The following is a canon-guided gameplay extrapolation, not a
manga-confirmed rule. A GER mark snapshots module-owned monotonic generation
keys for active public `TimeStopState` instances without creating an absent
attachment. Core instance IDs may reuse the time-stop user's entity ID, so a
same-user restart receives a new generation and cannot alias a pre-mark
instance. After a successful commit, RTZ terminates only a generation absent
from the mark whose chunk area intersects the marked rewind area. An instance
already active at the mark and a later unrelated non-intersecting instance are
preserved. A non-positive core chunk range is global and therefore intersects
the mark.

Return to Zero is not answered by itself to a stop of time (the owner, R773).
Its holder presses it, also while a stop holds him, and the press ends the stops
and the erases that reached him only where their stopper or eraser is within
four chunks of his Requiem (of the holder while it is not out): the same
dimension and chunk coordinates at most four apart, taken where they stand as
the key is pressed, before the rewind moves anyone (`GerReach`). A stop or an
erase farther off goes on, and the event the press posts spares its user.

The holder of Requiem is held by a stop like anyone, has no sight in it and
does not see an eraser. His Requiem is the exception, through the core's
`TimeStopEntityMovementAuthorizers` and `WorldStateExemptions`: it moves and
sees in every stop, Over Heaven's absolute one included, and a time erase does
not move it. `GerInvasion` takes the holder into it: when a stop holds him, or
an eraser's erase runs within four chunks of him, his Requiem is summoned if it
is not out and his control is moved to it once, at that moment. He may then
press the manual control key back to his body, summon again and take it again;
the same key takes his Requiem into a stop or an erase that is running, where an
erase is seen, kept place in and acted freely in only within four chunks of its
eraser. While he controls his Requiem in an ordinary stop that holds him, or in
an erase near him, the background of that time is Requiem's return to zero
cosmos for him, the stopper and the eraser, and for no one else; under an
absolute stop it is not, and Requiem keeps its own picture and control. When the
stop or the erase is over, the control that was moved is handed back to his
body, and a Requiem that was summoned stays summoned.

Each selected instance is terminated through public
`TimeStopState.removeInstance(int)`. Core time-stop cooldown settlement,
stamina refund rules, entity and gamerule restoration, client synchronization,
awareness updates, audio/effect cleanup, and lifecycle hooks therefore remain
on the normal core path. King Crimson Time Erase capture, termination, and RTZ
presentation-mode selection are unchanged.

Whom a zero takes back follows the owner's rule of 2026-12-24
(`GerRtzWhoStays`, `GerRtzReturnForm`). The user, their Stand and every creature
that is not hostile stay where they are and keep what they gained since the
mark; only harm is taken off: harmful effects, fire, frost and what other
Stands have done to them, and health, absorption, air, food and experience go
back up to what they were if they are lower now. A friendly creature that died
since comes back. A hostile creature (`GerSides`) goes back to its place and its
form at the mark, but keeps the harm it has taken: the lower health and
absorption, the worse effects, fire, frost and air. One that died since stays
dead, and a living one has its AI paused for 10 ticks through the core's
`MobAiPause`. Other players are treated as hostile creatures are, since nobody
can tell a team-mate: place, bag and powers go back, the harm stays; a player who
lies dead is left as they are. Things always go back. A hostile creature or a
thing that was born or made in the square since is gone, and one that only came
in later goes back to where it crossed the border. Items proof against Stands
stay with whoever has them.
The day time goes back to the mark's when the level's time runs at its normal
rate or slower, or when a player who is ahead of the user in their own time
(Made in Heaven's user) stands inside the square.

### Owner rules of 2026-11-08

These are the project's own rules, not donor behaviour.

- A summoned Requiem returns to zero, by itself, a hit that would take more
  than 7% of its user's maximum health after armour, Resistance and
  protection enchantments (10 stamina a point of damage), and a lasting
  harmful effect or a fire (50 stamina); the attacker's shot is removed, its
  running action is cut and it stands again where its attack began. For the
  Disabler's 9 seconds every hit and effect on its user is returned this way
  with no threshold and no cost, and enemies the Disabler holds make no
  special attack.
- The death loop starts only from a Finisher Punch whose true damage reaches
  the victim's health and absorption; otherwise the punch lands once as true
  damage. No totem, invulnerable state, damage cap or cancelled hit takes a
  victim out of the loop; a Requiem holder is never put in it.
- Every hit of Requiem's Stand has a damage type of the module
  (`geraddon:requiem_attack`, `requiem_explosion`, `requiem_life_shot`,
  `requiem_true`, `death_loop`) tagged to pass shields, the frames after a
  hit, vanilla's invulnerable states, Resistance, and the core's guards
  (Hamon Protection among them), invulnerable states and damage caps. What
  lessens a hit as armour does (a Stand's resistance by its durability,
  Resolve) is passed by true damage only: `requiem_true`, the Finisher
  Punch's hit, and `death_loop`. Creative and spectator players stay out,
  which the module sees to itself. The holder's own melee while Requiem is
  out passes the core's defences through the rule the module registers with
  `DefencePiercing.registerAttackerRule` (never a Stand's body), and a
  shield, the invulnerable flag and Resistance through the module's
  handlers; vanilla's other invulnerable states hold against it, as its
  vanilla damage type cannot carry vanilla's tag.
- Bites the Dust on a user whose Requiem is out is defused as it would go off.
  A time erase is not answered by Requiem by itself: it is neither refused nor
  is its eraser thrown out (R773). A Requiem holder is a witness of an erase
  like anyone, except that while he controls his own Requiem within four chunks
  of the eraser, in the eraser's dimension, he sees the eraser, is not moved to
  his shifted image and acts freely in it.

### King Crimson's hooks and the fatigue (R772.1)

When King Crimson is loaded the module registers one rule with it at
setup, through `GerRtzKingCrimson.KingCrimsonBridge` behind
`ModList.isLoaded`: Epitaph's exemption (`EpitaphPredictions.registerExemption`,
a Requiem holder is told of a prediction aimed at him and never walked). It
registers no answer to a creature's erase (`KingCrimsonCreatureErase.registerAnswer`):
Requiem returns no erase to zero (the owner, 2026-12-06), so the erase of a
creature that fights a holder begins as it would anywhere and, within four
chunks of him, takes Requiem to him as a player's does, and a creature his hit
would kill escapes by its passive erase. A press of Return to
Zero first asks `EpitaphPredictions.breakPrediction`; a press that breaks a
prediction does nothing else (no rewind, no stamina, no cooldown, the mark
kept). In the core's mode without cooldowns Return to Zero counts in the
fatigue as an ordinary skill: a press reaches `setCooldownOnUse`, which records
the use.

The core's session over the square knows every block that changed, whatever
changed it. The module keeps no records of blocks of its own.

### Visual provenance

#### Life Shot's beam, from version 1.2.3

The beam is worked over from RotP Gold Experience Requiem 1.2.3 by Inza (GNU GPL v3): its shader
`assets/geraddon/shaders/program/life_shot.fsh`, and the timing, sizes and lights of
`LifeShotRenderer`, `LifeShotMesh` and `LifeShotBeam` in `com.inza.geraddon.client.render`. The column, its
colours, the running pulse, the veins, the streaks and flecks and the way it goes out are kept with their
numbers. Changed for this port: near the eye its squares are drawn up to four times finer and its darkest amber
is lighter; the lights at both ends keep their square chips, with a glow round each, small sparks between them and
soft light behind; an eye inside the beam sees it; it is written for GLSL 1.50 and drawn through the core's Stand queue. The files are
`shaders/core/life_shot.*`, `shaders/core/life_shot_light.*` and `client/GerBeamLight.java`.

#### The Disabler's ball and guard, from version 1.2.3

They too are worked over from version 1.2.3 (GNU GPL v3): the shader
`assets/geraddon/shaders/program/disabler_collapse.fsh`, and `vfx/disabler/DisablerScreenCollapseClientState`,
`vfx/disabler/DisablerShell` and `entity/DisablerPose` of `com.inza.geraddon`. Kept are the round crisp ball by the
camera's own rays and the depth the picture was drawn with, its flowing black lines with their numbers, its double black
edge, and the Stand that comes forward for 24 ticks. Changed for this port: a golden ring alone for the first 0.05
seconds, which turns into the black shell on its way outwards; a clear silver grey within, with soft light on edges in
place of white outlines; two darker shells off the middle; no lines over the middle; a rest of gold once colour is back;
the Stand stands farther out, in a pose of our own. The files are `shaders/post/disabler_collapse.json`,
`shaders/program/disabler_collapse.*`, `animations/ger_disabler.animation.json`, `client/GerDisablerPostEffect.java`,
`client/GerDisablerShow.java` and `entity/GerDisablerGuard.java`. They take the place of the files and the two spheres of
version 1.0.0.

#### New GER model (anime and manga builds)

The design source of the new GER model (the `ger_stand` default, the manga build, and the
`ger_anime` skin) is the original work, JoJo's Bizarre Adventure Part 5 (manga
and anime). JCraft's GER model served only as a reference for how the crest is
laid out in blocks (structure and proportions); no JCraft file, value or
texture is used.

The default GER model and its two textures (R775) were made for this port. On 2026-12-16 the manga build became the default `ger_stand` skin and the anime build the selectable skin `ger_anime`. The model they replaced stays as the selectable skins `ger_stand_previous` and `ger_manga_previous`, byte for byte.

#### Visual donor credit: dikiytechies

The visual donor, `RotP-GoldExperienceRequiem-0.2-packet-server-crash-fix.jar`
(SHA-256 `441DBB27E1A113983EF17D656EC56538B5AD91DB257C51C103A239A8EA6833CC`, Forge
mod id `ger`, Java package `com.dikiytechies.ger`), declares `GNU GPL v3.0`, author
`dikiytechies`, and credit to `StandoByte`. This migration preserves that license
and attribution. Its Gold Experience Requiem geometry, rig, clips, texture and icons
were the base of the skins removed on 2026-11-14 and of Day_GeE's pack, which
builds on that rig and those clips. So the `ger_pack` skin and the default skin's
clips are modified works of this donor, and the default skin's effect and item icons
are copies of the pack's. The default model itself and its redrawn icons are new
work (see above) and do not use the donor's cubes.

#### Day_GeE's resource pack: `ger_pack`, and the default's clips and icons

On 2026-11-05 the default skin became the model, clips, entity texture and
icons of the resource pack "Gold Experience Requiem Model Optimization", the
work of **Day_GeE** for the 1.16 addon, handed in by the project owner with the
player tests of that day (archive SHA-256
`88F7EA204FEA45466029BF3EE423EC26FD40EBABD7DECED931E434D84B34A696`). It is a
modified work: its rig and clips build on the GNU GPL v3 donor below. Day_GeE
asked to be credited by that name, through the project owner, on 2026-11-07,
and is: the `skin.json` of the skin `ger_pack` names him in its `authors`. The
pack carries no licence file of its own. It is offered under GNU GPL v3 by
Day_GeE's permission, as relayed by the project owner.

Since 2026-11-14 the pack's model and texture are the selectable skin
`ger_pack` (`stand_skins/ger_pack/`, the same bytes as before) and the default
`ger_stand` is the new model above. The default keeps the pack's clips,
unchanged: its animation file is the same file as `ger_pack`'s, so the credit
to Day_GeE covers them. Its icons that show the Stand itself (`stand_icon.png`,
`manual_control.png` and the punch, heavy punch, barrage, Undie punch, grab and
release icons in `textures/ability/`) were redrawn on 2026-11-14 after the new
model, keeping the pack's poses and framing; the effect and item icons are still
the pack's copies, credited as above. Since 2026-12-16 the default skin is the manga build (its portrait and the 15 Stand-showing
icons were redrawn after the R775 model, with the manga head) and `ger_anime` carries the anime build's
own `stand_icon.png` and 15 icons; the other 20 icons of `ger_anime` fall back to the default's.

Since 2026-12-17 the default skin's `skin.json` holds `"head_chest_limit": 60` (a core field): the pack's idle turns
the chest 52.5 degrees and the head back 57.5, so the whole look range swung the head up to 117.5 degrees against the
chest. The core now keeps the head within 60 degrees of the chest on both sides and turns the body for the rest; the
head still points where the look puts it. The other skins state none and take the default's; the pack's clips are
unchanged.

`migration/pack-model-optimization/install_pack_skin.py` fits the pack to this
core and records every input and output in `pack-model-optimization.json` beside
it (its paths follow the move to `ger_pack`; it was not re-run, see its note):
the 1.16 geometry is divided by 2.01 (1.16 scaled a Stand by its 0.35 x 1.05
entity size, this core by `skin.json`), the bones become the core chain, and the
head's look moves to `head_rot` over a numeric counter-rotation on `head`; each
clip is proved against the pack's rig before anything is written. The 75 cubes
keep their UVs and the 512x512 texture its bytes. The pack has no barrage, aimed
pose or grab clips and no guard or grab icons; those stay the former default's.

#### Skins removed on 2026-11-14

`ger_original` (the model migrated from the 1.16.5 source, the default from
2026-09-12 to 2026-11-05), `ger_classic` (the 113-cube default before it),
`ger_custom` (a sculpted Blockbench model) and `ger_refined` (a cube-only remake
of the 113-cube model) are no longer in the add-on or in its artifacts. They
rested on the GNU GPL v3 donor below. Their skin folders, with the files edited
for this change, are kept outside the repository in
`install-2026-11-14-before`, with a
`MANIFEST.txt` (path, size, SHA-256). The modeling drafts and tools that made
them stay under `modeling/` and `migration/tools/` for provenance only and are
not packaged; the earlier Blender mesh drafts, together with the Gold
Experience reference copies they used (GNU GPL v3, from the current local
[ROTP core source](https://github.com/Campione01/Ripples-of-the-Past-1.21.1-All-in-One)),
are parked under `modeling/superseded/`. Runtime required-bone, canonical
transform and visible-region checks remain in place; baked cube counts may
differ for valid selectable skins. A future friend-authored skin will use a
different skin ID and is not represented by an empty placeholder.

The shared Shift+RMB key intentionally resolves GER moveset-local
`heavy_charged` on hold and `grab` on click. Both have the exact power type
`geraddon:ger_stand`; the core ability implementations do not change their
resource owner. The prior UI regression was binary icon reuse: GER's
`heavy_charged.png` matched C-Moon bytes, while the grab family matched D4C
punch/barrage/heavy bytes. Those reachable and contextual icons now reuse
GER's own punch, barrage, and heavy-punch art. The exact resolved tuples,
resource paths, and rejected foreign hashes are recorded in
`migration/manifests/resolved-control-surface.json`.

Life Shot beams and Disabler/evolution fields are synchronized exact-owner
entities. What they show goes by `StandVisualContext.world`; the beam's plain
strips use `AlphaMultiBufferSource` and the core's emissive Stand material.

Disabler and RTZ each use a separate core `AddonPostEffect` lifecycle. RTZ
normal mode supplies the donor gold aura, golden fog, five bounded particle
storms, loop/fade/end audio, and invisible ghost history. TIME_ERASE mode
draws the cosmos and the bad signal of version 1.2.3 (see above), the signal
through the legal `geraddon:shaders/post/rtz_bad_signal.json` PostChain, and
renders the bounded ghost history after particles. Client settings can select NORMAL,
TIME_ERASE, or OFF for each server presentation type.

The server captures the public King Crimson Time Erase state before the
successful rewind closes temporal effects and carries that mode in the RTZ
start payload. A silent client diagnostic snapshot exposes a monotonic
presentation sequence and mode-specific render submission receipts for
runtime validation without changing the presentation.

Of the donor's RTZ shader resources only the bad signal's PostChain is still in
use, transformed as the 1.21.1 PostChain contract requires; the result blits
back to the Minecraft main target.
The Disabler chain remains active and independent. Only the forbidden
core-namespace Gold Experience animation override remains inert under
`assets/geraddon/legacy_archive`.

There is no reflection, mixin, nearest-owner lookup, PlayerRenderer layer,
Iris/Sodium/Super Resolution implementation hook, framebuffer replacement,
direct GameRenderer shader takeover, or world-render cancellation. Exact donor
and transformed hashes are recorded in
`migration/manifests/legacy-resource-retention.json`.

No in-game visual, multiplayer, Iris, Super Resolution, or release-complete
claim is made until the runtime evidence matrix is executed.

### License

This derivative port and copied canonical resources are distributed under GNU
GPL v3.0 only (`GPL-3.0-only`). No warranty is provided.

<!-- R773 grab-series icons -->
### Grab-series icons

The release icon
`assets/geraddon/stand_skins/ger_pack/assets/geraddon/textures/ability/stand_grab_release.png` is
pixel art drawn for this port on the skin's own grab icon (`grab.png`): the same sleeve, pulled
back, ends in an open hand in the grab hand's own colours, and the zombie drops below it under three
fall lines; the zombie is the one of the grab icon, which comes from the grab icon of the GPLv3 RotP
Echoes add-on by Day_GeE; the parts of it that the gripping hand hides there (its collar and hanging
arm) are taken from the release icon of the same add-on. It replaces an earlier release icon made
for this port that was not pixel art.

### Eject the Arrow icons (R775)

`assets/geraddon/textures/action/ger_eject_arrow.png` and the two skin copies
`assets/geraddon/stand_skins/ger_stand/assets/geraddon/textures/ability/ger_eject_arrow.png` and
`assets/geraddon/stand_skins/ger_pack/assets/geraddon/textures/ability/ger_eject_arrow.png` are pixel
art drawn for this port: the beetle arrow alone, tilted up and out, redrawn at 32x32 after the core's
`stand_arrow_beetle` item sprite (its palette; its pixels are not copied). Each copy takes the outline,
metal and gold tones of the icons beside it; the `ger_pack` one uses the yellows of Day_GeE's icons but is
not taken from his pack. `ger_anime` keeps only its own 15 Stand-showing icons, so it falls back to the
default's icon.
