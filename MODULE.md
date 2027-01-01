# Ripples of the Past, the core (`jojo_ripples`)

## Purpose
The mod itself: Stands, Hamon, vampires, zombies and Pillar Men, stopped and turned-back time, nine Stands of its own, clothes, structures and the settings. Every add-on depends on it.

The packages are `rotp.core`, the ids, payload ids and saved keys are "jojo_ripples". The two do not have to match, and the second must not change: worlds and add-ons know it.

## Where things are
Packages below "src/main/java/rotp/core":

| Package | What is in it |
|---|---|
| "core", "init" | start, registries, items, sounds, effects, tags, mixin guards |
| "api" | what add-ons may use |
| "libs/mocha" | the Molang interpreter for animations and settings, compiled into the core under its own package |
| "powersystem" | powers, abilities, the input chain, the Stand entity |
| "impl" | Hamon, vampirism, zombies, Pillar Men, the nine Stands, characters |
| "subsystems" | time, history, fate, uniqueness, creatures, steering, souls, targets, body scale |
| "mechanics" | Resolve, arrow, disc, clothes, coffins, poses, status effects |
| "mrpresident" | the room in the turtle |
| "client" | input, HUD, screens, animation, rendering, shaders, Stand skins |
| "config" | client settings, settings screens, the server's settings editor |
| "network" | shared packets and their checks; a feature's own packets lie beside the feature |
| "worldgen", "loot" | structures, how often things are found |
| "mixin", "modcompat" | hooks into the game and into other mods |
| "gametest" | GameTests, compiled into the main source set |

## Main classes
- `JojoMod`: the mod class. It registers everything else, so a new registry or settings file starts there.
- `EventHandler`: most game events that belong to no single feature.
- `JojoRegistries`: the core's own registries (ability types, player powers, Stands, Hamon skills and techniques, creature orders, clothes sets, story characters and parts).
- `PacketsRegister`: all packets and the protocol version.
- `ModDataAttachmentTypes`: everything saved on or synced with an entity.
- `RotpAddonApi`: which features an add-on can ask for.
- `StandPower`, `StandEntity`, `LivingComponentAction`: who has which Stand, its body, what it is doing.

## API for add-ons ("api")
- `RotpAddonApi`: the ABI number and the feature names. An add-on asks `RotpAddonApi.supportsFeature` before it uses something younger than the core it was built for.
- Most of the package is registries keyed by an owner id. An add-on registers a rule once, on both sides if it is asked on both, in its constructor or common setup.
- `StandMovesetExtensions`: adds abilities, skills and click or hold entries to a Stand that exists already ("STAND_MOVESET_EXTENSIONS_ABI.md").
- `OverwriteProviders`, `OverwriteProvider`, `WritePlan`, `Receipt`: operations for Reality Overwrite. The provider plans first, then writes, and hands back what undoes it.
- `Interplay`, `InterplayRules`, `ElementBlocks`: what fire, water and Stand blows do to blocks and beings ("INTERPLAY.md").
- `EntitySimulations`: copies of an entity that an add-on ticks outside the world.
- `StandingPlaces` checks the final body's dimensions and support on finished land. Callers choose the search bounds and what to do if no spot fits.
- **A death is settled at `EventPriority.LOWEST` of `LivingDeathEvent`.** Whatever takes a death back listens at LOW or higher. `EventHandler.settleDeath`, which `JojoMod` registers before every other listener, comes first at LOWEST: it asks the Saint's Corpse, the last rescue of all, then ends the Stand's effects, drops its disc and lets the soul go. Every listener of ours that only cleans up, counts or drops something at a death listens at LOWEST too, so a death taken back never reaches it. Another mod's rescue at LOWEST comes before or after the Corpse by the order in which the mods are loaded.
- `SaintCorpseHolders` lets a player or creature with any part lose one instead of dying, even without a Stand. `SaintCorpseRescue` restores the health and absorption from before the blow. The add-on says how often, and excludes users of The World Over Heaven. Protection against Stand theft, nullification, overwriting and return to zero requires a Stand and all ten parts.
- `PerceptionBlockers`, `TimeEraseWitnesses`: who is not seen, not erased.
- `PowerEffectImmunity`: `isImmune` for what strikes once, the answer is shown and paid for; `isProof` for a field or whatever else asks every tick, only a question. Inside an ability the core's guards ask by themselves (`GuardedWrites`, "subsystems/powerimmunity"), and only about a write that takes something: gravity, sight or thought given back, a fire put out, a gift, a hit that did nothing go through.
- `OutsideForces`: players whom commands sent by others and kills by another mod's code do not reach. `OutsideCommands` notes each plain command where the game runs it (`ExecuteCommand`) and leaves such a player, and their Stand, out where it looks up its targets; its table says what counts as harm. The sender counts, not `/execute as`. `OutsideKills` is for the kill command's damage, health set to 0 and `die()` outside a blow, `ForeignCode` for whose code did it. All commands of ours pass: `/jojo_ripples stand remove` is the operator's way out.
- `AddonSettingsPages`, `SettingEditors`: an add-on's own page and controls in the settings.

