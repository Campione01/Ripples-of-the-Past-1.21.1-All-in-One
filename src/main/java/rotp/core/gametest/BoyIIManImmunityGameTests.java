package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import rotp.core.ServerSavedData;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Provider;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.rps.RpsCheatRegistrations;
import rotp.core.api.rps.RpsCheatSpec;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.command.commands.RockPaperScissorsCommand;
import rotp.core.core.JojoMod;
import rotp.core.impl.npc.rps.RockPaperScissorsGame;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;
import rotp.core.impl.npc.rps.RockPaperScissorsKidEntity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonHypnosisState;
import rotp.core.impl.powers.hamon.abilities.HamonShockAbility;
import rotp.core.impl.stands.boyiiman.BoyIIManAbilityMessagePacket;
import rotp.core.impl.stands.boyiiman.BoyIIManAbilityMessagePacket.Message;
import rotp.core.impl.stands.boyiiman.BoyIIManMatches;
import rotp.core.impl.stands.boyiiman.BoyIIManStandPartTakenEffect;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.impl.stands.boyiiman.BoyIIManTheftSyncPacket;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.network.s2c.RPSOpponentPickThoughtsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BoyIIManImmunityGameTests {
	private static final String BATCH = "rotp_boy_ii_man_immunity";
	private static final String VOID = "message.jojo_ripples.power_effect.void";
	private static final String THEFT_DATA = "jojo_ripples:boy_ii_man";

	private BoyIIManImmunityGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void boyIIManChallengeAndForcedChallengeCannotOpenAProtectedMatch(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer challenger = player(scene, 1.5, ModStands.BOY_II_MAN.get());
		ServerPlayer holder = player(scene, 3.5, ModStands.STAR_PLATINUM.get());
		StandPower power = StandPower.get(challenger);
		challenger.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, BoyIIManMatches.MAX_RESOLVE_LEVEL - 1));
		helper.assertTrue(BoyIIManMatches.isMaxResolveActive(power), "fixture: forced challenge requires active max Resolve");
		StandEntity stand = summon(helper, power);
		power.setStamina(power.getMaxStamina() * 0.75F);
		LivingComponentAction.getComponent(challenger).entityAim.setTarget(new ActionTarget(holder));
		LivingComponentAction.getComponent(stand).entityAim.setTarget(new ActionTarget(holder));
		try (Protection protection = new Protection(holder)) {
			for (boolean forced : new boolean[] {false, true}) {
				String name = forced ? "rps_forced_challenge" : "rps_challenge";
				scene.sentToPlayers.clear();
				BoyIIManMatches.challenge(challenger, holder, forced);
				assertNoMatch(helper, challenger, holder);
				helper.assertTrue(keys(scene).equals(List.of(VOID)), "A direct challenge sent " + keys(scene));
				scene.sentToPlayers.clear();
				Ability ability = power.getAbility(name);
				helper.assertTrue(ability != null, "fixture: missing " + name);
				int cooldown = power.getAbilityCooldown(name);
				float stamina = power.getStamina();
				BufferingState pressed = BufferingState.clickOnly();
				AbilityInput.keyPress((short) (forced ? 22 : 21), ability, challenger, null, InputMethod.CLICK,
						0.0F, pressed, ability.getAbilityId());
				helper.assertFalse(pressed.isActionSuccess, "The protected target admitted " + name);
				helper.assertTrue(power.getAbilityCooldown(name) == cooldown && power.getStamina() == stamina,
						"The refused " + name + " charged cooldown or stamina");
				assertNoMatch(helper, challenger, holder);
				helper.assertTrue(keys(scene).equals(List.of(VOID)), "The refused action sent " + keys(scene));
			}
		}
		helper.succeed();
	}

	// The server knows no Stand skin, where many abilities have their only name: each reader's client has to name it.
	@GameTest(template = "empty", batch = BATCH)
	public static void aFinishedMatchLeavesNamingTheAbilityToEachReader(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer thief = player(scene, 1.5, ModStands.BOY_II_MAN.get());
		ServerPlayer victim = player(scene, 3.5, ModStands.STAR_PLATINUM.get());
		winMatch(helper, scene, thief, victim, thief);
		List<StolenRef> held = BoyIIManTheft.heldRefs(thief);
		helper.assertTrue(held.size() == 1, "The winner holds " + held);
		StolenRef stolen = held.get(0);
		assertAbilityMessages(helper, scene, new BoyIIManAbilityMessagePacket(Message.STOLEN_THIEF, stolen, Optional.empty()),
				new BoyIIManAbilityMessagePacket(Message.STOLEN_VICTIM, stolen, Optional.of(thief.getDisplayName())));

		winMatch(helper, scene, thief, victim, victim);
		helper.assertTrue(BoyIIManTheft.heldRefs(thief).isEmpty(), "The lost match did not give the ability back");
		assertAbilityMessages(helper, scene, new BoyIIManAbilityMessagePacket(Message.RETURNED_VICTIM, stolen, Optional.empty()),
				new BoyIIManAbilityMessagePacket(Message.RETURNED_THIEF, stolen, Optional.empty()));

		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void onlyTheRobbedPlayerHearsWhatIsLockedAfterARewind(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer thief = player(scene, 1.5, ModStands.BOY_II_MAN.get());
		ServerPlayer victim = player(scene, 3.5, ModStands.STAR_PLATINUM.get());
		winMatch(helper, scene, thief, victim, thief);
		StolenRef stolen = BoyIIManTheft.heldRefs(thief).getFirst();
		var robbed = EntityStateRestore.capture(victim);
		var holding = EntityStateRestore.capture(thief);
		helper.assertTrue(stolen.equals(BoyIIManTheft.returnOne(thief, victim)), "The thief did not give it back");
		EntityStateRestore.restore(thief, holding);
		EntityStateRestore.restore(victim, robbed);
		List<String> taken = List.of(stolen.toString());
		helper.assertTrue(BoyIIManTheft.lockedIds(victim).equals(taken), "The theft did not come back");
		assertTracking(helper, thief, victim, taken, List.of());
		assertTracking(helper, victim, thief, List.of(), List.of());
		assertTracking(helper, victim, victim, List.of(), taken);
		helper.succeed();
	}

	private static void assertTracking(GameTestHelper helper, ServerPlayer target, ServerPlayer viewer,
			List<String> held, List<String> locked) {
		List<CustomPacketPayload> sent = new ArrayList<>();
		var connection = viewer.connection;
		try {
			new CreatureScene.RecordingListener(viewer, sent);
			EventHooks.onStartEntityTracking(target, viewer);
		}
		finally {
			viewer.connection = connection;
		}
		var thefts = sent.stream().filter(BoyIIManTheftSyncPacket.class::isInstance).toList();
		helper.assertTrue(thefts.size() == 1, "Tracking sent " + thefts.size() + " theft packets");
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			((BoyIIManTheftSyncPacket) thefts.getFirst()).write(buf);
			helper.assertTrue(buf.readVarInt() == target.getId(), "Tracking named the wrong player");
			List<String> seenHeld = buf.readList(b -> b.readUtf());
			List<String> seenLocked = buf.readList(b -> b.readUtf());
			helper.assertTrue(seenHeld.equals(held) && seenLocked.equals(locked),
					"Tracking told " + (viewer == target ? "the owner" : "another player") + " of held " + seenHeld
							+ " and locked " + seenLocked + ", expected " + held + " and " + locked);
		}
		finally {
			buf.release();
		}
	}

	private static void winMatch(GameTestHelper helper, WorldHistoryScene scene, ServerPlayer challenger, ServerPlayer target,
			ServerPlayer winner) {
		BoyIIManMatches.challenge(challenger, target, false);
		BoyIIManMatches.accept(target);
		helper.assertTrue(BoyIIManMatches.isPlaying(challenger.getUUID()), "fixture: the match did not start");
		scene.sentToPlayers.clear();
		for (int round = 0; round < RockPaperScissorsGame.WINS_NEEDED; round++) {
			for (ServerPlayer player : List.of(challenger, target)) {
				ClRPSGameInputPacket.handleOnServer(player,
						ClRPSGameInputPacket.pick(player == winner ? Pick.ROCK : Pick.SCISSORS));
			}
		}
		helper.assertFalse(BoyIIManMatches.isInMatch(challenger.getUUID()), "The finished match was kept");
	}

	private static void assertAbilityMessages(GameTestHelper helper, WorldHistoryScene scene,
			BoyIIManAbilityMessagePacket... expected) {
		List<BoyIIManAbilityMessagePacket> sent = scene.sentToPlayers.stream()
				.filter(ClientboundCustomPayloadPacket.class::isInstance).map(ClientboundCustomPayloadPacket.class::cast)
				.map(ClientboundCustomPayloadPacket::payload)
				.filter(BoyIIManAbilityMessagePacket.class::isInstance).map(BoyIIManAbilityMessagePacket.class::cast)
				.map(packet -> overTheWire(helper, packet)).toList();
		helper.assertTrue(sent.equals(List.of(expected)), "The players were told " + sent);
		helper.assertTrue(keys(scene).stream().noneMatch(key -> key.contains(".rps.ability_")),
				"The server named the ability itself: " + keys(scene));
	}

	private static BoyIIManAbilityMessagePacket overTheWire(GameTestHelper helper, BoyIIManAbilityMessagePacket packet) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			BoyIIManAbilityMessagePacket.STREAM_CODEC.encode(buf, packet);
			return BoyIIManAbilityMessagePacket.STREAM_CODEC.decode(buf);
		}
		finally {
			buf.release();
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void protectedPlayerCanLoseThreeKidRoundsWithoutLosingStandParts(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer holder = player(scene, 1.5, ModStands.STAR_PLATINUM.get());
		ServerPlayer bystander = player(scene, 3.5, ModStands.MAGICIANS_RED.get());
		PlayerPower holderPower = PowerClass.PLAYER_POWER.attachGet(holder);
		holderPower.setPowerType(ModPlayerPowers.HAMON.get());
		PlayerStandRegistry registry = PlayerStandRegistry.get(scene.server);
		RockPaperScissorsKidEntity kid = helper.spawn(ModEntityTypes.RPS_KID.get(), new BlockPos(2, 2, 2));
		StandPower kidPower = PowerClass.STAND.attachGet(kid);
		kidPower.setStand(ModStands.BOY_II_MAN.get());
		try (Protection protection = new Protection(holder)) {
			StandPower holderStand = StandPower.get(holder);
			StandInstance original = holderStand.getStandInstance().orElseThrow();
			RockPaperScissorsGame game = openKidGame(helper, kid, holder);
			for (int round = 1; round <= RockPaperScissorsGame.WINS_NEEDED; round++) {
				loseKidRound(holder, game);
				helper.assertTrue(holderStand.getStandInstance().orElse(null) == original
								&& original.getAllParts().size() == StandPart.values().length,
						"The kid took part of the protected Stand in round " + round);
			}
			helper.assertTrue(game.opponentWonMatch(), "fixture: the kid did not win");
			helper.assertTrue(kidPower.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_BIIM_STAND_PART_TAKE.get())
							.noneMatch(effect -> holder.getUUID().equals(effect.getTargetUUID())),
					"The kid kept a Stand part effect targeting the protected player");
			helper.assertTrue(!hasCustody(registry, holder), "The kid reserved the protected player's Stand");
			helper.assertTrue(holderPower.getPowerType() == ModPlayerPowers.HAMON.get(), "The holder lost his own Hamon power");

			StandPower bystanderStand = StandPower.get(bystander);
			StandInstance parts = bystanderStand.getStandInstance().orElseThrow();
			RockPaperScissorsGame ordinary = openKidGame(helper, kid, bystander);
			loseKidRound(bystander, ordinary);
			helper.assertTrue(!parts.hasPart(StandPart.ARMS) && parts.hasPart(StandPart.LEGS),
					"The kid did not take the bystander's arms in round one");
			loseKidRound(bystander, ordinary);
			helper.assertFalse(parts.hasPart(StandPart.LEGS), "The kid did not take the bystander's legs in round two");
			loseKidRound(bystander, ordinary);
			helper.assertTrue(!bystanderStand.hasPower() && hasCustody(registry, bystander)
							&& kidPower.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_BIIM_STAND_PART_TAKE.get())
									.anyMatch(effect -> bystander.getUUID().equals(effect.getTargetUUID())),
					"The kid did not keep the bystander's whole Stand in custody");
		}
		finally {
			kid.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void boyIIManTheftLeavesNoDataModifierOrRefusalOnProtectedStand(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer thief = player(scene, 0.5, ModStands.BOY_II_MAN.get());
		ServerPlayer holder = player(scene, 2.5, ModStands.STAR_PLATINUM.get());
		ServerPlayer bystander = player(scene, 4.5, ModStands.MAGICIANS_RED.get());
		StandPower holderStand = StandPower.get(holder);
		StandEntity body = summon(helper, holderStand);
		StandEntity bystanderBody = summon(helper, StandPower.get(bystander));
		double damage = body.getAttributeValue(Attributes.ATTACK_DAMAGE);
		double ordinaryDamage = bystanderBody.getAttributeValue(Attributes.ATTACK_DAMAGE);
		var ability = BoyIIManTheft.pickStealable(holder);
		var ordinaryAbility = BoyIIManTheft.pickStealable(bystander);
		helper.assertTrue(ability != null && ordinaryAbility != null, "fixture: both Stands need a stealable ability");
		try (Protection protection = new Protection(holder)) {
			BoyIIManTheft.addVictimTemp(holder, 1, thief.getUUID());
			helper.assertTrue(!holder.getPersistentData().contains(THEFT_DATA) && BoyIIManTheft.victimTempThirds(holder) == 0
							&& body.getAttributeValue(Attributes.ATTACK_DAMAGE) == damage,
					"Temporary theft weakened the protected Stand or left theft data");
			BoyIIManTheft.steal(thief, holder, ability);
			helper.assertTrue(!holder.getPersistentData().contains(THEFT_DATA)
							&& BoyIIManTheft.lockedIds(holder).isEmpty() && BoyIIManTheft.heldRefs(thief).isEmpty()
							&& AbilityRefusals.refusal(holderStand.getAbility(ability.name()), holderStand) == null,
					"Permanent theft left victim data, a stolen ability, or an ability refusal");

			BoyIIManTheft.addVictimTemp(bystander, 1, thief.getUUID());
			helper.assertTrue(BoyIIManTheft.victimTempThirds(bystander) == 1
							&& bystanderBody.getAttributeValue(Attributes.ATTACK_DAMAGE) < ordinaryDamage,
					"Temporary theft did not weaken the unprotected Stand");
			BoyIIManTheft.steal(thief, bystander, ordinaryAbility);
			var refused = AbilityRefusals.refusal(StandPower.get(bystander).getAbility(ordinaryAbility.name()), StandPower.get(bystander));
			helper.assertTrue(BoyIIManTheft.lockedIds(bystander).contains(ordinaryAbility.toString())
							&& BoyIIManTheft.heldRefs(thief).contains(ordinaryAbility) && refused != null && !refused.isPositive(),
					"Permanent theft did not lock the bystander's stolen ability");
		}
		finally {
			BoyIIManTheft.onDeath(thief);
			BoyIIManTheft.clearVictimTemp(holder);
			BoyIIManTheft.clearVictimTemp(bystander);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void standAndHamonMindReadDoNotExposeAProtectedPick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer reader = player(scene, 0.5, ModStands.BOY_II_MAN.get());
		ServerPlayer holder = player(scene, 2.5, ModStands.STAR_PLATINUM.get());
		ServerPlayer bystander = player(scene, 4.5, ModStands.MAGICIANS_RED.get());
		PowerClass.PLAYER_POWER.attachGet(reader).setPowerType(ModPlayerPowers.HAMON.get());
		StandType[] cheatStand = {ModStands.BOY_II_MAN.get()};
		RpsCheatRegistrations.registerStand(JojoMod.resLoc("gametest_o72_stand_" + reader.getUUID()),
				() -> cheatStand[0], RpsCheatSpec.mindRead(ModSoundEvents.HAMON_CONCENTRATION));
		try (Protection protection = new Protection(holder)) {
			for (PowerClass<?> power : List.of(PowerClass.STAND, PowerClass.PLAYER_POWER)) {
				checkMindRead(helper, scene, power, reader, holder, false);
				checkMindRead(helper, scene, power, reader, bystander, true);
			}
		}
		finally {
			cheatStand[0] = null;
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void registeredNonStandMindReadDoNotExposeAProtectedPick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer reader = player(scene, 0.5, ModStands.BOY_II_MAN.get());
		ServerPlayer holder = player(scene, 2.5, ModStands.STAR_PLATINUM.get());
		ServerPlayer bystander = player(scene, 4.5, ModStands.MAGICIANS_RED.get());
		PowerClass.PLAYER_POWER.attachGet(reader).setPowerType(ModPlayerPowers.PILLAR_MAN.get());
		PlayerPowerType<?>[] cheatPower = {ModPlayerPowers.PILLAR_MAN.get()};
		RpsCheatRegistrations.registerPlayerPower(JojoMod.resLoc("gametest_o72_player_power_" + reader.getUUID()),
				() -> cheatPower[0], RpsCheatSpec.mindRead(ModSoundEvents.HAMON_CONCENTRATION));
		try (Protection protection = new Protection(holder)) {
			checkMindRead(helper, scene, PowerClass.PLAYER_POWER, reader, holder, false);
			checkMindRead(helper, scene, PowerClass.PLAYER_POWER, reader, bystander, true);
		}
		finally {
			cheatPower[0] = null;
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void boyIIManUsersHamonStaysSubjectToImmunityDuringRps(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer attacker = player(scene, 0.5, ModStands.BOY_II_MAN.get());
		ServerPlayer holder = player(scene, 2.5, ModStands.STAR_PLATINUM.get());
		ServerPlayer bystander = player(scene, 4.5, ModStands.MAGICIANS_RED.get());
		PlayerPower attackingPower = PowerClass.PLAYER_POWER.attachGet(attacker);
		attackingPower.setPowerType(ModPlayerPowers.HAMON.get());
		PlayerPower ownPower = PowerClass.PLAYER_POWER.attachGet(holder);
		ownPower.setPowerType(ModPlayerPowers.HAMON.get());
		Wolf protectedWolf = helper.spawn(EntityType.WOLF, new BlockPos(1, 2, 2));
		Wolf ordinaryWolf = helper.spawn(EntityType.WOLF, new BlockPos(3, 2, 2));
		try (Protection protection = new Protection(holder); Protection wolfProtection = new Protection(protectedWolf)) {
			for (boolean inMatch : new boolean[] {false, true}) {
				if (inMatch) {
					RockPaperScissorsCommand.startGame(ServerSavedData.get(scene.server), attacker, holder);
				}
				shock(helper, attacker, holder, attackingPower);
				shock(helper, attacker, bystander, attackingPower);
				helper.assertTrue(!holder.hasEffect(ModStatusEffects.HAMON_SHOCK) && bystander.hasEffect(ModStatusEffects.HAMON_SHOCK),
						"Hamon Shock did not stay target-local, inMatch=" + inMatch);
				bystander.removeEffect(ModStatusEffects.HAMON_SHOCK);

				HamonHypnosisState.get(holder).hypnotizeEntity(attacker, 200);
				HamonHypnosisState.get(protectedWolf).hypnotizeEntity(attacker, 200);
				HamonHypnosisState.get(ordinaryWolf).hypnotizeEntity(attacker, 200);
				helper.assertTrue(!holder.hasEffect(ModStatusEffects.HYPNOSIS)
								&& !protectedWolf.hasEffect(ModStatusEffects.HYPNOSIS) && !protectedWolf.isTame()
								&& ordinaryWolf.hasEffect(ModStatusEffects.HYPNOSIS) && attacker.getUUID().equals(ordinaryWolf.getOwnerUUID()),
						"Hypnosis did not stay target-local for the player and tameable targets, inMatch=" + inMatch);
				ordinaryWolf.removeEffect(ModStatusEffects.HYPNOSIS);
			}
			helper.assertTrue(ownPower.getPowerType() == ModPlayerPowers.HAMON.get(), "The RPS match changed the holder's own Hamon");
		}
		finally {
			protectedWolf.discard();
			ordinaryWolf.discard();
		}
		helper.succeed();
	}

	private static void shock(GameTestHelper helper, ServerPlayer source, LivingEntity target, PlayerPower power) {
		var hamon = (HamonData) power.getDataForPowerType(ModPlayerPowers.HAMON.get().getId());
		hamon.setEnergy(hamon.getMaxEnergy());
		Ability ability = power.getAbility("hamon_shock");
		helper.assertTrue(ability instanceof HamonShockAbility, "fixture: absent Hamon Shock action");
		LivingComponentAction.getComponent(source).entityAim.setTarget(new ActionTarget(target));
		var action = ((HamonShockAbility) ability).initActionOnAbilityUse(source.level(), source, source, null);
		LivingComponentAction component = LivingComponentAction.getComponent(source, PowerClass.PLAYER_POWER);
		component.setAction(action, source, SyncType.NO_SYNC);
		try {
			action.setPhaseStart(ActionPhase.PERFORM);
			action._tickAction();
		}
		finally {
			component.setAction(null, null, SyncType.NO_SYNC);
		}
	}

	private static ServerPlayer player(WorldHistoryScene scene, double x, StandType type) {
		ServerPlayer player = scene.player(x, 2.0, 1.5);
		ServerSavedData data = ServerSavedData.get(scene.server);
		scene.afterTest(() -> {
			data.rpsPvpGames.remove(player.getUUID());
			StandUniqueness.releaseAll(scene.server, player.getUUID());
			StandHolders.get(scene.server).setHeld(player.getUUID(), null);
		});
		scene.helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player), new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "fixture: could not give " + type.getId());
		return player;
	}

	private static StandEntity summon(GameTestHelper helper, StandPower power) {
		helper.assertTrue(power.getPowerType().summon(power.getUser(), power), "fixture: could not summon the Stand");
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null, "fixture: summoned Stand missing");
		stand.summonLockTicks = 0;
		stand.gradualSummonWeaknessTicks = 0;
		return stand;
	}

	private static void assertNoMatch(GameTestHelper helper, ServerPlayer challenger, ServerPlayer target) {
		ServerSavedData data = ServerSavedData.get(helper.getLevel().getServer());
		helper.assertTrue(!BoyIIManMatches.isInMatch(challenger.getUUID()) && !BoyIIManMatches.isInMatch(target.getUUID())
						&& !data.rpsPvpGames.has(challenger.getUUID()) && !data.rpsPvpGames.has(target.getUUID()),
				"Boy II Man opened or invited the protected player to a match");
	}

	private static List<String> keys(WorldHistoryScene scene) {
		return scene.sentToPlayers.stream()
				.filter(ClientboundSystemChatPacket.class::isInstance).map(ClientboundSystemChatPacket.class::cast)
				.map(ClientboundSystemChatPacket::content).map(Component::getContents)
				.filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast)
				.map(TranslatableContents::getKey).toList();
	}

	private static RockPaperScissorsGame openKidGame(GameTestHelper helper, RockPaperScissorsKidEntity kid, ServerPlayer player) {
		kid.mobInteract(player, InteractionHand.MAIN_HAND);
		RockPaperScissorsGame game = ServerSavedData.get(helper.getLevel().getServer()).rpsPvpGames.get(player.getUUID());
		helper.assertTrue(game != null && game.opponentIsNpc() && game.opponent().equals(kid.getUUID()),
				"The player could not open a game with the kid");
		return game;
	}

	private static void loseKidRound(ServerPlayer player, RockPaperScissorsGame game) {
		game.setOpponentThoughts(Pick.ROCK);
		ClRPSGameInputPacket.handleOnServer(player, ClRPSGameInputPacket.pick(Pick.SCISSORS));
	}

	private static boolean hasCustody(PlayerStandRegistry registry, ServerPlayer player) {
		var holding = registry.holding(player.getUUID());
		return holding != null && holding.reservations().stream()
				.anyMatch(reservation -> reservation.key().equals(BoyIIManStandPartTakenEffect.CUSTODY_KEY));
	}

	private static void checkMindRead(GameTestHelper helper, WorldHistoryScene scene, PowerClass<?> power,
			ServerPlayer reader, ServerPlayer opponent, boolean expected) {
		ServerSavedData data = ServerSavedData.get(scene.server);
		RockPaperScissorsCommand.startGame(data, reader, opponent);
		try {
			RockPaperScissorsGame game = data.rpsPvpGames.get(reader.getUUID());
			RockPaperScissorsGame reciprocal = data.rpsPvpGames.get(opponent.getUUID());
			ClRPSGameInputPacket.handleOnServer(opponent, ClRPSGameInputPacket.pick(Pick.PAPER));
			scene.sentToPlayers.clear();
			ClRPSGameInputPacket.handleOnServer(reader, ClRPSGameInputPacket.cheat(power, game.sessionEpoch()));
			boolean thoughtShown = scene.sentToPlayers.stream().anyMatch(packet -> packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof RPSOpponentPickThoughtsPacket thought && thought.visible() && thought.pick() == Pick.PAPER);
			helper.assertTrue(thoughtShown == expected && reciprocal.opponentCanReadThoughts() == expected,
					"A " + power.ordinal() + " mind-read cheat produced visible=" + thoughtShown + " for expected " + expected);
			if (!expected) {
				helper.assertTrue(keys(scene).contains(VOID), "The blocked cheat did not send the void line");
			}
		}
		finally {
			data.rpsPvpGames.remove(reader.getUUID());
			data.rpsPvpGames.remove(opponent.getUUID());
		}
	}

	private static final class Protection implements AutoCloseable {
		private final ResourceLocation id = JojoMod.resLoc("gametest_o72_" + java.util.UUID.randomUUID());
		private final Entity holder;
		private final PowerEffectImmunity.Registration registration;

		Protection(Entity holder) {
			this.holder = holder;
			registration = PowerEffectImmunity.register(id, 0, new Provider() {
				@Override public Mode mode() { return Mode.VOID; }
				@Override public boolean protects(Entity entity) { return entity == holder; }
				@Override public Verdict test(Query query) {
					return query.intent() == Intent.HARMFUL && query.kind() != Kind.RESTORE ? Verdict.VOID : Verdict.PASS;
				}
				@Override public Verdict commit(Query query) { return test(query); }
			});
			PowerEffectImmunity.protect(id, holder);
		}

		@Override
		public void close() {
			PowerEffectImmunity.unprotect(id, holder);
			registration.close();
		}
	}
}
