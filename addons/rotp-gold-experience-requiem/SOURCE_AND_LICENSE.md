# RotP - Gold Experience Requiem (`geraddon`): source and license

## Public release

- Module: `rotp-gold-experience-requiem`, mod id `geraddon`, version `1.0.0-port.5-candidate.37`.
- Original 1.16.5 add-on: see the record below (original authors: Inza).
- This module was ported to NeoForge 1.21.1 and modified by Campione01 (port work dated 2026-07-27 to 2026-12-28); it is a modified version of the original add-on, not the original.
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

Return to Zero is player-reachable from the special wheel before Disabler. Its
Shift variation sets the mark. The donor values remain 160 cooldown ticks, 200
stamina, and an eight-chunk mark radius; there is no additional donor resolve
gate.

The server stores one transient, owner-scoped mark with day time, player
inventories (the ender chest and what lies on the cursor or in a menu
included), what each player's Stand holds, selected slots, player and Stand
transforms, the core's copy (`WorldCopies`) of every other being and thing,
relationships, and periodic pose frames; the core's journal of the marked
chunks holds the blocks. The history is bounded to 200,000 block operations,
1,200 entity frames sampled every ten ticks, 256 transported ghost entities,
and 120 ghost points per entity.

Execution first stages the entire plan, including dimension and loaded-target
checks. A block or being that cannot come back is left as it is and the rest
goes on. Only then does one guarded commit apply blocks, entities, players,
Stands, relationships, and day time. What everything was right before is
captured before mutation and put back if any commit step fails. Preflight
failure consumes no mark,
stamina, or cooldown. Commit failure restores the exact previous stamina and
does not set cooldown or consume the mark. Successful completion alone
consumes the mark, sets cooldown, applies the scoped time-stop interaction
below, and starts the synchronized presentation.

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

What a successful press restores follows the project owner's rule of
2026-11-08. The initiator keeps his place; his inventory rewinds, his health
and absorption go back up to the mark's, and his fire is put out. Of the
effects he gained since the mark the harmful ones are taken off and the others
stay, Resolve's among them; those he had at the mark stay as they are (the
coordinator, R772.1). His own Stand stays as it is. A living
entity of his side (any that is not his enemy) keeps its place and its seat,
loads the marked NBT otherwise, and has its health and absorption raised to
the mark's; one that died since the mark is recreated. His enemy (a hostile
creature, or one that has him or one of his own as its target) goes back to
its marked place and loads the marked NBT, but keeps its present health and
absorption, its harmful effects and its fire; one that died since the mark
stays dead, and a living one has its AI paused for 10 ticks through the core's
`MobAiPause`. Another player goes back to his marked place with his marked
inventory and keeps his health and effects; what a player who lies dead inside
the area carried at the mark lies at his marked place, as a respawn would empty
the bag. A living entity that vanished or turned into another one since comes
back as it was, unless it vanished as an enemy; one that only left with its
chunk or on a player's shoulder is not recreated; missing non-living entities
are. An entity of the mark that is in another dimension is brought back, one of
his side restored where it is. Entities that came into the world since the mark
are removed inside the marked area; one that was elsewhere at the mark stays.
The day time goes back to the mark's when the level's time runs at its normal
rate or slower, or when a player who is ahead of the initiator in his own time
(Made in Heaven's user) stands inside the marked area.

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

The core's journal of the marked chunks (`WorldHistory.openRangedMark`) knows
every block that changed, whatever changed it. The module's own records, taken
at the public NeoForge events (break, entity place and multi-place, fluid
placement, tool modification, farmland trample, explosion detonation, piston
pre, crop grow pre, neighbor notify, and player right-click block), stand in
only where the core opened no journal.

### Visual provenance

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
entities. Their renderers use `StandVisualContext.world`,
`AlphaMultiBufferSource`, and the core Stand translucent material.

Disabler and RTZ each use a separate core `AddonPostEffect` lifecycle. RTZ
normal mode supplies the donor gold aura, golden fog, five bounded particle
storms, loop/fade/end audio, and invisible ghost history. TIME_ERASE mode
activates the donor cosmic and bad-signal look through the legal
`geraddon:shaders/post/rtz_bad_signal.json` four-pass PostChain and renders the
bounded ghost history after particles. Client settings can select NORMAL,
TIME_ERASE, or OFF for each server presentation type.

The server captures the public King Crimson Time Erase state before the
successful rewind closes temporal effects and carries that mode in the RTZ
start payload. A silent client diagnostic snapshot exposes a monotonic
presentation sequence and mode-specific render submission receipts for
runtime validation without changing the presentation.

The RTZ program resources were moved out of the archive and transformed only
as required by the 1.21.1 PostChain contract: obsolete camera varyings and
unlinked uniforms were removed, donor stages were linked through two generated
program JSON files, and the result blits back to the Minecraft main target.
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