Pitfalls:
- A moveset extension cannot create a control scheme or a hotbar. A missing ability, scheme or hotbar throws when the moveset is built, and so does the same extension id with another definition. For a Stand that is not installed it does nothing.
- `RollbackTransactions` refuses every commit: "ROLLBACK_TRANSACTION_ABI.md" describes a negotiation without a rewind behind it, and its feature is not advertised. What really rewinds is `WorldHistory` and `AreaHistory`. `AtomicRollbackJournal` works, but it only undoes a list of steps its caller prepared.
- A simulation may share its entity id with the real one. State keyed by entity id has to ask `EntitySimulations` first.
- `OverwriteProvider` gets a request and a context for one call; it must not keep them.
- A test that sends a command through `getDispatcher().execute` goes past the game's own execution, and `OutsideCommands` never hears of it. Send it with `Commands.performPrefixedCommand`. Coordinates of ten million print as 1.0E7, which no command reads.

## Stands and powers ("powersystem", "impl/stands")
- `Power` with `PowerClass`: what `StandPower` and `PlayerPower` share. `PowerType`: a kind of power and its moveset (`MovesetBuilder`).
- `PlayerPower`: the powers beside the Stand, attached to the entity, any number at once, each with its data. `HeldPowers`: which ones, and which of them is the main one (last got or chosen), the one asked where no type is named. `setPowerType` adds a type and makes it the main one, null takes all; `givePower`, `takePower`, `replacePower`, `choosePower` do one thing each.
- `HeldPlayerPower`: a `PlayerPower` as one held type sees it, with that type's data and moveset; the rest is shared. Abilities get it from `AbilityId.userPower`, data in their tick. Where one certain power is meant ask `holds` or `getPowerData`, not `getPowerType`.
- `StandPower`: the Stand of an entity with stamina, cooldowns, Resolve (`ResolveCounter`) and running effects (`UserStandEffects`). `StandInstance`: which Stand, which parts, which skin.
- `StandType`, `EntityStandType`: a kind of Stand; the core's are in `ModStands`. `DataDrivenStandsLoader`: Stands from data packs ("data/<namespace>/jojostandpowers"); one with a "baseStand" begins with a copy of its moves (their names and icons too), controls and skills, and a move of the base takes another "type" only if the file names it under "disable" as well. `StandTypeClass`: which constructors of a Stand type it can call. `UsualControls`: controls for moves that only the file names.
- `StandEntity`: the body. `StandStats` and `StandTuning`: its numbers and what a server changed about them. `StandSpecials`: the core Stands' own numbers.
- `StandPowerTransitions`: the way to give, take or swap a Stand. `StandProgression`: what a user has learned with each Stand, kept while they have another.
- `StandUniqueness`, `StandFamilies`, `PlayerStandRegistry`: never two users of one Stand. A family is "data/<namespace>/stand_families/<name>.json". The host of a single player world plays with the data the world was saved with, under whatever name: what was held for the one it was saved of is theirs (`hostGoesOn`). `HostIdChangedEvent` ("api/entity") tells of it: whatever an add-on keeps in the world by a player's UUID follows there.
- `CreatureStands`, `CreatureStandRegistry`: the creatures among them, those in unloaded chunks too. Written where a Stand changes (`StandPower.setStandInstance`), at a join, a leaving, a death and a turning. Whoever a rewind gives the state of another moment is told of before (`StandUniquenessApi.comesBack`, for add-ons with a rewind of their own) and looked at once all are back (`settleThoseBack`, at the end of the rewind or of the tick). No copies, no likenesses (`StandUniquenessApi.ShowsAnothersStand`), nobody unmet (`AppearedStands`). On a game test server they keep their Stands from nobody and are given a player's by name, and players may share one (`GameTestStandUsers`): a scene of those rules asks for them with `counted` and `playersCounted`, in a batch of its own. A player of another scene, too far off, takes no creature of the game or the core away there (`GameTestCreatures`).
- `StandSlots`, `StandSlotScope`: more than one Stand on a creature, never on a player.
- Moves shared by the melee Stands: `StandEntityPunchAbility`, `StandEntityBarrageAbility`, `StandEntityHeavyPunchAbility`, `StandMeleeReach`.

Saved: "stand_power" and "stand_slots" on the entity; who holds which Stand, offline players too, in "jojo_ripples-stand_registry", creatures in "jojo_ripples-creature_stands"; changes to stats and tuning in the data pack "jojoconfig" of the world.

Pitfalls:
- A Stand leaves its holder only after its disc is in the world: a refused item entity or a cancelled toss used to lose it.
- A disc in a shulker box or bundle that is destroyed has to be retired, or its Stand counts as taken for ever.
- A Stand type needs a complete control policy. `JojoMod.checkStandControlPolicies` stops the load for one without it in development and on a GameTest server; in a player's game it only logs.
- `StandDamageContext` knows whose blow it is while the core runs the Stand's code. An add-on's own event handler has to say so with `StandDamageContext.enter`.
- A Stand's front offset, reach and areas follow the size of its user (`StandUserSize`). A plain block distance is right at natural size only.
- An ability or Stand type that names a client class cannot be read on a dedicated server.

## Abilities and input ("powersystem/ability", "powersystem/entityaction", "client/input")
The way of a press: `InputHandler` finds the ability in the player's control scheme (`AllControlSchemes`, `ClientControlScheme`), `ClAbilityInputPacket` takes it with the aim to the server, `AbilityInput` checks it again and starts or buffers it (`ActionInputBuffer`), `LivingComponentAction` runs the action.
- `Ability`, `AbilityType`, `AbilityId`: an ability of a moveset. `EntityActionAbility`: one that runs as an action with windup, perform and recovery.
- `EntityActionInstance`: the running action. `ConditionCheck`: why something cannot be used, with the message for the player.
- `ActionTarget`, `StandPrecisionRay`: what is aimed at. `ClientsideAim`: what the client reports as its aim.

