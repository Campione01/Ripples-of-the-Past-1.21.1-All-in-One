package rotp.core.gametest;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.netty.buffer.Unpooled;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.impl.stands.crazydiamond.CrazyDBloodCutterEntity;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.UndeadBody;
import rotp.core.network.s2c.TrPowerTypePacket;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.PowerType;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId.AbilityInputNetwork;
import rotp.core.powersystem.playerpower.HeldPowers;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerData;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.playerpower.packet.ClChoosePlayerPowerPacket;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** R778: an entity holds any number of powers beside its Stand at once, each whole. In 1.16.5 it held one. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SeveralPlayerPowersGameTests {
	private static final float BREATHING = 52.5F;
	private static final float PILLAR_ENERGY = 117.25F;

	private SeveralPlayerPowersGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void powersComeBesideEachOtherAndGoAlone(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			HamonData hamon = hamonData(user);
			hamon.setBreathingLevel(BREATHING);
			power.setPowerType(vampirism());
			holds(helper, power, vampirism(), hamon(), vampirism());
			helper.assertTrue(hamonData(user) == hamon && hamon.getBreathingLevel() == BREATHING
					&& PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).isPresent(),
					"becoming a vampire cost Hamon its data");

			helper.assertTrue(power.givePower(pillarMan()) && !power.givePower(hamon()) && !power.trySetPowerType(hamon())
					&& !power.canGetPower(hamon()) && power.canGetPower(zombie()), "what is held already was given again");
			holds(helper, power, vampirism(), hamon(), vampirism(), pillarMan());
			helper.assertTrue(UndeadBody.of(user) == UndeadBody.PILLAR_MAN, "the hardiest body is " + UndeadBody.of(user));
			for (PlayerPowerType<?> type : power.heldTypes()) {
				PlayerPower view = power.heldPower(type);
				helper.assertTrue(view.getPowerType() == type && !view.getMoveset().abilities.isEmpty()
						&& view.getCurTypeData() == power.getPowerTypeData(type), type.getId() + " is not whole in its view");
				for (Ability ability : view.getMoveset().abilities.values()) {
					helper.assertTrue(ability.getUserPower(user) == view && view.getAbility(ability.name()) == ability,
							ability.name() + " of " + type.getId() + " does not work for its own power");
				}
			}

			helper.assertTrue(power.choosePower(hamon()) && !power.choosePower(zombie()), "a choice was not judged by what is held");
			holds(helper, power, hamon(), hamon(), vampirism(), pillarMan());
			helper.assertTrue(power.getMoveset() == power.heldPower(hamon()).getMoveset(), "the moves are not the chosen power's");
			power.setPowerType(vampirism());
			holds(helper, power, vampirism(), hamon(), vampirism(), pillarMan());

			helper.assertTrue(power.takePower(vampirism()) && !power.takePower(vampirism()), "one power is not taken once");
			holds(helper, power, hamon(), hamon(), pillarMan());
			helper.assertTrue(power.peekTypeDataNbt(vampirism().getId()).isEmpty() && hamonData(user) == hamon,
					"taking one power left its data or cost another's");

			power.setPowerType(null);
			holds(helper, power, null);
			helper.assertTrue(UndeadBody.of(user) == null && power.peekTypeDataNbt(hamon().getId()).isEmpty(),
					"something is left after all powers were taken");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void onePowerBecomesAnotherOrBringsOneAlong(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			hamonData(user).setHamonStatPoints(HamonData.HamonStat.STRENGTH, HamonData.pointsAtLevel(41), true, true);
			power.givePower(pillarMan());
			power.choosePower(pillarMan());
			helper.assertTrue(!power.replacePower(zombie(), vampirism()) && !power.replacePower(hamon(), pillarMan()),
					"a power that is not held became one, or one became another that is held");
			holds(helper, power, pillarMan(), hamon(), pillarMan());

			helper.assertTrue(power.replacePower(hamon(), vampirism()), "Hamon did not become vampirism");
			holds(helper, power, vampirism(), vampirism(), pillarMan());
			VampirismData vampire = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
			helper.assertTrue(vampire.isVampireHamonUser() && vampire.getHamonStrengthLevel() == 41
					&& power.peekTypeDataNbt(hamon().getId()).isEmpty(), "the new power did not get the old one's data to take over");

			power.setPowerType(null);
			power.setPowerType(pillarMan());
			TestPowerType bringsHamon = new TestPowerType("brings_hamon", given -> given.givePower(hamon()));
			power.setPowerType(bringsHamon);
			holds(helper, power, bringsHamon, pillarMan(), bringsHamon, hamon());
			power.takePower(bringsHamon);
			holds(helper, power, pillarMan(), pillarMan(), hamon());
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void everyHeldPowerTicksAndTheHighestFactorCounts(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			HamonData hamon = hamonData(user);
			hamon.setBreathingLevel(BREATHING);
			power.setPowerType(vampirism());
			user.getFoodData().setFoodLevel(3);
			power.setLeapCooldown(5);
			int trained = hamon.getTrainingTicks();
			power.tick();
			helper.assertTrue(hamon.getTrainingTicks() == trained + 1, "Hamon behind the main power trained "
					+ (hamon.getTrainingTicks() - trained) + " ticks in one");
			helper.assertTrue(user.getFoodData().getFoodLevel() == 17, "the main power did not tick");
			helper.assertTrue(power.getLeapCooldown() == 4, "two powers ran the one leap cooldown down to " + power.getLeapCooldown());

			power.givePower(pillarMan());
			float ofHamon = 1.0F + BREATHING * 0.01F;
			helper.assertTrue(power.getStandMaxStaminaFactor(null) == 1.0F && power.getStandStaminaRegenFactor(null) == ofHamon,
					"a Pillar Man of the first stage: maximum x" + power.getStandMaxStaminaFactor(null)
							+ ", regeneration x" + power.getStandStaminaRegenFactor(null));
			PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow().setEvolutionStage(3, user);
			helper.assertTrue(power.getStandMaxStaminaFactor(null) == 3.0F && power.getStandStaminaRegenFactor(null) == 3.0F,
					"a Pillar Man of the third stage: maximum x" + power.getStandMaxStaminaFactor(null)
							+ ", regeneration x" + power.getStandStaminaRegenFactor(null));
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void saveKeepsEveryHeldPower(GameTestHelper helper) {
		Player user = user(helper);
		Player loaded = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Player converted = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			hamonData(user).setBreathingLevel(BREATHING);
			power.givePower(pillarMan());
			PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow().setEnergy(user, PILLAR_ENERGY);
			power.setPowerType(vampirism());
			power.choosePower(pillarMan());

			CompoundTag save = power.serializeNBT(user.registryAccess());
			helper.assertTrue("jojo_ripples:pillarman".equals(save.getString("PowerType")),
					"an older version finds " + save.getString("PowerType") + " as the power, not the main one");
			// a power whose mod is not there now
			save.getList("HeldPowers", 8).add(1, StringTag.valueOf("rotp_test:mod_is_gone"));
			CompoundTag gone = new CompoundTag();
			gone.putInt("Kept", 37);
			save.getCompound("powersData").put("rotp_test:mod_is_gone", gone);

			PlayerPower again = PowerClass.PLAYER_POWER.attachGet(loaded);
			again.deserializeNBT(loaded.registryAccess(), save.copy());
			holds(helper, again, pillarMan(), hamon(), pillarMan(), vampirism());
			PillarmanData pillar = PlayerPower.getPowerData(loaded, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			helper.assertTrue(hamonData(loaded).getBreathingLevel() == BREATHING && pillar.getEnergy() == PILLAR_ENERGY,
					"loaded with breathing " + hamonData(loaded).getBreathingLevel() + " and Pillar Man energy " + pillar.getEnergy());
			CompoundTag second = again.serializeNBT(loaded.registryAccess());
			helper.assertTrue(second.getList("HeldPowers", 8).contains(StringTag.valueOf("rotp_test:mod_is_gone"))
					&& second.getCompound("powersData").getCompound("rotp_test:mod_is_gone").getInt("Kept") == 37,
					"a power whose mod is missing was forgotten: " + second);

			// R777 and older: turned into a zombie for a while, Hamon put to sleep meanwhile
			CompoundTag old = new CompoundTag();
			old.putString("PowerType", "jojo_ripples:zombie");
			old.putString("TemporarilySuspendedPowerType", "jojo_ripples:hamon");
			CompoundTag oldData = new CompoundTag();
			CompoundTag sleeping = new CompoundTag();
			sleeping.putFloat("BreathingLevel", BREATHING);
			oldData.put("jojo_ripples:hamon", sleeping);
			old.put("powersData", oldData);
			PlayerPower temporary = PowerClass.PLAYER_POWER.attachGet(converted);
			temporary.deserializeNBT(converted.registryAccess(), old);
			holds(helper, temporary, zombie(), hamon(), zombie());
			temporary.deserializeNBT(converted.registryAccess(), temporary.serializeNBT(converted.registryAccess()));
			helper.assertTrue(temporary.getTemporaryType() == zombie() && temporary.getRetainedTemporaryType() == hamon()
					&& PlayerPowerTransitions.restore(temporary), "a conversion of an old save cannot be ended any more");
			holds(helper, temporary, hamon(), hamon());
			helper.assertTrue(hamonData(converted).getBreathingLevel() == BREATHING, "the end of an old conversion cost Hamon its data");
			helper.succeed();
		}
		finally {
			user.discard();
			loaded.discard();
			converted.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void deathAsksEachPowerForItself(GameTestHelper helper) {
		FakePlayer original = fakePlayer(helper);
		FakePlayer reborn = new FakePlayer(helper.getLevel(), original.getGameProfile());
		FakePlayer fromTheEnd = new FakePlayer(helper.getLevel(), original.getGameProfile());
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(original);
			power.setPowerType(pillarMan());
			PlayerPower.getPowerData(original, ModPlayerPowers.PILLAR_MAN).orElseThrow().setEnergy(original, PILLAR_ENERGY);
			power.setPowerType(zombie());
			power.setLeapCooldown(9);

			NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(fromTheEnd, original, false));
			PlayerPower kept = PowerClass.PLAYER_POWER.attachGet(fromTheEnd);
			holds(helper, kept, zombie(), pillarMan(), zombie());
			helper.assertTrue(kept.getLeapCooldown() == 9, "leaving the End changed the leap cooldown to " + kept.getLeapCooldown());

			NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(reborn, original, true));
			PlayerPower left = PowerClass.PLAYER_POWER.attachGet(reborn);
			holds(helper, left, pillarMan(), pillarMan());
			helper.assertTrue(PlayerPower.getPowerData(reborn, ModPlayerPowers.PILLAR_MAN).orElseThrow().getEnergy() == PILLAR_ENERGY
					&& left.peekTypeDataNbt(zombie().getId()).isEmpty(), "a death kept the zombie's data or lost the Pillar Man's");
			helper.succeed();
		}
		finally {
			original.discard();
			reborn.discard();
			fromTheEnd.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void exchangeLeavesTheOtherPowers(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			hamonData(user).setBreathingLevel(BREATHING);
			power.setPowerType(pillarMan());
			PowerData pillar = power.getCurTypeData();

			SlotSnapshot archive = PlayerPowerTransitions.exchangeFresh(power, hamon().getId(), vampirism()).orElseThrow();
			holds(helper, power, pillarMan(), vampirism(), pillarMan());
			helper.assertTrue(hamon().getId().equals(archive.powerTypeId()) && power.getCurTypeData() == pillar,
					"an exchange of Hamon touched the main power");
			helper.assertTrue(PlayerPowerTransitions.exchangeFresh(power, vampirism().getId(), pillarMan()).isEmpty()
					&& PlayerPowerTransitions.exchangeFresh(power, null, pillarMan()).isEmpty()
					&& PlayerPowerTransitions.exchangeArchived(power, zombie().getId(), archive).isEmpty(),
					"an exchange brought in what is held, or took out what is not");
			holds(helper, power, pillarMan(), vampirism(), pillarMan());

			helper.assertTrue(PlayerPowerTransitions.exchangeArchived(power, null, archive).orElseThrow().power().isEmpty(),
					"nothing went out, yet something came back");
			holds(helper, power, hamon(), vampirism(), pillarMan(), hamon());
			helper.assertTrue(hamonData(user).getBreathingLevel() == BREATHING, "the archived Hamon came back untrained");
			PlayerPowerTransitions.exchangeFresh(power, hamon().getId(), null).orElseThrow();
			holds(helper, power, vampirism(), vampirism(), pillarMan());
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void temporaryPowerComesAndGoesAlone(GameTestHelper helper) {
		FakePlayer user = fakePlayer(helper);
		FakePlayer reborn = new FakePlayer(helper.getLevel(), user.getGameProfile());
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(vampirism());
			power.setPowerType(hamon());
			HamonData hamon = hamonData(user);
			hamon.setBreathingLevel(BREATHING);
			int trained = hamon.getTrainingTicks();

			helper.assertTrue(!power.beginTemporaryTransition(new TestPowerType("fails", given -> {
				throw new IllegalStateException("a temporary power that cannot begin");
			})), "a temporary power that failed counts as begun");
			holds(helper, power, hamon(), vampirism(), hamon());

			PlayerPowerTransitions.forceTemporary(power, zombie()).orElseThrow();
			holds(helper, power, zombie(), vampirism(), hamon(), zombie());
			power.tick();
			helper.assertTrue(hamonData(user) == hamon && hamon.getTrainingTicks() == trained + 1, "Hamon sleeps beside a temporary power");
			helper.assertTrue(PlayerPowerTransitions.restore(power) && !PlayerPowerTransitions.restore(power), "a conversion did not end once");
			holds(helper, power, hamon(), vampirism(), hamon());
			helper.assertTrue(hamonData(user) == hamon, "the end of a conversion made Hamon anew");

			var before = PlayerPowerTransitions.forceTemporary(power, zombie()).orElseThrow();
			// a vampire of a Blood Gift is lost with a death: not so while a conversion lasts
			NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(reborn, user, true));
			PlayerPower after = PowerClass.PLAYER_POWER.attachGet(reborn);
			helper.assertTrue(PlayerPowerTransitions.restoreAfterDeath(after, power, before), "the conversion did not end with the death");
			holds(helper, after, hamon(), vampirism(), hamon());
			helper.assertTrue(after.getTemporaryType() == null && hamonData(reborn).getBreathingLevel() == BREATHING
					&& after.peekTypeDataNbt(zombie().getId()).isEmpty(), "the new body is not as before the conversion");
			helper.succeed();
		}
		finally {
			user.discard();
			reborn.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theWireNamesThePowerOfAnAbility(GameTestHelper helper) {
		Player user = user(helper);
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(vampirism());
			power.givePower(pillarMan());
			for (PlayerPowerType<?> type : power.heldTypes()) {
				for (Ability ability : power.heldPower(type).getMoveset().abilities.values()) {
					AbilityInputNetwork.encodeInput(buf, user, ability);
					helper.assertTrue(AbilityInputNetwork.decodeInput(buf).getAbility(user, null) == ability,
							ability.name() + " of " + type.getId() + " arrives as another ability");
				}
			}
			for (Ability ability : power.heldPower(pillarMan()).getMoveset().abilities.values()) {
				AbilityInputNetwork.encodeInput(buf, user, ability);
			}
			power.takePower(pillarMan());
			while (buf.isReadable()) {
				AbilityInputNetwork late = AbilityInputNetwork.decodeInput(buf);
				try {
					Ability found = late.getAbility(user, null);
					helper.fail(found.getAbilityId() + " answers for a power that is gone");
				}
				catch (IllegalStateException refused) {
					// what a press of a move that is not there has always met
				}
			}

			HeldPowers held = new HeldPowers(List.of(hamon(), zombie(), vampirism()), zombie(), zombie(), hamon(), List.of());
			TrPowerTypePacket named = new TrPowerTypePacket(user.getId(), held, 200);
			TrPowerTypePacket none = new TrPowerTypePacket(user.getId(), HeldPowers.NONE, 0);
			TrPowerTypePacket.Handler.STREAM_CODEC.encode(buf, named);
			TrPowerTypePacket.Handler.STREAM_CODEC.encode(buf, none);
			helper.assertTrue(TrPowerTypePacket.Handler.STREAM_CODEC.decode(buf).equals(named)
					&& TrPowerTypePacket.Handler.STREAM_CODEC.decode(buf).equals(none) && !buf.isReadable(),
					"what is held arrives changed");
			helper.succeed();
		}
		finally {
			buf.release();
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void thePlayersOwnChoiceBecomesTheMainPower(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			power.setPowerType(vampirism());
			choose(user, vampirism().getId(), hamon().getId());
			holds(helper, power, hamon(), hamon(), vampirism());
			choose(user, hamon().getId(), zombie().getId());
			choose(user, hamon().getId(), ResourceLocation.fromNamespaceAndPath("rotp_test", "unknown"));
			holds(helper, power, hamon(), hamon(), vampirism());
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void commandGivesBesideAndTakesOneOrAll(GameTestHelper helper) {
		ServerPlayer user = FakePlayerFactory.get(helper.getLevel(), new GameProfile(
				UUID.nameUUIDFromBytes("SeveralPowers".getBytes(StandardCharsets.US_ASCII)), "SeveralPowers"));
		place(helper, user);
		try {
			CommandSourceStack source = helper.getLevel().getServer().createCommandSourceStack()
					.withEntity(user).withLevel(helper.getLevel()).withPermission(4).withSuppressedOutput();
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(vampirism());
			helper.assertTrue(run(source, "give @s jojo_ripples:hamon") && !run(source, "give @s jojo_ripples:hamon"),
					"the command does not give what is not held, or gives what is");
			holds(helper, power, hamon(), vampirism(), hamon());
			helper.assertTrue(!PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow().isVampireAtFullPower(),
					"Hamon by command made a Blood Gift's vampire a full one");
			hamonData(user).setEnergy(37.0F);
			helper.assertTrue(execute(source, "jojoenergy get @s") == 37, "the energy command does not mean the main power");
			power.choosePower(vampirism());
			helper.assertTrue(execute(source, "jojoenergy get @s") == (int) VampirismState.get(user).blood().current(),
					"the energy command does not mean the vampire once that is the main power");
			helper.assertTrue(run(source, "give @s jojo_ripples:pillarman") && !run(source, "remove @s jojo_ripples:zombie")
					&& run(source, "remove @s jojo_ripples:vampirism"), "the command does not take the one power it names");
			holds(helper, power, pillarMan(), hamon(), pillarMan());
			helper.assertTrue(run(source, "remove @s") && !run(source, "remove @s"), "the command does not take all without a name");
			holds(helper, power, null);
			helper.succeed();
		}
		finally {
			PowerClass.PLAYER_POWER.attachGet(user).setPowerType(null);
			user.discard();
		}
	}


	// 1.16.5 CDBloodCutterEntity.hurtTarget
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aBloodCutterFeedsWhoeverHoldsVampirism(GameTestHelper helper) {
		Player user = user(helper);
		Player creative = GameTestPlayers.makeServerMockPlayer(helper, GameType.CREATIVE);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			helper.assertTrue(cutterHits(helper, user) == 0 && user.getHealth() < user.getMaxHealth(),
					"the cutter does not hurt a Hamon user, the scene shows nothing");

			power.setPowerType(vampirism());
			fedBy(helper, user, 100.0F, 105.0F);
			power.givePower(pillarMan());
			power.choosePower(pillarMan());
			fedBy(helper, user, 100.0F, 105.0F);
			float full = VampirismState.get(user).blood().max();
			fedBy(helper, user, full - 2.0F, full);
			fedBy(helper, user, full, full);

			creative.getAbilities().instabuild = true;
			creative.getAbilities().invulnerable = true;
			user.discard();
			place(helper, creative);
			PowerClass.PLAYER_POWER.attachGet(creative).setPowerType(vampirism());
			fedBy(helper, creative, 100.0F, 105.0F);
			helper.succeed();
		}
		finally {
			user.discard();
			creative.discard();
		}
	}

	private static void fedBy(GameTestHelper helper, Player vampire, float before, float after) {
		VampirismData data = PlayerPower.getPowerData(vampire, ModPlayerPowers.VAMPIRISM).orElseThrow();
		VampirismState.get(vampire).blood().setCurrent(before);
		data.setBloodLevel(before);
		vampire.setHealth(vampire.getMaxHealth());
		int drains = cutterHits(helper, vampire);
		float blood = VampirismState.get(vampire).blood().current();
		helper.assertTrue(vampire.getHealth() == vampire.getMaxHealth() && blood == after && data.getBloodLevel() == after && drains == 1,
				"a vampire with " + before + " blood has " + blood + " (shown " + data.getBloodLevel() + ") after the cutter, health "
						+ vampire.getHealth() + " of " + vampire.getMaxHealth() + ", " + drains + " drain sounds");
	}

	/** Lets one fly into the target and returns how many drain sounds were heard. */
	private static int cutterHits(GameTestHelper helper, Player target) {
		Player shooter = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		shooter.setPos(target.position().add(3.0, 0.0, 0.0));
		CrazyDBloodCutterEntity cutter = new CrazyDBloodCutterEntity(shooter, helper.getLevel());
		cutter.setPos(target.position().add(2.0, 1.0, 0.0));
		cutter.shoot(-1.0, 0.0, 0.0, 1.0F, 0.0F);
		int[] drains = { 0 };
		Consumer<PlayLevelSoundEvent.AtPosition> heard = event -> {
			if (event.getSound() != null && event.getSound().value() == ModSoundEvents.VAMPIRE_BLOOD_DRAIN.get()
					&& event.getPosition().distanceTo(target.position()) < 1.0) {
				drains[0]++;
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlayLevelSoundEvent.AtPosition.class, heard);
		try {
			helper.assertTrue(helper.getLevel().addFreshEntity(cutter), "Could not add the cutter");
			for (int tick = 0; tick < 5 && !cutter.isRemoved(); tick++) {
				cutter.tick();
			}
			helper.assertTrue(cutter.isRemoved(), "the cutter did not meet "
					+ PowerClass.PLAYER_POWER.attachGet(target).heldTypes() + ", creative " + target.isCreative());
			return drains[0];
		}
		finally {
			NeoForge.EVENT_BUS.unregister(heard);
			cutter.discard();
		}
	}

	// a closed screen asks for this: what it had marked would else stay on the powers that are not chosen until their next tick
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void movesComputedAgainAreThoseOfEveryHeldPower(GameTestHelper helper) {
		Player user = user(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(hamon());
			power.setPowerType(vampirism());
			PlayerPower ofHamon = power.heldPower(hamon());
			String move = ModHamonSkills.ZOOM_PUNCH_DEF.unlocksAbilities().getFirst();
			helper.assertTrue(ofHamon.updateAvailableMoves().getContextVariationContainer(move) == null,
					move + " is there before its skill is learned");
			helper.assertTrue(hamonData(user).learnSkill(ModHamonSkills.ZOOM_PUNCH.get())
					&& ofHamon.updateAvailableMoves().getContextVariationContainer(move) == null,
					"the moves were not kept for the rest of the tick, the scene shows nothing");
			helper.assertTrue(power.recomputeAvailableMoves() == power.heldPower(vampirism()).updateAvailableMoves(),
					"the moves computed again are not the chosen power's");
			helper.assertTrue(ofHamon.updateAvailableMoves().getContextVariationContainer(move) != null,
					"the moves of the power that is not chosen were not computed again");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}


	private static void holds(GameTestHelper helper, PlayerPower power, PlayerPowerType<?> main, PlayerPowerType<?>... types) {
		helper.assertTrue(power.getPowerType() == main && power.hasPower() == (main != null) && power.heldTypes().equals(List.of(types)),
				"main " + power.getPowerType() + " of " + power.heldTypes() + " instead of " + main + " of " + List.of(types));
	}

	private static HamonData hamonData(Player user) {
		return PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
	}

	private static PlayerPowerType<?> hamon() {
		return ModPlayerPowers.HAMON.get();
	}

	private static PlayerPowerType<?> vampirism() {
		return ModPlayerPowers.VAMPIRISM.get();
	}

	private static PlayerPowerType<?> zombie() {
		return ModPlayerPowers.ZOMBIE.get();
	}

	private static PlayerPowerType<?> pillarMan() {
		return ModPlayerPowers.PILLAR_MAN.get();
	}

	private static void choose(Player user, ResourceLocation before, ResourceLocation chosen) {
		IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
				new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
					if (method.getName().equals("player")) {
						return user;
					}
					throw new UnsupportedOperationException(method.getName());
				});
		new ClChoosePlayerPowerPacket.Handler(JojoMod.resLoc("cl_choose_player_power"))
				.handle(new ClChoosePlayerPowerPacket(before, chosen), context);
	}

	private static boolean run(CommandSourceStack source, String powerCommand) {
		return execute(source, JojoMod.MOD_ID + " power " + powerCommand) == 1;
	}

	/** What the command returns, -1 when it refuses. */
	private static int execute(CommandSourceStack source, String command) {
		try {
			return source.getServer().getCommands().getDispatcher().execute(command, source);
		}
		catch (CommandSyntaxException refused) {
			return -1;
		}
	}

	private static Player user(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		place(helper, user);
		return user;
	}

	private static FakePlayer fakePlayer(GameTestHelper helper) {
		return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SeveralPowers"));
	}

	private static void place(GameTestHelper helper, Player user) {
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the test player");
	}

	/** Not registered: nobody else sees it, and the mock player is sent nothing. */
	private static final class TestPowerType extends PlayerPowerType<PlayerPowerData> {
		private final Consumer<PlayerPower> onGiven;

		private TestPowerType(String path, Consumer<PlayerPower> onGiven) {
			super(ResourceLocation.fromNamespaceAndPath("rotp_test", path), new MovesetBuilder());
			this.onGiven = onGiven;
		}

		@Override
		public PlayerPowerData newDataInstance() {
			return new PlayerPowerData(this) {
				@Override
				public void onPowerGiven(Power<?> userPower, PowerType oldType, PowerData oldData) {
					onGiven.accept((PlayerPower) userPower);
				}
			};
		}
	}
}
