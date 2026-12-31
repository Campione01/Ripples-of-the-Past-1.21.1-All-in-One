package rotp.core;

import rotp.core.config.editor.ConfigEditorPackets;
import rotp.core.api.sinner.SinnerQuotasPayload;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.explosion.CustomExplosionPacket;
import rotp.core.entityattachment.custom_effect.TrEntityCustomEffectsPacket;
import rotp.core.entityattachment.custom_effect.sync.TrStandEffectSynchedDataPacket;
import rotp.core.mechanics.clothes.TrClothesItemsPacket;
import rotp.core.mechanics.clothes.sewing.ClSetSewingMachineItemPacket;
import rotp.core.mechanics.resolve.ResolveBoostsPacket;
import rotp.core.mechanics.resolve.TrResolvePacket;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.c2s.ClAimTargetPacket;
import rotp.core.network.c2s.ClAngeloRockButtonPacket;
import rotp.core.network.c2s.ClBroadcastedModSettingsPacket;
import rotp.core.network.c2s.ClDebugCommandPacket;
import rotp.core.network.c2s.ClGELifeformButtonPacket;
import rotp.core.network.c2s.ClGEMetLifeformPacket;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.network.c2s.ClGELifeformRosterPacket;
import rotp.core.network.c2s.ClBirthPresetPacket;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.network.c2s.ClPhotoAssignIdPacket;
import rotp.core.network.c2s.ClPhotoRequestPacket;
import rotp.core.network.c2s.ClPhotoSaveDataPacket;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.network.c2s.ClRPSPickThoughtsPacket;
import rotp.core.network.c2s.ClRemovePlayerSoulEntityPacket;
import rotp.core.network.c2s.ClLeavesGliderColorPacket;
import rotp.core.network.c2s.ClSetStandSkinPacket;
import rotp.core.network.c2s.ClSoulRotationPacket;
import rotp.core.network.c2s.ClStandEjectPacket;
import rotp.core.network.c2s.ClWalkmanControlsPacket;
import rotp.core.network.s2c.ArrowStandCountPacket;
import rotp.core.network.s2c.BloodParticlesPacket;
import rotp.core.network.s2c.BrokenBlocksParticlesAndSoundsPacket;
import rotp.core.network.s2c.CommonConfigPacket;
import rotp.core.network.s2c.DatapackStandsPacket;
import rotp.core.network.s2c.DeflectedBulletPacket;
import rotp.core.network.s2c.EntitySyncMotionBypassingPacket;
import rotp.core.network.s2c.ItemBreakVisualsPacket;
import rotp.core.network.s2c.KnockbackResTickPacket;
import rotp.core.network.s2c.PhotoDataPacket;
import rotp.core.network.s2c.PhotoForOtherPlayerPacket;
import rotp.core.network.s2c.PhotoIdAssignedPacket;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.network.s2c.RPSGameStatePacket;
import rotp.core.network.s2c.RPSOpponentPickThoughtsPacket;
import rotp.core.network.s2c.ResetSyncedCommonConfigPacket;
import rotp.core.network.s2c.ServerIdPacket;
import rotp.core.network.s2c.StandAssignmentDataPacket;
import rotp.core.network.s2c.SoulSpawnPacket;
import rotp.core.network.s2c.SkippedStandProgressionPacket;
import rotp.core.network.s2c.StandEntitySoundPacket;
import rotp.core.network.s2c.StandFullClearPacket;
import rotp.core.network.s2c.StandSkinSoundPacket;
import rotp.core.network.s2c.TrAbilityUsePacket;
import rotp.core.network.s2c.TrAimTargetPacket;
import rotp.core.network.s2c.TrBarrageHitSoundPacket;
import rotp.core.network.s2c.TrEntitySpecialEffectPacket;
import rotp.core.network.s2c.TrHamonParticlesPacket;
import rotp.core.network.s2c.TrPillarmanParticlesPacket;
import rotp.core.network.s2c.TrAfkMenacingParticlePacket;
import rotp.core.network.s2c.TrDirectEntityDataPacket;
import rotp.core.network.s2c.TrDirectEntityPosPacket;
import rotp.core.network.s2c.TrDyingBodyTimerPacket;
import rotp.core.network.s2c.StandOxygenTankPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket;
import rotp.core.network.s2c.TrGELifeformRosterPacket;
import rotp.core.network.s2c.TrBirthPresetPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.network.s2c.TrTargetMarksPacket;
import rotp.core.network.s2c.TrGESplitConsciousnessPacket;
import rotp.core.network.s2c.TrGEStuckObjectsPacket;
import rotp.core.network.s2c.TrNonEntityStandSummonPacket;
import rotp.core.network.s2c.TrPlayerCoffinSleepPacket;
import rotp.core.network.s2c.TrPlayerModSettingsPacket;
import rotp.core.network.s2c.TrPowerDataPacket;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.network.s2c.TrTimeStopMovementGrantPacket;
import rotp.core.network.s2c.TrTemporalSuspensionPacket;
import rotp.core.network.s2c.TrTimeStopPlayerStatePacket;
import rotp.core.network.s2c.TrZeroingSpectatorAccessPacket;
import rotp.core.network.s2c.TrPowerStandInstancePacket;
import rotp.core.network.s2c.TrPowerTypePacket;
import rotp.core.network.s2c.TrRefreshMovementInTimeStopPacket;
import rotp.core.network.s2c.TrResetDeathTimePacket;
import rotp.core.network.s2c.TrSetStandEntityPacket;
import rotp.core.network.s2c.TrStandAwakeningStagePacket;
import rotp.core.network.s2c.TrStandSkinPacket;
import rotp.core.network.s2c.TrSyncStandOffsetPacket;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionInstancePacket;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionPhaseTimePacket;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionTargetPacket;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionWithOBBSyncPacket;
import rotp.core.powersystem.entityaction.syncdata.TrActionSynchedDataPacket;
import rotp.core.powersystem.playerpower.packet.ClChoosePlayerPowerPacket;
import rotp.core.powersystem.playerpower.packet.TrPlayerPowerLeapCooldownPacket;
import rotp.core.powersystem.standpower.StandAwakeningDataPacket;
import rotp.core.powersystem.standpower.packet.StandExpPacket;
import rotp.core.powersystem.standpower.packet.TrStandAbilityCooldownPacket;
import rotp.core.powersystem.standpower.packet.TrStandLeapCooldownPacket;
import rotp.core.powersystem.standpower.packet.TrStaminaPacket;
import rotp.core.powersystem.unlockableskill.ClLearnSkillPacket;
import rotp.core.subsystems.entity_externalcontainer._stand.input.ClStandItemInputPacket;
import rotp.core.subsystems.entity_externalcontainer.packet.ClExtendedContainerClickPacket;
import rotp.core.subsystems.entity_externalcontainer.packet.ExternalContainerClosePacket;
import rotp.core.subsystems.entity_externalcontainer.packet.ExternalContainerOpenPacket;
import rotp.core.subsystems.entity_externalcontainer.packet.ExternalContainerSyncSetContentPacket;
import rotp.core.subsystems.entity_externalcontainer.packet.ExternalContainerSyncSetDataPacket;
import rotp.core.subsystems.entity_externalcontainer.packet.ExternalContainerSyncSetSlotPacket;
import rotp.core.subsystems.entity_grab.TrSetGrabbedEntityPacket;
import rotp.core.subsystems.entity_possessionv2.TrPossessEntityPacket;
import rotp.core.subsystems.entity_puppetcontrol.SetClientControllerPacket;
import rotp.core.subsystems.entity_puppetcontrol.client.SteeredBodyRestPacket;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClControlledMobCommandPacket;
import rotp.core.subsystems.entity_puppetcontrol.client.mob.ClMobControlMovementPacket;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayerKeysPacket;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClStandManualMovementPacket;
import rotp.core.subsystems.movement_input_sync.ClPlayerMovementInputPacket;
import rotp.core.subsystems.movement_input_sync.TrPlayerMovementInputPacket;
import rotp.core.subsystems.playersteering.OwnKeysPacket;
import rotp.core.subsystems.entity_useitem.ClStandClickPacket;
import rotp.core.subsystems.itemtracking.TrackedItemPacket;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenChunkBlocksPacket;
import rotp.core.impl.stands.crazydiamond.brokenblocks.CDBlocksRestoredPacket;
import rotp.core.impl.powers.hamon.ClHamonAbandonButtonPacket;
import rotp.core.impl.powers.hamon.ClHamonBarPacket;
import rotp.core.impl.powers.hamon.ClHamonDoubleShiftPressPacket;
import rotp.core.impl.powers.hamon.ClHamonInteractAskTeacherPacket;
import rotp.core.impl.powers.hamon.ClHamonInteractTeachPacket;
import rotp.core.impl.powers.hamon.ClHamonMeditationPacket;
import rotp.core.impl.powers.hamon.ClHamonPickTechniquePacket;
import rotp.core.impl.powers.hamon.ClHamonResetSkillsButtonPacket;
import rotp.core.impl.powers.hamon.ClHamonStopWallClimbPacket;
import rotp.core.impl.powers.hamon.ClHamonWallClimbMovementPacket;
import rotp.core.impl.powers.hamon.ClHamonWindowOpenedPacket;
import rotp.core.impl.powers.hamon.HamonExercisesPacket;
import rotp.core.impl.powers.hamon.HamonStatFeedbackPacket;
import rotp.core.impl.powers.hamon.HamonTeachersSkillsPacket;
import rotp.core.impl.powers.hamon.HamonUiEffectPacket;
import rotp.core.impl.powers.hamon.TrHamonLiquidWalkingPacket;
import rotp.core.impl.powers.hamon.TrHamonMeditationPacket;
import rotp.core.impl.powers.hamon.TrHamonEntityChargePacket;
import rotp.core.impl.powers.hamon.TrHamonSyncPlayerLearnerPacket;
import rotp.core.impl.powers.hamon.TrHamonTeacherScreenPacket;
import rotp.core.impl.powers.hamon.TrHamonWallClimbingPacket;
import rotp.core.impl.powers.hamon.TrHamonWallClimbMovementPacket;
import rotp.core.impl.powers.hamon.sunburst.TrSunburstPacket;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.core.api.interplay.InterplayCuePayload;
import rotp.core.api.interplay.MoisturePayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.HandlerThread;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public class PacketsRegister {
	// 6: resolveboost carries maxAchievedValue; the synced special_action registry has stand_entity_block
	// 7: knockbackrestick (1.16 KnockbackResTickPacket), serverid (1.16 ServerIdPacket)
	// 11: trafkmenacing carries the idle player's UUID
	// 12: the Hamon tracking sync carries the technique the aura remembers
	// 13: actiontarget, the targets the server changes while an action runs (1.16 TrStandTaskTargetPacket)
	// 14: the Stand data sync carries the highest Resolve level reached
	// 15: standawakestage, a Stand user's awakening stage for the players tracking it
	// 16: the action sync packets (entity action, phase time, actiontarget, action synched data, obbsync) carry the
	// performer's action slot (LivingComponentAction#slotId)
	// 17: a Gold Experience lifeform's effect tells its user's client when it was created
	// 18: the synced special_action registry has jojo_pose; serverbound clmaptable, clmapdata (explorer map) and cljjpose
	// (JoJo pose)
	// 19: clientbound phantommoment (a recorded moment shown as a phantom)
	// 20: phantommoment carries its id and its source; clientbound phantomwithdraw takes moments back
	// 21: temporal slots have owner snapshots and checked presses; time stop player state carries frozen view
	// 26: the lifeform gene library includes its hidden count.
	// 27: NeoForge attachments sync player vessels and forms.
	// 28: time stop movement and player state carry exact target releases.
	// 29: clientbound timeflow_vehicle and timeflow_vehicle_pose (boats and minecarts a time-flow field moves) and
	// timeflow_entity (the rate of an entity whose whole ticks the server runs at one).
	// 30: the time stop instance packet says whether the stop may be extended when its time runs out.
	// 31: R775 body scale: the synced common config carries the scale settings, trhamonparticles its effect scale,
	// scaled projectiles and Stands sync their sizes, and two projectiles spawn with their scales.
	// 32: clientbound time_fields and time_phases carry scoped field geometry and executed extras.
	// 33: R775 small-body block breaking: the synced common config carries the block Power rank settings.
	// 34: clientbound interplay cues and elemental state.
	// 35: Create Lifeform sends the chosen appearance and baby flag with its extra input.
	// 36: the lifeform picker and owner sync carry appearance and age.
	// 37: serverbound cl_stand_eject (a player ejects his own Stand disc); the synced common config carries
	// playersCanEjectStandDisc.
	// 38: clientbound soul_descent: a soul coming down onto its body (rotp.core.api.soul.SoulDescent).
	// 39: the synced common config carries strictMeleeStandDistance and limitMeleeStandReach.
	// 40: a soul spawns with its ground anchor, ascent yaw and slant (SoulEntity spawn data).
	// 41: a follower's panel opens with the ids of its worn slots (FollowerMenu).
	// 41: a steered creature's keys come with every step and its buttons are commands of their own; serverbound
	// steered_player_keys and held_player_keys, clientbound steered_body_rest and the held_player_state attachment (a mind
	// in a player's body); Hierophant Green's puppet effect syncs how firmly it holds on.
	// 42: the synced common config carries soulAscensionSkip and playerArrowPoolBlacklist; clsoulskip lets a dead player go on before their soul's end,
	// and a soul let go spawns with its player's profile and size. Serverbound cl_hamon_bar (the Hamon bar is open); the Hamon
	// tracking sync carries it with the ticks left of the aura after a technique, a Hamon charge its spark. Clientbound
	// tr_sunburst (an undead body burnt open by its own Hamon). A Stand syncs when its finisher meter's hold begins anew, and
	// clsignal tells that the arms' mode is over. clsignal also asks how many Stands an Arrow could give, and clientbound
	// arrow_stand_count answers. Clientbound motion_impulse: what somebody else's power adds to a player's own steps.
	// NetworkProtocolFingerprintSmokeTest pins this version to the fingerprint of the wire code.
	public static final String NETWORK_PROTOCOL_VERSION = "42";

	public static void register(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar(NETWORK_PROTOCOL_VERSION);
		ConfigEditorPackets.register(registrar);
		registrar.playToClient(MoisturePayload.TYPE, MoisturePayload.STREAM_CODEC, MoisturePayload::handle);
		registrar.playToClient(InterplayCuePayload.TYPE, InterplayCuePayload.STREAM_CODEC, InterplayCuePayload::handle);
		registrar.playToClient(rotp.core.network.s2c.TrTimeFieldsPacket.TYPE,
				rotp.core.network.s2c.TrTimeFieldsPacket.STREAM_CODEC, rotp.core.network.s2c.TrTimeFieldsPacket::handle);
		registrar.playToClient(rotp.core.network.s2c.TrTimePhasesPacket.TYPE,
				rotp.core.network.s2c.TrTimePhasesPacket.STREAM_CODEC, rotp.core.network.s2c.TrTimePhasesPacket::handle);
		registrar.executesOn(HandlerThread.NETWORK).playToClient(
				SinnerQuotasPayload.TYPE, SinnerQuotasPayload.STREAM_CODEC, SinnerQuotasPayload::handle);
		registrar.playToClient(rotp.core.network.s2c.SoulDescentPayload.TYPE,
				rotp.core.network.s2c.SoulDescentPayload.STREAM_CODEC, rotp.core.network.s2c.SoulDescentPayload::handle);
		registrar.playToClient(rotp.core.network.s2c.MotionImpulsePayload.TYPE,
				rotp.core.network.s2c.MotionImpulsePayload.STREAM_CODEC, rotp.core.network.s2c.MotionImpulsePayload::handle);
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClAbilityInputPacket.Handler(JojoMod.resLoc("clkey")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClNoParamsPacket.Handler(JojoMod.resLoc("clsignal")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClGELifeformButtonPacket.Handler(JojoMod.resLoc("cl_ge_lifeform")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClGEMetLifeformPacket.Handler(JojoMod.resLoc("cl_ge_met_lifeform")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClGELifeformUiPacket.Handler(JojoMod.resLoc("cl_ge_lifeform_ui")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClGELifeformRosterPacket.Handler(JojoMod.resLoc("cl_ge_lifeform_roster")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClBirthPresetPacket.Handler(JojoMod.resLoc("cl_birth_preset")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClFollowerPanelPacket.Handler(JojoMod.resLoc("cl_follower_panel")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClAngeloRockButtonPacket.Handler(JojoMod.resLoc("cl_angelo_rock_button")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClRPSGameInputPacket.Handler(JojoMod.resLoc("cl_rps_game_input")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClRPSPickThoughtsPacket.Handler(JojoMod.resLoc("cl_rps_pick_thoughts")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClAimTargetPacket.Handler(JojoMod.resLoc("clientaim")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClLearnSkillPacket.Handler(JojoMod.resLoc("cllearnskill")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClChoosePlayerPowerPacket.Handler(JojoMod.resLoc("cl_choose_player_power")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonPickTechniquePacket.Handler(JojoMod.resLoc("cl_hamon_pick_technique")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonResetSkillsButtonPacket.Handler(JojoMod.resLoc("cl_hamon_reset_skills")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonWindowOpenedPacket.Handler(JojoMod.resLoc("cl_hamon_window_opened")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonMeditationPacket.Handler(JojoMod.resLoc("cl_hamon_meditation")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonAbandonButtonPacket.Handler(JojoMod.resLoc("cl_hamon_abandon")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonDoubleShiftPressPacket.Handler(JojoMod.resLoc("cl_hamon_double_shift")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonBarPacket.Handler(JojoMod.resLoc("cl_hamon_bar")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonInteractAskTeacherPacket.Handler(JojoMod.resLoc("cl_hamon_interact_ask_teacher")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonInteractTeachPacket.Handler(JojoMod.resLoc("cl_hamon_interact_teach")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonStopWallClimbPacket.Handler(JojoMod.resLoc("cl_hamon_stop_wall_climb")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClHamonWallClimbMovementPacket.Handler(JojoMod.resLoc("cl_hamon_wall_climb_moving")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClSetStandSkinPacket.Handler(JojoMod.resLoc("clskin")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClStandEjectPacket.Handler(JojoMod.resLoc("cl_stand_eject")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClBroadcastedModSettingsPacket.Handler(JojoMod.resLoc("clbroadcastedsettings")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClStandManualMovementPacket.Handler(JojoMod.resLoc("clstandmove")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new StandManualInput.ShiftPacket.Handler());
		registerPacket(registrar, PayloadRegistrar::playToServer, new StandManualInput.VariationKeyPacket.Handler());
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClMobControlMovementPacket.Handler(JojoMod.resLoc("clmobctrlmove")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClControlledMobCommandPacket.Handler(JojoMod.resLoc("clmobitemslot")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new SteeredPlayerKeysPacket.Handler(JojoMod.resLoc("steered_player_keys")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClStandClickPacket.Handler(JojoMod.resLoc("clstandclick")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClDebugCommandPacket.Handler(JojoMod.resLoc("cldebug")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClStandItemInputPacket.Handler(JojoMod.resLoc("clstanditem")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClSetSewingMachineItemPacket.Handler(JojoMod.resLoc("clsewingitem")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClExtendedContainerClickPacket.Handler(JojoMod.resLoc("clslotclick")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClSoulRotationPacket.Handler(JojoMod.resLoc("clsoulrot")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClRemovePlayerSoulEntityPacket.Handler(JojoMod.resLoc("clsoulskip")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClLeavesGliderColorPacket.Handler(JojoMod.resLoc("clglidercolor")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClWalkmanControlsPacket.Handler(JojoMod.resLoc("clwalkman")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClPhotoAssignIdPacket.Handler(JojoMod.resLoc("clphotoid")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClPhotoSaveDataPacket.Handler(JojoMod.resLoc("clphotosave")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClPhotoRequestPacket.Handler(JojoMod.resLoc("clphotorequest")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new ClPlayerMovementInputPacket.Handler(JojoMod.resLoc("clmovinput")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new OwnKeysPacket.Handler(JojoMod.resLoc("held_player_keys")));
		// OFFMENUS: the cartography table's explorer map mode
		registerPacket(registrar, PayloadRegistrar::playToServer, new rotp.core.mechanics.explorer_map_creation.ClExplorerMapModePacket.Handler(JojoMod.resLoc("clmaptable")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new rotp.core.mechanics.explorer_map_creation.ClExplorerMapDataPacket.Handler(JojoMod.resLoc("clmapdata")));
		// OFFPOSES: a player strikes or ends a JoJo pose
		registerPacket(registrar, PayloadRegistrar::playToServer, new rotp.core.mechanics.jojopose.ClJojoPosePacket.Handler(JojoMod.resLoc("cljjpose")));

		registerPacket(registrar, PayloadRegistrar::playToClient, new DatapackStandsPacket.Handler(JojoMod.resLoc("datastands")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new CommonConfigPacket.Handler(JojoMod.resLoc("commonconfig")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ResetSyncedCommonConfigPacket.Handler(JojoMod.resLoc("resetcommonconfig")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrAbilityUsePacket.Handler(JojoMod.resLoc("abilityuse")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrEntityActionInstancePacket.Handler(JojoMod.resLoc("action")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrActionSynchedDataPacket.Handler(JojoMod.resLoc("actiondata")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrEntityActionPhaseTimePacket.Handler(JojoMod.resLoc("actionphase")));
        registerPacket(registrar, PayloadRegistrar::playToClient, new TrEntityActionWithOBBSyncPacket.Handler(JojoMod.resLoc("obbsync")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrEntityActionTargetPacket.Handler(JojoMod.resLoc("actiontarget")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandExpPacket.Handler(JojoMod.resLoc("standxp")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPowerStandInstancePacket.Handler(JojoMod.resLoc("standinst")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandFullClearPacket.Handler(JojoMod.resLoc("standfullclear")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new SkippedStandProgressionPacket.Handler(JojoMod.resLoc("standprogressionskipped")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPowerTypePacket.Handler(JojoMod.resLoc("plpowertype")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPowerDataPacket.Handler(JojoMod.resLoc("powerdata")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPlayerPowerLeapCooldownPacket.Handler(JojoMod.resLoc("playerleapcd")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPlayerCoffinSleepPacket.Handler(JojoMod.resLoc("coffinsleep")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonLiquidWalkingPacket.Handler(JojoMod.resLoc("tr_hamon_liquid_walking")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonEntityChargePacket.Handler(JojoMod.resLoc("tr_hamon_entity_charge")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrSunburstPacket.Handler(JojoMod.resLoc("tr_sunburst")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonMeditationPacket.Handler(JojoMod.resLoc("tr_hamon_meditation")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonWallClimbingPacket.Handler(JojoMod.resLoc("tr_hamon_wall_climbing")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonWallClimbMovementPacket.Handler(JojoMod.resLoc("tr_hamon_wall_climb_moving")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonSyncPlayerLearnerPacket.Handler(JojoMod.resLoc("tr_hamon_sync_player_learner")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonTeacherScreenPacket.Handler(JojoMod.resLoc("tr_hamon_teacher_screen")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new HamonTeachersSkillsPacket.Handler(JojoMod.resLoc("hamon_teachers_skills")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new HamonExercisesPacket.Handler(JojoMod.resLoc("hamon_exercises")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new HamonStatFeedbackPacket.Handler(JojoMod.resLoc("hamon_stat_feedback")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new HamonUiEffectPacket.Handler(JojoMod.resLoc("hamon_ui_effect")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrSetStandEntityPacket.Handler(JojoMod.resLoc("standentity")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrNonEntityStandSummonPacket.Handler(JojoMod.resLoc("nestandsummon")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrEntityCustomEffectsPacket.Handler(JojoMod.resLoc("standeffect")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrStandEffectSynchedDataPacket.Handler(JojoMod.resLoc("steffdata")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrStaminaPacket.Handler(JojoMod.resLoc("stamina")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrStandLeapCooldownPacket.Handler(JojoMod.resLoc("standleapcd")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrStandAbilityCooldownPacket.Handler(JojoMod.resLoc("standabilitycd")));
		registerPacket(registrar.optional(), PayloadRegistrar::playToClient,
				new TrStandAbilityCooldownPacket.Handler(JojoMod.resLoc("standabilitycd_tail"), true));
		registerPacket(registrar, PayloadRegistrar::playToClient, new SoulSpawnPacket.Handler(JojoMod.resLoc("soulspawn")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrResolvePacket.Handler(JojoMod.resLoc("resolve")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ResolveBoostsPacket.Handler(JojoMod.resLoc("resolveboost")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandAwakeningDataPacket.Handler(JojoMod.resLoc("standawake")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrStandAwakeningStagePacket.Handler(JojoMod.resLoc("standawakestage")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrAimTargetPacket.Handler(JojoMod.resLoc("aim")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPlayerModSettingsPacket.Handler(JojoMod.resLoc("trplayersettings")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new PlayVoiceLinePacket.Handler(JojoMod.resLoc("voiceline")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new PhotoIdAssignedPacket.Handler(JojoMod.resLoc("photoid")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new PhotoDataPacket.Handler(JojoMod.resLoc("photodata")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new PhotoForOtherPlayerPacket.Handler(JojoMod.resLoc("photoother")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ServerIdPacket.Handler(JojoMod.resLoc("serverid")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandAssignmentDataPacket.Handler(JojoMod.resLoc("standassign")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ArrowStandCountPacket.Handler(JojoMod.resLoc("arrow_stand_count")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrTimeStopInstancePacket.Handler(JojoMod.resLoc("trtimestopinstance")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrTimeStopMovementGrantPacket.Handler(JojoMod.resLoc("trtimestopmovementgrant")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrTemporalSuspensionPacket.Handler());
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrTimeStopPlayerStatePacket.Handler(JojoMod.resLoc("trtimestopplayerstate")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrZeroingSpectatorAccessPacket.Handler(JojoMod.resLoc("zeroing_spectator_access")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrRefreshMovementInTimeStopPacket.Handler(JojoMod.resLoc("trrefreshmovementintimestop")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrTimeFlowVehiclePacket.Handler(JojoMod.resLoc("timeflow_vehicle")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrTimeFlowVehiclePosePacket.Handler(JojoMod.resLoc("timeflow_vehicle_pose")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrTimeFlowEntityPacket.Handler(JojoMod.resLoc("timeflow_entity")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrGELifeformStatePacket.Handler(JojoMod.resLoc("gelifeformstate")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrGELifeformRosterPacket.Handler(JojoMod.resLoc("gelifeformroster")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrBirthPresetPacket.Handler(JojoMod.resLoc("birth_preset")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrFollowerRosterPacket.Handler(JojoMod.resLoc("follower_roster")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrTargetMarksPacket.Handler(JojoMod.resLoc("target_marks")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrGESplitConsciousnessPacket.Handler(JojoMod.resLoc("ge_split_consciousness")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrGEStuckObjectsPacket.Handler(JojoMod.resLoc("gestuck")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrDyingBodyTimerPacket.Handler(JojoMod.resLoc("dyingbodytimer")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandOxygenTankPacket.Handler(JojoMod.resLoc("stand_oxygen_tank")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrStandSkinPacket.Handler(JojoMod.resLoc("standskin")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandSkinSoundPacket.Handler(JojoMod.resLoc("standsound")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new StandEntitySoundPacket.Handler(JojoMod.resLoc("standsound2")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrBarrageHitSoundPacket.Handler(JojoMod.resLoc("barragehitsound")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrEntitySpecialEffectPacket.Handler(JojoMod.resLoc("trspecialeffect")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrHamonParticlesPacket.Handler(JojoMod.resLoc("trhamonparticles")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPillarmanParticlesPacket.Handler(JojoMod.resLoc("trpillarmanparticles")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrAfkMenacingParticlePacket.Handler(JojoMod.resLoc("trafkmenacing")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new RPSGameStatePacket.Handler(JojoMod.resLoc("rps_game_state")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new RPSOpponentPickThoughtsPacket.Handler(JojoMod.resLoc("rps_opponent_pick_thoughts")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.impl.stands.boyiiman.BoyIIManTheftSyncPacket.Handler(JojoMod.resLoc("boy_ii_man_theft")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.impl.stands.boyiiman.BoyIIManAbilityMessagePacket.Handler(JojoMod.resLoc("boy_ii_man_ability_message")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.mrpresident.MrPresidentShakePacket.Handler(JojoMod.resLoc("mr_president_shake")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrSyncStandOffsetPacket.Handler(JojoMod.resLoc("standoffset")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrSetGrabbedEntityPacket.Handler(JojoMod.resLoc("grab")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPlayerMovementInputPacket.Handler(JojoMod.resLoc("movinput")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrDirectEntityDataPacket.Handler(JojoMod.resLoc("directdata")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrDirectEntityPosPacket.Handler(JojoMod.resLoc("directpos")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new SetClientControllerPacket.Handler(JojoMod.resLoc("ctrltarget")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new SteeredBodyRestPacket.Handler(JojoMod.resLoc("steered_body_rest")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrPossessEntityPacket.Handler(JojoMod.resLoc("possess")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new CustomExplosionPacket.Handler(JojoMod.resLoc("expl")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new BrokenBlocksParticlesAndSoundsPacket.Handler(JojoMod.resLoc("blbreak")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrackedItemPacket.Handler(JojoMod.resLoc("itemtrack")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrClothesItemsPacket.Handler(JojoMod.resLoc("clothes")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ExternalContainerOpenPacket.Handler(JojoMod.resLoc("extcopen")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ExternalContainerClosePacket.Handler(JojoMod.resLoc("extcclose")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ExternalContainerSyncSetSlotPacket.Handler(JojoMod.resLoc("extcslot")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ExternalContainerSyncSetContentPacket.Handler(JojoMod.resLoc("extccont")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ExternalContainerSyncSetDataPacket.Handler(JojoMod.resLoc("extcdata")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new EntitySyncMotionBypassingPacket.Handler(JojoMod.resLoc("motfix")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new TrResetDeathTimePacket.Handler(JojoMod.resLoc("undeath")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new KnockbackResTickPacket.Handler(JojoMod.resLoc("knockbackrestick")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new DeflectedBulletPacket.Handler(JojoMod.resLoc("projdefl")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new BloodParticlesPacket.Handler(JojoMod.resLoc("blood")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.ScreenSplashPacket.Handler(JojoMod.resLoc("screensplash")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new BrokenChunkBlocksPacket.Handler(JojoMod.resLoc("brokenblocks")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new CDBlocksRestoredPacket.Handler(JojoMod.resLoc("restoreblocks")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new ItemBreakVisualsPacket.Handler(JojoMod.resLoc("itemparticle")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.PhantomMomentPayload.Handler(JojoMod.resLoc("phantommoment")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.PhantomWithdrawPayload.Handler(JojoMod.resLoc("phantomwithdraw")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrStandSlotPacket.Handler(JojoMod.resLoc("standslot")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.SimpleTagSyncPacket.Handler(JojoMod.resLoc("simpletags")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrCreatureSquadPacket.Handler(JojoMod.resLoc("creature_squad")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new rotp.core.network.c2s.ClGELifeformPointQueryPacket.Handler(JojoMod.resLoc("cl_ge_lifeform_point_query")));
		registerPacket(registrar, PayloadRegistrar::playToServer, new rotp.core.network.c2s.ClGELifeformGenePacket.Handler(JojoMod.resLoc("cl_ge_lifeform_gene")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrGELifeformPointDetailPacket.Handler(JojoMod.resLoc("ge_lifeform_point_detail")));
		registerPacket(registrar, PayloadRegistrar::playToClient, new rotp.core.network.s2c.TrGELifeformGenesPacket.Handler(JojoMod.resLoc("ge_lifeform_genes")));
	}

	
	public static interface PacketHandler<T extends CustomPacketPayload> {
		CustomPacketPayload.Type<T> type();
		void handle(T payload, IPayloadContext context);
	}
	
	public static interface PacketOGHandler<T extends CustomPacketPayload> extends PacketHandler<T> {
		void encode(T packet, RegistryFriendlyByteBuf buf);
		T decode(RegistryFriendlyByteBuf buf);
	}
	
	public static interface PacketCodecHandler<T extends CustomPacketPayload> extends PacketHandler<T> {
		StreamCodec<? super RegistryFriendlyByteBuf, T> reader();
	}
	
	public static <T extends CustomPacketPayload> void registerPacket(PayloadRegistrar registrar, PacketType packetType, PacketOGHandler<T> handler) {
		packetType.register(registrar, handler.type(), StreamCodec.ofMember(handler::encode, handler::decode), handler::handle);
	}
	
	public static <T extends CustomPacketPayload> void registerPacket(PayloadRegistrar registrar, PacketType packetType, PacketCodecHandler<T> handler) {
		packetType.register(registrar, handler.type(), handler.reader(), handler::handle);
	}
	
	@FunctionalInterface
	public static interface PacketType {
		<T extends CustomPacketPayload> void register(PayloadRegistrar registrar, 
				CustomPacketPayload.Type<T> type, 
				StreamCodec<? super RegistryFriendlyByteBuf, T> reader, 
				IPayloadHandler<T> handler);
	}
}