Saved: control schemes on the client, one file per power in "config/jojo_ripples/controls".

Pitfalls:
- The client's check only decides what is drawn and sent. Every rule has to hold in the server's check too.
- A player's client ends its copy of an action by its own count. When the server ends one early, it has to tell them; an offset that arrived last otherwise leaves the Stand standing where it was.
- A key typed into a text field, also into the search of another mod's item list, is not an ability. A press over a container waits until nobody else took it.
- An open screen marks abilities inactive, and the marks are kept for the tick: `ScreenHeldAbilities` computes them again as the screen closes.
- A number of an action's synced data is defined in the action's own class. In a holder class that loads later it can take a number that a subclass already has.

## The nine Stands of the core ("impl/stands", "mrpresident")
- Star Platinum, The World, Hierophant Green, Magician's Red, Silver Chariot, Crazy Diamond, Gold Experience, Boy II Man, Mr. President: one "StandInit" class each builds the moveset.
- `GoldExperienceLifeforms`, `GECreatedLifeformEffect`: what Gold Experience has made, followed through unloaded chunks and other dimensions.
- `HierophantPuppetEffect`: Hierophant Green in a body, from going in until it is out again.
- `MrPresidentRoomStateOwner`: rooms and who is in them. A room's chunk stays loaded without a player only for somebody kidnapped, 30 seconds at most.

Saved: "ge_" attachments on the being; "jojo_ripples_lifeform_born_with_ability" and "jojo_ripples_gene_returns"; the rooms in "jojo_ripples-mr_president_room_state".

Pitfalls:
- The day a copy of a gene ends its creature may be in an unloaded chunk: `LifeformCopyReturns` gives the source back at its next load.
- A creature made of several entities is not taken into the room part by part: its limbs are left out of the transfer.

## Hamon ("impl/powers/hamon")
- `HamonPowerType`, `HamonData`: the power, and energy, breathing, strength, control, technique and training of one user.
- `ModHamonSkills`, `HamonSkill`, `HamonTechnique`: skills and the characters' techniques. `HamonUtil`: teachers, charged projectiles and items, what counts as living.
- `HamonMasterEntity`: the teacher in the temple. `HamonStatsScreen`, `HamonWindow`: the window.
- "sunburst": what a zombie's, vampire's or Pillar Man's own Hamon does to them. `SunburstBody`: whom it burns and what it costs, by share of the maximum health. `SunburstState`: how far the body is burnt open, and its burst. `UndeadHamonBurn` ("api/hamon") says that Hamon was used: `HamonActionRuntimeAbility` calls it for every technique that is registered with a price, `HamonData.tickHamonBreath` for the breath; a technique, item or add-on that pays in another way calls it itself.

Saved: in "player_power", below "powersData", under the id of the power; charges of beings and projectiles in "hamon_charge" and "projectile_hamon_charge". "sunburst" is not saved.

Pitfalls:
- The burn of an undead user's own Hamon lowers the health without `hurt`: no damage event, no tint. Only the end of the burst is damage, of the type "hamon_sunburst".
- Training goes by days. It asks `DailyClock`, not the day time: accelerated time crosses many days, and all of them count as one at most.

## Vampires, zombies and Pillar Men ("impl/powers/vampirism", "zombie", "pillarman")
- `VampirismPowerType`, `VampirismData`; `ZombiePowerType`, `ZombieData`; `PillarmanPowerType`, `PillarmanData` with `PillarmanMode`.
- `VampirismState` with `BloodEconomy`: the blood. `StoneMaskItem`: how one becomes a vampire. `HungryZombieEntity`: what a vampire makes.
- `SunWeakness`, `CoreWeaknesses`: who suffers from the sun, and what else a being is weak to. `UndeadBody`: the hardiest of these bodies somebody has, for the sun and Hamon.
- `PassiveEffects`: the hidden vanilla effects of the powers. A body has each once, so of all it holds the highest level counts.

Saved: in "player_power" like Hamon; the blood in "vampirism_state", which is kept through death.

Pitfalls:
- On the server the blood is in `VampirismState`. The level in `VampirismData` is the copy the client shows; to change that one on the server uses no blood.
- The day spares undead mobs unless the setting says otherwise, the light of a Stand burns them always. `SunWeakness` answers for the day alone.

## Stopped time and rates of time ("subsystems/timestop", "subsystems/time")
- `TimeStopState`: the stops of a level and everything frozen in them. `TimeStopBehaviorPolicies`, `TimeStopRestrictions`: how a Stand's stop behaves and who may do what in it.
- `TimeStopScheduledTickHold`, `TimeStopRedstoneHold`: scheduled ticks and redstone that wait.
- `EntityTimeRates`, `LevelTimeRates`: how fast an entity or a level runs. The slowest answer counts, they do not multiply.
- `TimeFlowFields`, `TimeFlowPlayerActions`, `MotionTimeScale`, `ForeignMotion`: areas with another rate, and how a player in them moves.
- `NaturalFlora`: plants and woods that spread by themselves where a chunk's random ticks run faster than 1, near the players, with one allowance a tick for the whole server; of the random ticks beyond those the game gives anyway, one tree a tick stands up; the game's own run as ever. It keeps nothing of a place and writes ordinary block changes, so every rewind takes them back. The block tags "natural_ground" and "wild_plants" say what is nature, all else counts as somebody's building; the dimension type tag "no_plant_spread" names rooms and arenas.
- `TimeImmunities`: who is left out of acceleration, slowdown or rewind. `TimeStopLifecycleEvent`, `RewindAppliedEvent`: how time abilities answer each other.

Saved: held redstone as "stopped_updates" with the chunk.

Pitfalls:
- A frozen entity is put back where it was frozen. Whoever moves one on purpose calls `TimeStopState.repinOrReleaseOnServer`.
- Whoever slows an entity by skipping ticks or by attributes must not answer for the same channel in `EntityTimeRates`, or it is slowed twice.
- Mandom puts players back in place: the same player, his Stand power and its abilities new objects. Whatever keeps one of these over ticks takes over the one of now, as `TimeStopState.SuspensibleStop.followPower` does.
- The deadline in the game's queue of scheduled ticks is rounded. `TimeStopScheduledTickHold` keeps the real remainder; never compute it back from the queue.
- A rule in `TimeImmunities` is asked for each block of a place. `TimeImmunities.RewindBlockRuleByRewinder.exemptsNoneIn` lets it say no for a whole chunk; whoever walks through a place asks `TimeImmunities.blocksExemptFromRewind`, whose answer is null if no block is exempt and is good for one step only.

## History: rewinding the world or a place ("api/history", "subsystems/history")
- `WorldHistory`: opens a session that can put the whole world back (`WholeWorldSession`), or one that keeps the blocks of a square of chunks (`RangedMarkSession`). `HistoryRuntime` runs them, `WholeWorldRewind` applies them.
- `AreaHistory`: notes a place and writes it back later, or lets a place go back to a moment of its recent past. `AreaRuntime`, `AreaWrite`, `AreaRecords`, `AreaCompletion` behind it. Whoever takes a creature's turn back says so (`HistoryRuntime.goesOnAs`): marks, notes and the memory of places know it by its latest id only.
- `HistoryParticipant`, `HistoryPreservation`: an add-on's own state in a rewind, and what no rewind may touch.
- `BodyTraces`: a saved attachment that puts something unsaved on a living body takes it off when a rewind removes the attachment (`AttachmentRestore.removeAbsent`).
- `WorldCopies`, `SilentBlocks`, `ItemWatch`: records of single blocks and beings, block writes nobody reacts to, and who gave which item to whom; for add-ons with a history of their own.
- `ItemWatcher.hopper` hears vanilla transfers, NeoForge item handlers and, with Lithium, successful single-item moves between containers that bypass both. A level with its own history can hear those moves through `ItemWatch.HopperLinks`.
- An add-on that saves a second copy of a stack for display names it with `WorldCopies.nameShownItem` or `nameShownItems` during initialization so a rewind counts the real stack only once.
- `ReloadProof`, `EntityCopies`: whether a type of another mod comes back whole from its saved data.
- `KeptStands`, `HeldWrites`: a Stand that exists once comes back once, whether a player, a creature or a disc that stays has it by now; writes that stand when others rewind.

Saved: a session lives in memory and ends with the server. What a rewind still owes unloaded chunks and offline players is in "rotp_history_pending" (`PendingStore`); area notes and writes are a file each, with the number of the last write on the chunk ("history_area_seq").

Pitfalls:
- A rewind replaces the objects of world saved data. Fetch them from the level each time: data that was fetched only once is not rewound, and one that is still changed after it was replaced is left out of every later rewind (`WorldDataWork`, `SavedDataJournal`).
- An entity that differs is taken out and made again from its data. A reference to the old object leads nowhere; keep its UUID.
- State in memory that has to agree with the world needs a `HistoryParticipant`; saved data and attachments need none.
- Terrain generated after the mark stays.
- A creature that has turned since the mark has two ids and is one: if its body stays as it is, nobody comes back under the old id; else the body goes, wherever it is (`EntityLedger.turned`, `WholeWorldRewind.leavingTheTurnedWhole`). What it has at the turn is booked as moved from the old body (`ItemWatcher.turned`). Who stays is one question for the items and the entities, `EntityWork.isLeftOutThere`. Whoever takes a turn back and makes the old body again says so with `HistoryRuntime.goesOnAs`, or a mark set after the turn has it beside the new one.
- Before a surviving mark, the history of moves cannot follow items transformed by a furnace, crafter or another mod's machine.
- It also misses earlier moves by hopper minecarts under chests, through other mods' pipes or in unloaded chunks. In either case a zero across another rewind can duplicate items.
- A block set back the usual way drops its contents a second time. Use `SilentBlocks`, wake the surroundings afterwards, and tell the accounts of items with `WorldHistory.tellWritten` what was filled; otherwise what is taken out later counts as gone.
- Reading a creature on trial can put players on its boss bar. A trial object has to stop being seen before it is thrown away.
- An area write that a crash interrupts is finished at the next start, but for containers the crash has brought back with something in them. A write is several steps in one tick; a new step needs its inverse beside it.

## Fate ("api/fate", "subsystems/fate")
- `FateLedger`: what befell beings from a mark on, brought about again after a rewind to it. `FateKinds`: the kinds of results the core knows.
- `FateRecorder` writes, `FateApplier` brings about, `FateRuntime` holds both for one server. Fate stands above conditions, not above the rule that a Stand has one user. `AttackInstances`: what counts as one attack.

Pitfalls:
- It settles results and moves nobody. The foreseen tracks of Epitaph and Made in Heaven are other systems.
- An amount moves only in the recorded direction: an injury never heals, and nothing is taken that the being does not have.
- After a whole-world rewind the looks at a player's items start afresh, or the difference reads as items used up.

## Creatures, steering and souls ("subsystems", "api/creature", "api/control", "api/soul")
- `CreatureBonds`: whose creature it is and whom it leaves alone. `CreatureOrders`, `CommanderProfile`, `CoreOrders`: orders. `FollowerMenu`, `FollowerSettings`, `CreatureBackpack`: the follower's panel.
- `CreatureTurning`: a creature that turns into another kind hands its Stand over, by `Mob.convertTo` or by the event of those that make the new body by hand. `CreatureTurnedEvent` ("api/creature") comes once after it, also where a mod posts no event of the game's: whatever an add-on keeps by a creature's UUID follows there. A `MutationVeto` for `StandPowerTransitions.TURNING_SOURCE` says no for a body.
- `AppearedStands` ("api/stand"): this world's list of the Stands that have appeared by nature, and the Stands of creatures nobody has met yet. The core only keeps it and shows it on the settings screen (`StandWorldRecords`); what is done about a Stand on it says the rule that asks. The list is saved with the world, the unmet creatures are not: whoever looks after them says so again as each one is loaded. An unmet creature keeps its Stand from nobody and is told to give it up when somebody gets it. An Arrow's draw heeds the list too (`isKeptFromArrows`, the setting arrowsSkipAppearedStands), no other draw does.
- `MobControl`: one controller at a time for target, movement and look of a mob.
- `PlayerSteering`, `SteeredPlayer`, `SteeredMob`: another mind in a body. `PlayerVessels`, `PlayerForms`: a player bound to another body, or looking like one.
- `SteeringUserBody` ("subsystems/entity_puppetcontrol"): the body of a player who steers their Stand from afar or a puppet, or whose consciousness Gold Experience has split off, looks straight ahead, on every side. Whatever a Stand's move reads of a look or an eye it asks of `ActionTargetRange.standLooker`; `SteeredStandLookRuleSmokeTest` counts the reads that go by the user on purpose.
- `PlayerDataCarryOver`: keys in a player's persistent data that go over to the new player the game makes without a death (leaving the End for the first time). Each module names its own; an entity's UUID or a speed kept to be put back does not belong there.
- `ServerPlayerLivingWrapper` and `RemoteClientPlayerLivingWrapper` borrow the body's attributes through `WrapperAttributeMap`. Each wrapper keeps its own player defaults for attributes the body lacks.
- `SoulEntity`, `SoulDescents`: souls that rise and come down. `SoulRespawnHold`: a dead player waits for the end of their soul, or skips it unless `soulAscensionSkip` is off; the soul then rises on, `getOriginEntity()` is null and `getForm()` still has the look. `ItemTracker`: where a marked item is now.
- `LivingComponentGrab` ("subsystems/entity_grab"): who holds whom, on both sides. `StandGrabFallbacks` ("api/stand"): what a Stand's grab reaches for with nothing before it. `HeldInPlace` ("api/entity"): a being that stays where it clings while it is held; the Stand then goes to it.
- `TargetContacts`, `LimitBreakingHits`, `DefencePiercing`: hits on bodies of several parts, on bosses with a damage limit, and past a guard. `LateDefences`: what Resolve, a stop of time and add-ons take from a blow after its armour, told before it lands; an add-on that lessens blows at `LivingDamageEvent.Pre` registers its share.
- `SteeredMotion` ("api/entity"): a move that carries a body tick by tick; both sides set the motion, and a player is sent none. `set` for a power's own user, `setByPower` for whoever else it meets: the proof are left alone, unanswered and free. Only the server knows who is proof, so `OwnMotionProof` ("subsystems/powerimmunity") tells a player's own client. What the server alone decides goes to a player as `push`, a little added to their own steps each tick (`motion_impulse`; `ReceivedPushes` on their client takes one server tick's in each of its own, so a slow line piles up none), or as `replace`, an exact motion sent at once; `hurtMarked` sends one a tick late, cut by the server's ground and gravity. `WallContact`: whether a body stands against a wall, which `horizontalCollision` does not say of a player on the server. `PulledBodies` ("customobjects/entity_projectile"): whom a string or bind draws in, also past the hold it puts on them.

Saved: "creature_orders", "creature_commander", "follower_settings", "creature_backpack", "creature_hiding" and "player_form" on the being, marked items in "jojo_ripples-server_data" (`ServerSavedData`).

Pitfalls:
- `CreatureBonds` answers on the server only; on a client every creature is unbonded.
- A Stand effect follows its target into a new body and finds the old one again after a rewind. One that belongs to the old body alone overrides `StandEffectInstance.onTargetTurned`.
- The server cannot push a steered player: their client reports the place. `PlayerSteering` sends the wish to that client.
- The borrowed player exists for one click. Whatever remembers them (a tamed animal, a bed, a lead) has to be given to the one behind them. A mob also lacks attributes of a player, such as the reach of a hand; asking for one ended the server once.
- A listener that removes another entity while a chunk is let go changes the list being walked: `EntitySectionWalkCopy` walks a copy.
- `ItemTracking` follows single items only, not stacks.
- Health that is not a number can never be ended. `NonFiniteGuard` refuses such amounts where they are taken.

## Resolve, arrow, disc and clothes ("mechanics", "item")
- `ResolveCounter`; `StandArrowItem` with `StandVirusActualEffect`; `StandDiscItem`.
- `ArrowStandCount`: the number in an Arrow's tooltip. The client asks for it while the tooltip shows, the server counts what the draw would draw from; until the first answer the line is left out.
- `ClothesItem`, `EntityClothesInventory`: what is worn. `ClothesSet`, `StoryCharacter`, `StoryPart`: data packs, "data/<namespace>/ripples_clothes". `ClothesArmorPriority`: clothes or armor. `ClothesLookPolicies` ("api/client/render"): whose clothes a disguise wears, and which lie under a suit and are not drawn. `SewingMachineBlock`, `MannequinEntity`.
- `SimpleTagKey`, `SimpleTagLoader`: the mod's own tags, "data/<namespace>/ripples_tags", among them what an arrow can give.

Saved: "humanoid_clothes" on the wearer; which Stands are held or lie on a disc in "jojo_ripples-stands_taken" (`ServerDuplicateCounter`), which the arrow asks.

Pitfalls:
- The arrow gives an add-on's Stand only if a file of the add-on names it in the tag. When the files were not read, only the core's Stands came.
- Clothes registries merge the same file of several packs (`MergingDatapackRegistry`); the game's own registries take the top one.

## Client, HUD and animation ("client")
- `ClientSetup`: the start on the client. `ClientProxy`: the player, camera and screens for code that runs on both sides. `ClientGlobals`, `ClientPowerCache`: what the local player sees, hears and can use. For a move ask it by the `AbilityId`: with several powers held that is the move's own power, by the `PowerClass` alone it is the chosen one.
- `PowerHud`, `PowerHudControlsElement`, `AbilitySelectionWheel`: bars, skill bar, wheel. The big energy bar is the chosen power's; the others held have small ones under it (`HeldEnergyRow`) while not at rest or just changed. A power with a bar of its own shows it only while chosen and gives its small one with `AbilityHud.addHeldEnergy`. An add-on's row of slots (`SkillBarExtraRow`) stands under the bar and in an arc of the wheel, or, joined, as the next slots of the Stand's bar and ring.
- `BarSelectionWheel`: the same wheel with the bars themselves in it (the Stand's, that of each other power held, none), open while `BarWheelKey` is held. `SkillBarChoices` says which there are (rules: `BarWheelRules`) and shows the one chosen, making its power the chosen one (`PlayerPower.choosePower`); it never calls the Stand nor takes it back. `SkillBarHiding`: the chosen bar not drawn; only the drawing may ask it.
- The arms' mode (the summon key with the variation key): `NoSummonStandType.StandHud` keeps it, `StandAwayMouseButtons` says when the arms take a click, `StandEntityAbility.armsForm` which move they can do, `ArmsModeMotion` how they come and go, `ArmsModePlace` where their joints are drawn (at the user's shoulders), `ArmsModePose` where they stay after a move, `GuardInView` how a guard shows in first person, `UsableInHand` which right clicks stay the player's, `KeptFinisherMeter` the finisher meter between two blows, `ClientGlobals.isStandRowShown` whether a HUD row of the Stand's stands. The server keeps no mode: each press says "by arms".
- A skill of the bar with the Stand away: `StandEntityAbility` summons for its own actions, `StandCalledByPress` asks again with the Stand there where the skill's conditions refuse it for want of one; a Stand that hands over a tool (`EntityStandType.handsOverItsTool`) comes first. No mouse button calls a Stand.
- `HudLayout`, `HudSpec`, `CoreHudSpecs`: where each HUD part stands. `HudFrame` is all the packing may read. An entity in a HUD layer is drawn through `HudEntityDepth`, or its armour sinks behind its body.
- `UiLook`, `ClassicLook`: the two looks. `JojoMenuTabs`: the pages of the menu.
- `StandEntityRenderer`, `PreFrameEntityAnimCalc`, `AnimationLoader`, `RotpAnimDefinition`: the Stand's body and its clips. `StandWeaponHolds`: a weapon in its hand, and `held_size`, the size of all it holds, for a Stand whose shape `StandEntityModel.heldSize` cannot read. `StandViewFade`: what is left of the own Stand's body and arms in first person, right at the camera and in the way; `StandEntityRenderer.fadesAtTheCamera` lets a renderer leave the first out.
- `ModShaders`, `StandSurfaceDraw`, `EntityMaskPostEffect`, `PostFxGl`: shaders and passes of our own.
- `WornPose` ("api/client/render"): lays a suit, a glove or a disguise on the wearer as drawn. A worn model that calls `setupAnim` in its layer comes apart from a body in a clip. `BodyJoints` beside it: the way to head, trunk, arm or leg for what a layer hangs there.
- `CosmosVoidShell`, `CosmosWall` ("client/cosmos"): the box a cosmos stands on under a shader pack. `CosmosWall` is that box as a pack may measure it: a dark one opens the pack's exposure until every creature is white. Only for a frame whose own paint is sure to cover it, and only where the bodies before it are opaque: it shows through half transparent ones, so King Crimson's erase keeps its dark shell.
- `SceneDepth`: the scene's depth, copied twice a frame for passes over the finished picture. `OpaqueScene` ("api/client/render"): when blocks and bodies are in the depth and water and glass are not, for an add-on's own copy.

Saved: nothing in the world; see the settings below.

Pitfalls:
- `HudSpec.Builder.visible` must be the very test the element's drawer makes, or room is kept for something not drawn.
- `HudElement.renderElement` can run some ticks after `shouldRender`: gnetum draws the HUD spread over several frames. Take the Stand, its user or the power there anew, once, and draw nothing when it is gone.
- The HUD packing runs in GameTests on a server too. It names no client class.
- A static holder must let go of the world on logging out, or the level that was left stays in memory.
- File names of pictures are formatted in the root locale: some languages write other digits, and a resource path refuses them.
- A directory in an atlas file counts for all mods. Name single pictures.
- With Sodium, a vertex consumer that wraps another has to let its raw writes through; `SodiumVertexWriterGuard` adds that to those in the mixin's list.
- With Iris installed, pack or no pack, no body is in the depth yet at `AFTER_BLOCK_ENTITIES`, nor in the first copy of `SceneDepth`. A new pass that needs the bodies asks `OpaqueScene.whenDrawn`.
- `EntityMaskPostEffect` cuts a body out of its mask by each material's own picture. A shine laid over whole faces must blend as the game's glint does, or it stands in the aura as a square.
- An effect of it that draws bodies anew (bent, dyed) takes them from `EntityMaskCompositeContext.copyScene`, never from the main target: under a pack or with Fabulous graphics the picture is elsewhere. Under a pack a Stand is in it only for `queueOverStands`, and is laid over whatever else is not in the pack's depth. What is no entity comes as a `MaskSubject`.
- A loader logs a file it cannot read and goes on. When it threw, one broken clothes model or data pack Stand ended the whole reload.

## Stand skins ("client/standskin")
- `StandSkinsLoader`, `StandSkinIndex`, `StandSkin`: skins from resource packs ("stand_skins"). `StandSkinPresets`: the skin chosen ahead for a Stand.

Saved: the chosen skin with the Stand, in `StandInstance`; presets in the client settings.

Pitfalls:
- Every resource reload makes new `StandSkin` objects. Keep the id, not the object.

## Structures and finds ("worldgen", "loot")
- `HamonTempleStructure`, `MeteoriteStructure`, `PillarmanTempleStructure`; `ConfiguredSpreadPlacement` with `StructureSpreadSettings`: how far apart.
- `ConfiguredChanceCondition` with `LootChanceSettings`: how often something is found.

Pitfalls:
- The spacing is read once, while a world loads. A changed setting counts from the next load on and only for chunks that are not generated yet.
- The numbers in the files count until the player changes the setting, so a data pack still has its say.

## Hooks into the game and other mods ("mixin", "modcompat")
- `RipplesMixinConfigPlugin` decides which mixins apply. `HookTarget`: a place in another mod's class that has to be there. `BossMixinGuard`, `IrisRenderMixinGuard`, `SodiumVertexWriterGuard`, `ConfigResetHooks`: the groups.
- `LogOnce`: one line for a fault that would come every tick.

Pitfalls:
- A mixin into another mod goes through `HookTarget`. Without it a renamed method loses the hook without a word, and a changed one can stop the game.
- The guard checks the parameters of a method as well; the mixin has to name them too, or it hits an overload.
- Mixins that need each other share one branch of the guard, all others have their own.

<!-- machine: packets -->
## Packets
- version "3", optional; to client: `ConfigEditorPackets.Reply`; to server: `ConfigEditorPackets.Request`
- version "41"; to client: 118 packets, registered in `PacketsRegister`; to server: 51 packets, registered in `PacketsRegister`
<!-- /machine -->
The numbers are counted from the registrations. `NetworkProtocolFingerprintSmokeTest` pins the version to a fingerprint of all lines that read or write packets and synced data. A packet encodes what it was given when it is made, not when the connection writes it: `TrEntityActionInstancePacket` and `ClAbilityInputPacket` keep bytes, because the action goes on changing and the connection writes on another thread, sometimes twice.

<!-- machine: saved -->
## Saved data
- World files: "jojo_ripples_player_vessels" (`PlayerVessels`), "jojo_ripples_lifeform_born_with_ability" (`BornWithAbilityKinds`), "jojo_ripples_gene_returns" (`LifeformCopyReturns`), "jojo_ripples-mr_president_room_state" (`MrPresidentRoomStateOwner`), "jojo_ripples-server_data" (`ServerSavedData`), "jojo_ripples_creature_owner_names" (`CreatureOwnerNames`), "rotp_history_noted_beings" (`NotedBeings`), "rotp_history_pending" (`PendingStore`), "jojo_ripples-stands_taken" (`ServerDuplicateCounter`), "jojo_ripples-stand_registry" (`PlayerStandRegistry`)
- On players and entities (attachments): "interplay_seen" (`CompoundTag`), "living_vars" (`JojoModLivingVariables`), "stand_power" (`StandPower`), "player_power" (`PlayerPower`), "weakness_suppressions" (`CompoundTag`, kept through death), "stand_slots" (`StandSlotHolder`), "living_action", "humanoid_clothes" (`EntityClothesInventory`), "kb_impact" (`KnockbackCollisionImpact`), "possession" (`LivingComponentPossession`), "entity_custom_effects" (`EntityCustomEffectsMap`), "silver_chariot_state" (`SilverChariotState`), "vampirism_state" (`VampirismState`, kept through death), "hamon_charge" (`EntityHamonChargeState`), "projectile_hamon_charge" (`ProjectileHamonChargeState`), "hamon_hypnosis_state" (`HamonHypnosisState`), "ge_lifeshot_state" (`GELifeshotState`), "ge_stuck_objects_state" (`GEStuckObjectsState`), "ge_lifeform_state" (`GoldExperienceLifeformState`), "ge_product_effects" (`GEProductEffectsState`), "player_broadcasted_settings" (`PlayerClientBroadcastedSettings`), "player_coffin_sleep" (`PlayerCoffinSleepData`), "player_one_time_notifications" (`PlayerOneTimeNotifications`, kept through death), "stands_got_from_arrow" (kept through death), "time_stop_prev_no_ai", "creature_orders" (`CreatureOrderState`), "creature_commander" (`CommanderState`, kept through death), "follower_settings" (`FollowerSettings`), "creature_backpack" (`CreatureBackpack`), "creature_hiding" (`CreatureHiding`), "player_form" (`State`), "stopped_updates" (`Pending`), "broken_blocks" (`BrokenBlocksChunkData`), "history_patch_seq", "history_area_seq"
<!-- /machine -->
"stopped_updates", "broken_blocks", "history_patch_seq" and "history_area_seq" are on chunks. `StandPower` and `PlayerPower` carry their data over a death themselves, as the settings for keeping powers say. A power whose mod is missing keeps its data as it was read.

<!-- machine: settings -->
## Settings
- "jojo_ripples-common.toml": `JojoModConfig`, 82 settings in standBodyScale, Keep Powers After Death, Structures Spawn, Loot, Stand settings, Stand Progression, Stand uniqueness, Time Stop, suspension, Hamon settings
- "jojo-ripples-interplay.toml": `InterplayConfig`, 4 settings in interplay
- "jojo_ripples-lifeforms.toml": `LifeformBudgetConfig`, 4 settings in goldExperience, humanoidBody, lifeformPoints
- "jojo_ripples-history.toml": `HistorySettings`, 11 settings in Whole-world rewind, Fate ledger
<!-- /machine -->
`InterplayConfig` is a server file, which clients are sent; the other three are common files. Not in a TOML file:
- `ClientModSettings`: the player's own, "config/jojo_rotp/client_settings.json", with the HUD layout, `StandSkinPresets` and `StandAuraSettings`, whose looks are one table in `StandAuraLook`; `TutorialProgress` beside it. What the server has to know of them goes over as `PlayerClientBroadcastedSettings`.
- `StandConfigCatalog`: a Stand's stats and tuning, in the world's "jojoconfig" data pack.
- Screens: `ModConfigScreen`, in the classic look `ClassicConfigScreen`. The server's side is `CommonConfigEditor`; `AddonConfigCatalog` lists every add-on with a settings file.

`CommonConfigEditor` computes and saves the list of banned Stands under the lock of the config loader. Without it the file watcher can put the old list back in between.

<!-- machine: tests -->
## Tests
- GameTests: runBodyScaleGameTestServer, runGoldExperiencePackedExclusionsGameTestServer, runBackendConfigGameTestServer, runLimitCompatGameTestServer
- All of them: gradlew check
<!-- /machine -->
Most GameTests in "src/main" run on runGameTestServer_ROTP. Tests in "src/backendConfigTest" and "src/limitCompat" have their own servers. Start runGameTestServer_ROTP and runGoldExperiencePackedExclusionsGameTestServer by name. The other three servers run with "check".
- "src/test" holds plain programs, no GameTests: `RotpAddonApiSmokeTest` (the API's names and features), `NetworkPayloadSafetySmokeTest` (packets) and the client's. Each has a task in "build.gradle" and runs with "check" only if "check" depends on that task; two once ran nowhere because it did not.
- `StandTaskTargetOffsetGameTests.withStand`: a scene with a Stand and its user that takes its things away. `GameTestDeaths`: a death with its drops. For add-ons too: `GameTestPlayers.addServerPlayer`, a real server player; `GameTestClientPackets`, what its client sends; `GameTestClientLevel`, the client's half of a tick, without a client.
- "src/limitCompat" has stand-ins with the ids of real mods. Only its own server may load them.

## Traps
- A change to a line that reads or writes a packet changes the fingerprint: raise `PacketsRegister.NETWORK_PROTOCOL_VERSION` and pin the new pair.
- GameTest scenes stand 6 blocks apart and are not cleared in between. Look for the shot of your own Stand, not for any shot near by, and take away what the scene made.
- A chunk ticks its entities before its block entities. A test that needs a furnace waits for both.
- Every GameTest server deletes its config folder before it starts, so a value written there by hand is gone.
- The folder "addons" in this repository is a build of its own that includes the core. The core's build does not touch it.
- "/jojo_ripples history_survey" makes one of every block entity and entity and tells how a rewind brings it back; the game stands still meanwhile.

## Related modules
- Every add-on. Nearly all of them also import classes outside "api", so a change in "powersystem", "impl", "subsystems", "client", "mechanics" or "init" has to compile against them too.
- `rotp-the-world-over-heaven` is the host of `OverwriteProviders`. `rotp-gold-experience-requiem` posts `ZeroingEvent` and `StandNullificationEvent`. King Crimson, Made in Heaven, Mandom and Bites the Dust answer each other through "api/time" and "api/history".
- Other mods with hooks of their own here: Iris, Sodium, Alex's Caves, Confluence and more in "mixin/modcompat" and "modcompat".
