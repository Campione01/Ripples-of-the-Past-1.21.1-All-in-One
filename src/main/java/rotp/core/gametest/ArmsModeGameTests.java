package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.creature.HandAnswers;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.client.firstperson.FirstPersonRender.HandVisibility;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.impl.stands._entitybase.StandEntityUnsummonAction;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.network.s2c.StandEntitySoundPacket;
import rotp.core.network.s2c.StandSkinSoundPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.ArmsModeMotion;
import rotp.core.powersystem.standpower.entity.StandCalledByPress;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandEntityAbility.AutoSummonMode;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;
import rotp.core.powersystem.standpower.type.StandAwayMouseButtons;
import rotp.core.powersystem.standpower.type.UsableInHand;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.VaultBlock;
import net.minecraft.world.level.block.entity.vault.VaultState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The arms' mode (owner, R778 #802 and #812): the summon key with the variation key gives the mouse buttons to the Stand's
 * arms, which come out for a blow, rest for a moment and go back, the Stand's bar staying up. What the user's client sends
 * for a click there is sent here through the press packet; the client's routing is in StandAwayMouseButtonsSmokeTest.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ArmsModeGameTests {
	private static final int MOUSE_TYPE_ORDINAL = 2;
	private static final short LEFT = InputKeyId.keyboardMouse(MOUSE_TYPE_ORDINAL, 0);
	private static final short RIGHT = InputKeyId.keyboardMouse(MOUSE_TYPE_ORDINAL, 1);
	private static final short BAR = 88;

	private ArmsModeGameTests() {}

	/** A user, of Star Platinum unless named, whose Stand is away, and what came out of their clicks. */
	private static final class Scene {
		final GameTestHelper helper;
		final CreatureScene ground;
		final CreatureScene.TestPlayer user;
		final StandPower power;
		private long inputGeneration;
		private final Map<Short, Long> pressOfKey = new TreeMap<>();
		boolean bodySeen;
		int restTicks;
		int backTicks;

		Scene(GameTestHelper helper, int lane) {
			this(helper, lane, "star_platinum");
		}

		Scene(GameTestHelper helper, int lane, String standName) {
			this.helper = helper;
			ground = CreatureScene.open(helper, lane);
			user = ground.player("Arms", ground.at(0, 0));
			power = ground.stand(user, JojoMod.resLoc(standName), false);
			power.setStamina(power.getMaxStamina());
			helper.onEachTick(this::watch);
		}

		@Nullable
		StandEntity stand() {
			return power.getSummonedStandEntity();
		}

		void press(short key, String move, InputEventType type, boolean byArms) {
			press(key, move, type, byArms, ActionTarget.EMPTY);
		}

		void press(short key, String move, InputEventType type, boolean byArms, ActionTarget aim) {
			Ability ability = power.getAbility(move);
			helper.assertTrue(ability != null, "Setup: no move " + move);
			pressOfKey.put(key, ++inputGeneration);
			PuppetScene.send(user, ClAbilityInputPacket.keyPress(key, inputGeneration, user, ability, ability, type, 0.0F,
					aim, ActionTarget.EMPTY, byArms), ClAbilityInputPacket.Handler::new);
		}

		void release(short key) {
			PuppetScene.send(user, ClAbilityInputPacket.releaseHold(key, pressOfKey.get(key)), ClAbilityInputPacket.Handler::new);
		}

		/** From now on {@link #summonSounds} knows what this player is sent of the user and the Stand. */
		void listen(CreatureScene.TestPlayer listener) {
			listener.recordPackets();
			GameTestChunkSending.markSentAround(listener, user.chunkPosition());
			if (listener != user) {
				helper.getLevel().getChunkSource().chunkMap.entityMap.get(user.getId()).updatePlayer(listener);
				GameTestChunkSending.assertTracks(helper, listener, user, "the Stand's user");
			}
		}

		/** The Stand's summon sounds this listener was sent to be heard since this was asked last. */
		int summonSounds(CreatureScene.TestPlayer listener) {
			SoundEvent summon = power.getPowerType().getSummonSound().value();
			boolean hearsStands = StandUtil.entityCanHearStands(listener);
			int heard = 0;
			for (CustomPacketPayload packet : listener.sent) {
				if (packet instanceof StandEntitySoundPacket sound && sound.sound().value() == summon
						&& (hearsStands || !sound.onlyForStandUsers())
						|| packet instanceof StandSkinSoundPacket placed && placed.sound().value() == summon) {
					heard++;
				}
			}
			listener.sent.clear();
			return heard;
		}

		private void watch() {
			StandEntity stand = stand();
			if (stand == null) {
				return;
			}
			bodySeen |= !stand.isArmsOnlyMode();
			if (goesBack()) {
				backTicks++;
			}
			else if (stand.isAddedToLevel() && stand.getCurStandAction() == null) {
				restTicks++;
			}
		}

		boolean goesBack() {
			StandEntity stand = stand();
			EntityActionInstance action = stand != null ? stand.getCurStandAction() : null;
			return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
		}

		boolean does(String move) {
			StandEntity stand = stand();
			EntityActionInstance action = stand != null ? stand.getCurStandAction() : null;
			return action != null && action.ability == power.getAbility(move);
		}

		void assertArmsOut(String move, boolean both) {
			StandEntity stand = stand();
			helper.assertTrue(stand != null && does(move), move + " did not start: " + stand);
			helper.assertTrue(stand.isArmsOnlyMode() && stand.isArmsOfMode() && stand.showArm(InteractionHand.MAIN_HAND)
					&& (!both || stand.showArm(InteractionHand.OFF_HAND)), move + " did not come by the arms alone");
		}

		/** As a client draws them: where they strike from their first moment on, not on the way there from the body's place. */
		void assertComeWithoutGlide(String move) {
			StandEntity stand = stand();
			Vec3 drawn = stand.offsetFromUser.getAbsoluteOffset(user, true);
			Vec3 place = stand.offsetFromUser.getAbsoluteOffset(user, false);
			helper.assertTrue(stand.tickCount == 0 && drawn.distanceTo(place) < 1.0E-4,
					"The arm of " + move + " starts at " + drawn + " and glides to " + place);
		}

		void assertGoneAsAsked(String move) {
			helper.assertTrue(stand() == null, "The arms of " + move + " have not gone");
			helper.assertTrue(!bodySeen, move + " in the arms' mode showed the Stand's body");
			helper.assertTrue(Math.abs(restTicks - ArmsModeMotion.REST_TICKS) <= 1 && Math.abs(backTicks - ArmsModeMotion.BACK_TICKS) <= 1,
					"The arms of " + move + " rested " + restTicks + " ticks and went back in " + backTicks);
		}
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aLeftClickStrikesWithOneArmThatRestsAndGoesBack(GameTestHelper helper) {
		Scene scene = new Scene(helper, 436);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		scene.assertArmsOut("punch", false);
		scene.assertComeWithoutGlide("a punch");
		helper.assertTrue(!scene.stand().showArm(InteractionHand.OFF_HAND), "The first punch brought both arms out");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arm is still out"))
				.thenExecute(() -> scene.assertGoneAsAsked("a punch")).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aRightClickStrikesWithTheArmsAloneOnlyInTheMode(GameTestHelper helper) {
		Scene scene = new Scene(helper, 437);
		scene.press(RIGHT, "heavy_punch", InputEventType.PRESS_CLICK, true);
		scene.release(RIGHT);
		scene.assertArmsOut("heavy_punch", true);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms are still out"))
				.thenExecute(() -> {
					scene.assertGoneAsAsked("a heavy punch");
					// the same press by a key of the bar, as before: 1.16's whole Stand
					scene.press(RIGHT, "heavy_punch", InputEventType.PRESS_CLICK, false);
					helper.assertTrue(scene.stand() != null && !scene.stand().isArmsOnlyMode() && scene.does("heavy_punch"),
							"Outside the arms' mode a heavy punch no longer calls the whole Stand and starts in one press");
				}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aHeldLeftButtonBarragesWithTheArmsAlone(GameTestHelper helper) {
		Scene scene = new Scene(helper, 438);
		Cow cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 2), false);
		float health = cow.getHealth();
		// a barrage strikes along its user's look, which passes over a cow
		scene.user.setXRot(20.0F);
		scene.press(LEFT, "barrage", InputEventType.PRESS_HOLD, true, new ActionTarget(cow));
		scene.assertArmsOut("barrage", true);
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			scene.assertArmsOut("barrage", true);
			helper.assertTrue(cow.getHealth() < health || !cow.isAlive(), "The arms' barrage did not hurt the cow before the user");
			scene.release(LEFT);
		}).thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms are still out"))
				.thenExecute(() -> scene.assertGoneAsAsked("a barrage")).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 300)
	public static void aClickWhileTheArmsRestOrGoBackTakesTheSameArmsOutAgain(GameTestHelper helper) {
		Scene scene = new Scene(helper, 439);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		StandEntity arms = scene.stand();
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.restTicks > 0, "The arm does not rest"))
				.thenExecute(() -> {
					scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
					scene.release(LEFT);
					helper.assertTrue(scene.stand() == arms && scene.does("punch"), "A click while the arm rests did not strike with it");
				}).thenWaitUntil(() -> helper.assertTrue(scene.goesBack(), "The arm does not go back"))
				.thenExecute(() -> {
					scene.press(RIGHT, "heavy_punch", InputEventType.PRESS_CLICK, true);
					scene.release(RIGHT);
					helper.assertTrue(scene.stand() == arms && scene.does("heavy_punch") && !scene.goesBack(),
							"A click while the arm goes back did not strike with it");
					scene.assertArmsOut("heavy_punch", true);
				}).thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms are still out"))
				.thenExecute(() -> helper.assertTrue(!scene.bodySeen, "The body came out")).thenSucceed();
	}

	/** A heavy punch lets none of its Stand's moves through before it is over: the press waits and stays one of the arms. */
	@GameTest(template = "empty", timeoutTicks = 300)
	public static void aClickThatWaitsForTheBlowBeforeItStaysWithTheArms(GameTestHelper helper) {
		Scene scene = new Scene(helper, 440);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		scene.press(RIGHT, "heavy_punch", InputEventType.PRESS_CLICK, true);
		scene.release(RIGHT);
		helper.assertTrue(scene.does("punch"), "Setup: the heavy punch did not wait for the punch");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.does("heavy_punch"), "The waiting heavy punch did not come"))
				.thenExecute(() -> scene.assertArmsOut("heavy_punch", true))
				.thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms are still out"))
				.thenExecute(() -> helper.assertTrue(!scene.bodySeen, "The body came out")).thenSucceed();
	}

	/** The summon key with the arms out calls the rest of the Stand, which then stays as it does after any summon. */
	@GameTest(template = "empty", timeoutTicks = 100)
	public static void theSummonKeyMakesTheArmsTheWholeStand(GameTestHelper helper) {
		Scene scene = new Scene(helper, 441);
		scene.listen(scene.user);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		StandEntity stand = scene.stand();
		assertHeard(scene, "the arm of a punch", 0, scene.user);
		scene.power.getPowerType().onUserSummonCommand(scene.user, scene.power);
		helper.assertTrue(scene.stand() == stand && !stand.isArmsOnlyMode() && !stand.isArmsOfMode(),
				"The summon key left the arms alone");
		assertHeard(scene, "the body that the summon key calls to its arms", 1, scene.user);
		helper.startSequence().thenIdle(60).thenExecute(() -> helper.assertTrue(scene.stand() == stand && !scene.goesBack(),
				"The whole Stand went away as its arms do")).thenSucceed();
	}

	/** The keys with the whole Stand out send its recall; a click while the body is still on its way is the arms' at once. */
	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aClickWhileTheBodyLeavesForTheArmsComesByThem(GameTestHelper helper) {
		Scene scene = new Scene(helper, 448);
		helper.assertTrue(scene.power.getPowerType().summon(scene.user, scene.power), "Setup: no Stand");
		StandEntity body = scene.stand();
		helper.startSequence().thenIdle(20).thenExecute(() -> {
			scene.power.getPowerType().onUserSummonCommand(scene.user, scene.power);
			helper.assertTrue(scene.goesBack() && scene.stand() == body, "Setup: the Stand is not on its way back");
			scene.bodySeen = false;
		}).thenIdle(2).thenExecute(() -> {
			scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
			scene.release(LEFT);
			helper.assertTrue(body.isRemoved() && scene.stand() != body, "The body is still there");
			scene.assertArmsOut("punch", false);
			scene.bodySeen = false;
		}).thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arm is still out"))
				.thenExecute(() -> helper.assertTrue(!scene.bodySeen, "The body came back")).thenSucceed();
	}

	/** What an add-on writes with the arms is no action: they are kept out for as long as it says so, then rest and go. */
	@GameTest(template = "empty", timeoutTicks = 200)
	public static void armsKeptOutWithoutAnActionRestAndGoBack(GameTestHelper helper) {
		Scene scene = new Scene(helper, 450);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.restTicks > 0, "Setup: the arm does not rest"))
				.thenExecuteFor(20, () -> {
					helper.assertTrue(scene.stand() != null && !scene.goesBack(), "The arm went back while it was kept out");
					scene.stand().keepArmsOfMode();
					scene.restTicks = 0;
				}).thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arm is still out"))
				.thenExecute(() -> scene.assertGoneAsAsked("a kept arm")).thenSucceed();
	}

	/** No time may stop in that test; if it does all the same, no stop of its user outlives it. */
	private static void endStopsAfterwards(Scene scene) {
		scene.helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { end(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { end(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { end(); }

			private void end() {
				TimeStopState state = scene.helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
				List.copyOf(state.getInstances()).stream().filter(stop -> stop.userId() == scene.user.getId())
						.forEach(stop -> state.removeInstance(stop.id()));
			}
		});
	}

	/** From Resolve 3 on The World's time stop needs no Stand, and asks for none: an arm that is out must not refuse it. */
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.TIME_STOP_ARMS_MODE)
	public static void aTimeStopThatNeedsNoStandStartsWithAnArmOut(GameTestHelper helper) {
		Scene scene = new Scene(helper, 451, "the_world");
		endStopsAfterwards(scene);
		scene.power.setResolveLevel(3);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.restTicks > 0, "Setup: the arm does not rest"))
				.thenExecute(() -> {
					scene.press(BAR, "time_stop", InputEventType.PRESS_HOLD, false);
					helper.assertTrue(AbilityInput.getHeldAction(scene.user, PowerClass.STAND) != null, "The time stop does not charge");
					// let go long before its least charge: no time stops here
					scene.release(BAR);
				}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anItemWithAUseOfItsOwnKeepsTheRightClick(GameTestHelper helper) {
		Scene scene = new Scene(helper, 449);
		List<String> wrong = new ArrayList<>();
		for (HitResult.Type aim : HitResult.Type.values()) {
			for (Item item : List.of(Items.BREAD, Items.SHIELD, Items.BOW, Items.POTION, Items.ENDER_PEARL, Items.BUCKET)) {
				check(scene, item, aim, true, wrong);
			}
			check(scene, Items.STONE, aim, aim == HitResult.Type.BLOCK, wrong);
			check(scene, Items.NAME_TAG, aim, aim == HitResult.Type.ENTITY, wrong);
			for (Item item : List.of(Items.AIR, Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.STICK)) {
				check(scene, item, aim, false, wrong);
			}
		}
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aBlockThatAnswersAHandKeepsTheRightClick(GameTestHelper helper) {
		Scene scene = new Scene(helper, 452);
		List<String> wrong = new ArrayList<>();
		for (Block block : List.of(Blocks.OAK_DOOR, Blocks.OAK_TRAPDOOR, Blocks.OAK_FENCE_GATE, Blocks.CHEST, Blocks.STONE_BUTTON,
				Blocks.LEVER, Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.RED_BED)) {
			if (!UsableInHand.answersAHand(scene.user, block.defaultBlockState())) {
				wrong.add(block + ": the arms'");
			}
		}
		for (Block block : List.of(Blocks.STONE, Blocks.DIRT, Blocks.OAK_LOG, Blocks.OAK_FENCE, Blocks.IRON_DOOR, Blocks.IRON_TRAPDOOR,
				Blocks.TORCH)) {
			if (UsableInHand.answersAHand(scene.user, block.defaultBlockState())) {
				wrong.add(block + ": the block's");
			}
		}
		scene.user.setShiftKeyDown(true);
		if (!UsableInHand.answersAHand(scene.user, Blocks.CHEST.defaultBlockState())) {
			wrong.add("a chest, sneaking with empty hands: the arms'");
		}
		scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
		if (UsableInHand.answersAHand(scene.user, Blocks.CHEST.defaultBlockState())) {
			wrong.add("a chest, sneaking with a sword: the block's");
		}
		scene.user.setShiftKeyDown(false);
		BlockState vault = Blocks.VAULT.defaultBlockState().setValue(VaultBlock.STATE, VaultState.ACTIVE);
		at(scene, vault, Items.TRIAL_KEY, true, wrong);
		at(scene, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true), Items.AIR, true, wrong);
		at(scene, Blocks.WATER_CAULDRON.defaultBlockState(), Items.GLASS_BOTTLE, true, wrong);
		at(scene, Blocks.PUMPKIN.defaultBlockState(), Items.SHEARS, true, wrong);
		at(scene, vault, Items.AIR, false, wrong);
		at(scene, Blocks.VAULT.defaultBlockState(), Items.TRIAL_KEY, false, wrong);
		at(scene, Blocks.CANDLE.defaultBlockState(), Items.AIR, false, wrong);
		at(scene, Blocks.PUMPKIN.defaultBlockState(), Items.DIAMOND_SWORD, false, wrong);
		at(scene, Blocks.REDSTONE_ORE.defaultBlockState(), Items.DIAMOND_PICKAXE, false, wrong);
		at(scene, Blocks.OAK_FENCE.defaultBlockState(), Items.STICK, false, wrong);
		BlockState tripwire = Blocks.TRIPWIRE.defaultBlockState();
		PowerClass.PLAYER_POWER.attachGet(scene.user).setPowerType(ModPlayerPowers.HAMON.get());
		HamonData hamon = PlayerPower.getPowerData(scene.user, ModPlayerPowers.HAMON).orElseThrow();
		at(scene, tripwire, Items.AIR, false, wrong);
		helper.assertTrue(hamon.learnSkill(ModHamonSkills.ROPE_TRAP.get()), "Setup: Rope Trap not learned");
		at(scene, tripwire, Items.AIR, true, wrong);
		at(scene, tripwire, Items.DIAMOND_SWORD, false, wrong);
		at(scene, Blocks.STONE.defaultBlockState(), Items.AIR, false, wrong);
		scene.user.setShiftKeyDown(true);
		at(scene, tripwire, Items.AIR, true, wrong);
		at(scene, vault, Items.TRIAL_KEY, false, wrong);
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	/** Other mods' boards and depots take off what lies on them in useItemOn, which the game calls for an empty hand as well. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aBlockThatLooksAtTheItemAnswersABareHand(GameTestHelper helper) {
		Scene scene = new Scene(helper, 462);
		List<String> wrong = new ArrayList<>();
		BlockState board = ModdedBoard.block.defaultBlockState();
		at(scene, board, Items.AIR, true, wrong);
		at(scene, board, Items.DIAMOND_SWORD, true, wrong);
		at(scene, Blocks.PUMPKIN.defaultBlockState(), Items.AIR, false, wrong);
		at(scene, Blocks.CAULDRON.defaultBlockState(), Items.AIR, false, wrong);
		scene.user.setShiftKeyDown(true);
		at(scene, board, Items.AIR, true, wrong);
		at(scene, board, Items.DIAMOND_SWORD, false, wrong);
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aFenceTakesTheUsersOwnLead(GameTestHelper helper) {
		Scene scene = new Scene(helper, 463);
		List<String> wrong = new ArrayList<>();
		BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
		Vec3 post = Vec3.atCenterOf(helper.absolutePos(new BlockPos(0, 1, 0)));
		Cow cow = scene.ground.mob(EntityType.COW, post.add(2, 0, 0), false);
		cow.setLeashedTo(scene.ground.player("Somebody", scene.ground.at(2, 0)), true);
		at(scene, fence, Items.AIR, false, wrong);
		cow.setLeashedTo(scene.user, true);
		at(scene, fence, Items.AIR, true, wrong);
		at(scene, fence, Items.DIAMOND_SWORD, true, wrong);
		at(scene, Blocks.NETHER_BRICK_FENCE.defaultBlockState(), Items.AIR, true, wrong);
		at(scene, Blocks.STONE.defaultBlockState(), Items.AIR, false, wrong);
		scene.user.setShiftKeyDown(true);
		at(scene, fence, Items.DIAMOND_SWORD, false, wrong);
		scene.user.setShiftKeyDown(false);
		cow.setPos(post.add(12, 0, 0));
		at(scene, fence, Items.AIR, false, wrong);
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	/** A right click with that in the main hand and nothing in the other at such a block. */
	private static void at(Scene scene, BlockState state, Item item, boolean blocks, List<String> wrong) {
		BlockPos pos = scene.helper.absolutePos(new BlockPos(0, 1, 0));
		scene.helper.getLevel().setBlock(pos, state, Block.UPDATE_CLIENTS);
		scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		if (UsableInHand.takesRightClick(scene.user, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)) != blocks) {
			wrong.add(item + " at " + state + (scene.user.isShiftKeyDown() ? ", sneaking" : "") + (blocks ? ": the arms'" : ": the block's"));
		}
		scene.helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aTraderAMountOrAPetKeepsTheRightClick(GameTestHelper helper) {
		Scene scene = new Scene(helper, 456);
		Map<String, Entity> players = new LinkedHashMap<>();
		for (EntityType<?> type : List.of(EntityType.VILLAGER, EntityType.WANDERING_TRADER, EntityType.HORSE, EntityType.CAMEL,
				EntityType.BOAT, EntityType.MINECART, EntityType.CHEST_MINECART, EntityType.ARMOR_STAND, EntityType.ITEM_FRAME,
				EntityType.LEASH_KNOT, EntityType.INTERACTION)) {
			players.put(type.toShortString(), type.create(helper.getLevel()));
		}
		ArmorStand small = EntityType.ARMOR_STAND.create(helper.getLevel());
		CompoundTag smallTag = new CompoundTag();
		smallTag.putBoolean("Small", true);
		small.readAdditionalSaveData(smallTag);
		players.put("a small armour stand", small);
		Pig saddled = EntityType.PIG.create(helper.getLevel());
		saddled.equipSaddle(new ItemStack(Items.SADDLE), null);
		players.put("a saddled pig", saddled);
		Cat cat = EntityType.CAT.create(helper.getLevel());
		cat.setOwnerUUID(scene.user.getUUID());
		players.put("the user's own cat", cat);
		Wolf pup = EntityType.WOLF.create(helper.getLevel());
		pup.setOwnerUUID(scene.user.getUUID());
		pup.setBaby(true);
		// on somebody else's heels: its user may still have it sit
		pup.setAggressive(true);
		players.put("the user's own pup", pup);

		Map<String, Entity> arms = new LinkedHashMap<>();
		for (EntityType<?> type : List.of(EntityType.ZOMBIE, EntityType.ZOMBIE_VILLAGER, EntityType.PIGLIN, EntityType.COW,
				EntityType.SHEEP, EntityType.PIG, EntityType.WOLF, EntityType.CAT, EntityType.IRON_GOLEM, EntityType.ITEM)) {
			arms.put(type.toShortString(), type.create(helper.getLevel()));
		}
		Wolf others = EntityType.WOLF.create(helper.getLevel());
		others.setOwnerUUID(UUID.randomUUID());
		arms.put("somebody else's wolf", others);
		Horse after = EntityType.HORSE.create(helper.getLevel());
		after.setTarget(scene.user);
		arms.put("a horse that is after the user", after);
		Llama spits = EntityType.LLAMA.create(helper.getLevel());
		scene.user.setInvulnerable(false);
		helper.assertTrue(scene.user.hurt(scene.user.damageSources().mobAttack(spits), 1), "Setup: the llama does not hurt");
		arms.put("a llama that has just hurt the user", spits);

		List<String> wrong = new ArrayList<>();
		players.forEach((name, target) -> {
			if (!UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ": the arms'");
		});
		arms.forEach((name, target) -> {
			if (UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ": its own");
		});
		checkWhatCreaturesTake(scene, spits, wrong);
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void ourOwnPeopleAndThingsKeepTheRightClick(GameTestHelper helper) {
		Scene scene = new Scene(helper, 464);
		Level level = helper.getLevel();
		Map<String, Entity> players = new LinkedHashMap<>();
		for (EntityType<?> type : List.of(ModEntityTypes.HAMON_MASTER.get(), ModEntityTypes.RPS_KID.get(),
				ModEntityTypes.LEAVES_GLIDER.get(), ModEntityTypes.ANGELO_ROCK.get(), ModEntityTypes.MANNEQUIN.get(),
				ModEntityTypes.COCO_JUMBO_TURTLE.get())) {
			players.put(type.toShortString(), type.create(level));
		}
		players.put("a bubble nobody is in", new Bubble(level));
		players.put("the user's own shot that comes back to a hand", new Shot(level, scene.user));

		Map<String, Entity> arms = new LinkedHashMap<>();
		Mob after = ModEntityTypes.HAMON_MASTER.get().create(level);
		after.setTarget(scene.user);
		arms.put("a Hamon master who is after the user", after);
		arms.put("somebody else's shot", new Shot(level, scene.ground.player("Somebody", scene.ground.at(6, 0))));
		for (EntityType<? extends Mob> type : List.of(EntityType.ZOMBIE, EntityType.COW)) {
			arms.put("a bubble round a " + type.toShortString(), new Bubble(level).round(scene.ground.mob(type, scene.ground.at(3, 3), false)));
		}
		arms.put("the bubble round the user", new Bubble(level).round(scene.user));

		List<String> wrong = new ArrayList<>();
		players.forEach((name, target) -> {
			if (!UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ": the arms'");
		});
		arms.forEach((name, target) -> {
			if (UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ": its own");
		});

		EntityHitResult coco = new EntityHitResult(ModEntityTypes.COCO_JUMBO_TURTLE.get().create(level));
		scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
		if (!UsableInHand.takesRightClick(scene.user, coco)) wrong.add("Coco Jumbo, a sword in the main hand: the arms'");
		scene.user.setShiftKeyDown(true);
		if (UsableInHand.takesRightClick(scene.user, coco)) wrong.add("Coco Jumbo, sneaking: his own");
		scene.user.setShiftKeyDown(false);
		scene.user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		scene.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
		if (UsableInHand.takesRightClick(scene.user, coco)) wrong.add("Coco Jumbo, a stick in the off hand: his own");
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	private static final String ANSWERED_TAG = "arms_mode_test_answered";

	static {
		HandAnswers.register(JojoMod.resLoc("arms_mode_test"), (player, target) -> target.getTags().contains(ANSWERED_TAG));
	}

	/** R778 #851: what only an add-on's listener answers. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatAnAddOnAnswersKeepsTheRightClick(GameTestHelper helper) {
		Scene scene = new Scene(helper, 467);
		Level level = helper.getLevel();
		Pig pig = EntityType.PIG.create(level);
		Pig after = EntityType.PIG.create(level);
		after.setTarget(scene.user);
		HungryZombieEntity own = new HungryZombieEntity(level);
		own.setOwner(scene.user);
		own.setAggressive(true);
		HungryZombieEntity others = new HungryZombieEntity(level);
		others.setOwner(scene.ground.player("Somebody", scene.ground.at(6, 0)));
		Map<String, Entity> answered = new LinkedHashMap<>();
		answered.put("a pig", pig);
		answered.put("one's own hungry zombie", own);
		Map<String, Entity> struck = new LinkedHashMap<>();
		struck.put("a pig that is after the user", after);
		struck.put("somebody else's hungry zombie", others);
		struck.put("a zombie", EntityType.ZOMBIE.create(level));

		List<String> wrong = new ArrayList<>();
		answered.forEach((name, target) -> {
			if (UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ", answered by nobody: its own");
			target.addTag(ANSWERED_TAG);
			if (!UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ": the arms'");
		});
		struck.forEach((name, target) -> {
			target.addTag(ANSWERED_TAG);
			if (UsableInHand.takesRightClick(scene.user, new EntityHitResult(target))) wrong.add(name + ": its own");
		});
		helper.assertTrue(wrong.isEmpty(), "The right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	/** Stands for an add-on's bubble: a hand gets into it while it is empty; round somebody it answers nobody. */
	private static final class Bubble extends Entity implements TraceableEntity {
		private static final float SIZE_BLOCKS = 1.6F;

		Bubble(Level level) {
			super(EntityType.INTERACTION, level);
			refreshDimensions();
		}

		Bubble round(Entity somebody) {
			setPos(somebody.getX(), somebody.getY() + (somebody.getBbHeight() - SIZE_BLOCKS) / 2, somebody.getZ());
			return this;
		}

		@Override
		public EntityDimensions getDimensions(Pose pose) {
			return EntityDimensions.fixed(SIZE_BLOCKS, SIZE_BLOCKS);
		}

		@Override
		public InteractionResult interact(Player player, InteractionHand hand) {
			return InteractionResult.SUCCESS;
		}

		// a client does not know it
		@Override
		@Nullable
		public Entity getOwner() {
			return null;
		}

		@Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
		@Override protected void readAdditionalSaveData(CompoundTag tag) {}
		@Override protected void addAdditionalSaveData(CompoundTag tag) {}
	}

	/** Stands for an add-on's shot that whoever sent it takes back by hand. */
	private static final class Shot extends Projectile {
		Shot(Level level, Entity owner) {
			super(EntityType.SNOWBALL, level);
			setOwner(owner);
		}

		@Override
		public InteractionResult interact(Player player, InteractionHand hand) {
			return player == getOwner() ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}

		@Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
	}

	/** A cutting board of "another mod". Only in the core's GameTest server. */
	@EventBusSubscriber(modid = JojoMod.MOD_ID)
	public static final class ModdedBoard {
		private static Block block;

		private ModdedBoard() {}

		@SubscribeEvent
		public static void register(RegisterEvent event) {
			if (!HistoryDoubles.enabled()) {
				return;
			}
			event.register(Registries.BLOCK, blocks -> {
				block = new Block(BlockBehaviour.Properties.of().strength(0.5F)) {
					@Override
					protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
							InteractionHand hand, BlockHitResult hit) {
						return ItemInteractionResult.SUCCESS;
					}
				};
				blocks.register(ResourceLocation.fromNamespaceAndPath("arms_mode_doubles", "board"), block);
			});
		}
	}

	/** With a plain item in a hand, or for an allay without one, whatever takes it keeps the click; a blow at the same creature stays the arms'. */
	private static void checkWhatCreaturesTake(Scene scene, Llama hasHurtTheUser, List<String> wrong) {
		Level level = scene.helper.getLevel();
		Cow calf = EntityType.COW.create(level);
		calf.setBaby(true);
		MushroomCow brown = EntityType.MOOSHROOM.create(level);
		brown.setVariant(MushroomCow.MushroomType.BROWN);
		IronGolem hurt = EntityType.IRON_GOLEM.create(level);
		hurt.setHealth(hurt.getMaxHealth() / 2);
		Allay laden = EntityType.ALLAY.create(level);
		laden.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE));
		held(scene, Items.WHEAT, EntityType.COW.create(level), true, wrong);
		held(scene, Items.WHEAT, calf, true, wrong);
		held(scene, Items.WHEAT_SEEDS, EntityType.CHICKEN.create(level), true, wrong);
		held(scene, Items.POPPY, EntityType.BEE.create(level), true, wrong);
		held(scene, Items.LEAD, EntityType.COW.create(level), true, wrong);
		held(scene, Items.BONE, EntityType.WOLF.create(level), true, wrong);
		held(scene, Items.WHEAT_SEEDS, EntityType.PARROT.create(level), true, wrong);
		held(scene, Items.BOWL, EntityType.MOOSHROOM.create(level), true, wrong);
		held(scene, Items.POPPY, brown, true, wrong);
		held(scene, Items.SLIME_BALL, EntityType.TADPOLE.create(level), true, wrong);
		held(scene, Items.COD, EntityType.DOLPHIN.create(level), true, wrong);
		held(scene, Items.WATER_BUCKET, EntityType.AXOLOTL.create(level), true, wrong);
		held(scene, Items.DIAMOND, EntityType.ALLAY.create(level), true, wrong);
		held(scene, Items.AIR, laden, true, wrong);
		held(scene, Items.IRON_INGOT, hurt, true, wrong);
		held(scene, Items.GOLDEN_APPLE, EntityType.ZOMBIE_VILLAGER.create(level), true, wrong);
		held(scene, Items.FLINT_AND_STEEL, EntityType.CREEPER.create(level), true, wrong);
		held(scene, Items.GOLD_INGOT, EntityType.PIGLIN.create(level), true, wrong);

		Wolf angry = EntityType.WOLF.create(level);
		angry.setAggressive(true);
		Wolf others = EntityType.WOLF.create(level);
		others.setTame(true, false);
		others.setOwnerUUID(UUID.randomUUID());
		MushroomCow calfMooshroom = EntityType.MOOSHROOM.create(level);
		calfMooshroom.setBaby(true);
		Creeper after = EntityType.CREEPER.create(level);
		after.setTarget(scene.user);
		held(scene, Items.DIAMOND_SWORD, EntityType.COW.create(level), false, wrong);
		held(scene, Items.STICK, EntityType.COW.create(level), false, wrong);
		held(scene, Items.WHEAT, EntityType.WOLF.create(level), false, wrong);
		held(scene, Items.WHEAT, EntityType.ZOMBIE.create(level), false, wrong);
		held(scene, Items.LEAD, EntityType.ZOMBIE.create(level), false, wrong);
		held(scene, Items.WHEAT, hasHurtTheUser, false, wrong);
		held(scene, Items.BONE, angry, false, wrong);
		held(scene, Items.BONE, others, false, wrong);
		held(scene, Items.BOWL, calfMooshroom, false, wrong);
		held(scene, Items.POPPY, EntityType.MOOSHROOM.create(level), false, wrong);
		held(scene, Items.AIR, EntityType.ALLAY.create(level), false, wrong);
		held(scene, Items.IRON_INGOT, EntityType.IRON_GOLEM.create(level), false, wrong);
		held(scene, Items.FLINT_AND_STEEL, after, false, wrong);
		Creeper swelling = EntityType.CREEPER.create(level);
		swelling.setSwellDir(1);
		held(scene, Items.FLINT_AND_STEEL, swelling, false, wrong);
		held(scene, Items.BREAD, swelling, true, wrong);
		// with the main hand empty it gives back what it carries, whatever the other holds
		scene.user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
		if (UsableInHand.takesRightClick(scene.user, new EntityHitResult(laden))) wrong.add("a diamond at a laden allay: its own");
	}

	private static void held(Scene scene, Item item, Entity target, boolean taken, List<String> wrong) {
		for (InteractionHand hand : InteractionHand.values()) {
			scene.user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			scene.user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			scene.user.setItemInHand(hand, new ItemStack(item));
			if (UsableInHand.takesRightClick(scene.user, new EntityHitResult(target)) != taken) {
				wrong.add(item + " in the " + hand + " at " + target.getType().toShortString() + (taken ? ": the arms'" : ": its own"));
			}
		}
	}

	/** Silver Chariot sheds its armour as a whole: with its arm alone out it refuses, and the press calls the rest of it. */
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aSkillOfTheBodyCallsItToTheArmsInOnePress(GameTestHelper helper) {
		Scene scene = new Scene(helper, 453, "silver_chariot");
		scene.power.setResolveLevel(scene.power.getMaxResolveLevel());
		scene.listen(scene.user);
		scene.press(LEFT, "light_attack", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		StandEntity stand = scene.stand();
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.restTicks > 0, "Setup: the arm does not rest"))
				.thenExecute(() -> {
					helper.assertTrue(stand.isArmsOfMode() && stand.isArmsOnlyMode(), "Setup: no arm of the mode is out");
					assertHeard(scene, "the arm of a light attack", 0, scene.user);
					scene.press(BAR, "take_off_armor", InputEventType.PRESS_CLICK, false);
					helper.assertTrue(scene.stand() == stand && !stand.isArmsOnlyMode() && scene.does("take_off_armor"),
							"The press did not call the whole Stand and do it");
					assertHeard(scene, "the body that a skill calls to its arms", 1, scene.user);
				}).thenSucceed();
	}

	/**
	 * R778 #921: the finisher meter outlives the arms. Beside a whole Stand that is given the same at the same ticks it
	 * reads the same, with the arms out and away, and it ends with the mode.
	 */
	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theFinisherMeterGoesOnAsBesideTheWholeStand(GameTestHelper helper) {
		Scene arms = new Scene(helper, 459);
		Scene whole = new Scene(helper, 460);
		for (Scene scene : List.of(arms, whole)) {
			scene.power.setResolveLevel(1);
		}
		helper.assertTrue(whole.power.getPowerType().summon(whole.user, whole.power), "Setup: no whole Stand");
		Runnable blow = () -> {
			for (Scene scene : List.of(arms, whole)) {
				scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, scene == arms);
				scene.release(LEFT);
				// beside what the punch itself adds
				scene.stand().addFinisherMeter(0.3F);
			}
		};
		Supplier<Float> meter = () -> arms.stand() != null ? arms.stand().getFinisherMeter() : arms.power.getKeptFinisherMeter();
		List<String> apart = new ArrayList<>();
		helper.onEachTick(() -> {
			// a tick of the fall between the two, by who ticks first and in the tick the arms change hands
			if (Math.abs(meter.get() - whole.stand().getFinisherMeter()) > 0.026F && apart.size() < 5) {
				apart.add(helper.getTick() + ": " + meter.get() + " beside " + whole.stand().getFinisherMeter());
			}
		});
		float[] before = new float[1];
		helper.startSequence().thenExecute(blow).thenIdle(20).thenExecute(() -> {
			before[0] = arms.power.getKeptFinisherMeter();
			helper.assertTrue(arms.stand() == null && before[0] >= 0.3F, "Between two blows the meter is " + before[0] + ", " + arms.stand());
			blow.run();
			helper.assertTrue(arms.stand().getFinisherMeter() == before[0] + 0.3F, "Two blows add up to " + arms.stand().getFinisherMeter());
		}).thenIdle(60).thenExecute(() -> {
			float added = before[0] * 2;
			before[0] = arms.power.getKeptFinisherMeter();
			helper.assertTrue(arms.stand() == null && before[0] > 0 && before[0] < added && apart.isEmpty(),
					"After 60 idle ticks " + before[0] + ", apart at " + apart);
			SummonKeyWithoutStandGameTests.press(arms.user, ClNoParamsPacket.PacketType.ARMS_MODE_ENDED);
			helper.assertTrue(arms.power.getKeptFinisherMeter() == 0, "The meter outlives the mode");
		}).thenSucceed();
	}

	/** R778 #992: the summon sound comes once, as the mode is entered, to everybody near who hears Stands. */
	@GameTest(template = "empty", timeoutTicks = 300)
	public static void theSummonSoundComesAsTheModeIsEnteredNotWithItsBlows(GameTestHelper helper) {
		Scene scene = new Scene(helper, 461);
		CreatureScene.TestPlayer near = scene.ground.player("Near", scene.ground.at(2, 0));
		CreatureScene.TestPlayer deaf = scene.ground.player("Deaf", scene.ground.at(-2, 0));
		scene.ground.stand(near, JojoMod.resLoc("star_platinum"), false);
		for (CreatureScene.TestPlayer listener : List.of(scene.user, near, deaf)) {
			scene.listen(listener);
		}
		SummonKeyWithoutStandGameTests.press(scene.user, ClNoParamsPacket.PacketType.ARMS_MODE_ENTERED);
		assertHeard(scene, "entering the mode", 1, scene.user, near);
		assertHeard(scene, "entering the mode, without a Stand to hear it by", 0, deaf);

		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		scene.assertArmsOut("punch", false);
		GameTestChunkSending.assertTracks(helper, near, scene.stand(), "the arm");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arm is still out"))
				.thenExecute(() -> {
					scene.press(RIGHT, "guard", InputEventType.PRESS_HOLD, true);
					scene.assertArmsOut("guard", true);
				}).thenIdle(5).thenExecute(() -> scene.release(RIGHT))
				.thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms still guard"))
				.thenExecute(() -> {
					assertHeard(scene, "a punch and a guard by the arms", 0, scene.user, near);
					// by a key of the bar the whole Stand comes, and is heard as ever
					scene.press(BAR, "heavy_punch", InputEventType.PRESS_CLICK, false);
					helper.assertTrue(scene.stand() != null && !scene.stand().isArmsOnlyMode(), "Setup: the whole Stand did not come");
					assertHeard(scene, "the whole Stand called by a skill", 1, scene.user, near);
				}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theArmsOfAHeavyPunchGoBackUnheard(GameTestHelper helper) {
		Scene scene = new Scene(helper, 468);
		CreatureScene.TestPlayer near = scene.ground.player("Near", scene.ground.at(2, 0));
		scene.ground.stand(near, JojoMod.resLoc("star_platinum"), false);
		scene.listen(scene.user);
		scene.listen(near);
		SummonKeyWithoutStandGameTests.press(scene.user, ClNoParamsPacket.PacketType.ARMS_MODE_ENTERED);
		assertHeard(scene, "entering the mode", 1, scene.user, near);
		scene.press(RIGHT, "heavy_punch", InputEventType.PRESS_CLICK, true);
		scene.release(RIGHT);
		scene.assertArmsOut("heavy_punch", true);
		StandEntity arms = scene.stand();
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.goesBack(), "The arms are not going back"))
				.thenExecute(() -> helper.assertTrue(arms.tickCount > StandEntityUnsummonAction.MIN_TICKS_FOR_UNSUMMON_SOUND,
						"Setup: the arms went back before a recall could be heard"))
				.thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms are still out"))
				.thenExecute(() -> {
					SoundEvent recall = scene.power.getPowerType().getUnsummonSound().value();
					for (CreatureScene.TestPlayer listener : List.of(scene.user, near)) {
						helper.assertTrue(listener.sent(StandEntitySoundPacket.class).stream().noneMatch(sound ->
								sound.entityId() == arms.getId() && sound.sound().value() == recall),
								listener.getGameProfile().getName() + " heard the arms go back after a heavy punch");
					}
				}).thenSucceed();
	}

	/** R778 #995: entered with the whole Stand out, its recall is heard and no summon sound on top of it. */
	@GameTest(template = "empty", timeoutTicks = 200)
	public static void enteredWithTheWholeStandOutOnlyItsRecallIsHeard(GameTestHelper helper) {
		Scene scene = new Scene(helper, 465);
		helper.assertTrue(scene.power.getPowerType().summon(scene.user, scene.power), "Setup: no whole Stand");
		helper.startSequence().thenIdle(StandEntityUnsummonAction.MIN_TICKS_FOR_UNSUMMON_SOUND + 5).thenExecute(() -> {
			scene.listen(scene.user);
			// what the client sends, one after the other
			SummonKeyWithoutStandGameTests.press(scene.user, ClNoParamsPacket.PacketType.SUMMON_STAND);
			helper.assertTrue(scene.goesBack(), "Setup: the whole Stand is not recalled");
			SummonKeyWithoutStandGameTests.press(scene.user, ClNoParamsPacket.PacketType.ARMS_MODE_ENTERED);
		}).thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The Stand is still out")).thenExecute(() -> {
			SoundEvent recall = scene.power.getPowerType().getUnsummonSound().value();
			helper.assertTrue(scene.user.sent.stream().filter(packet -> packet instanceof StandEntitySoundPacket sound
					&& sound.sound().value() == recall).count() == 1, "The recall is not heard once");
			assertHeard(scene, "entering the mode with the whole Stand out", 0, scene.user);
			// the signal may reach the server when the Stand is gone: the client does not send it then
			helper.assertTrue(HeldReadyToFireSlot116GameTests.codeRefs(helper, "rotp/core/client/input/InputHandler", "tickArmsModeChange")
					.stream().anyMatch(ref -> ref.startsWith("rotp/core/powersystem/standpower/StandPower.isWholeStandOut")),
					"The client tells of the mode without asking whether its whole Stand is out");
		}).thenSucceed();
	}

	/** R778 #992: a skill that calls the body to the arms by itself, in no action of the Stand, is heard as any other. */
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aBodyThatASkillCallsByItselfIsHeard(GameTestHelper helper) {
		Scene scene = new Scene(helper, 466, "magicians_red");
		scene.power.setResolveLevel(scene.power.getMaxResolveLevel());
		scene.listen(scene.user);
		scene.press(RIGHT, "guard", InputEventType.PRESS_HOLD, true);
		scene.assertArmsOut("guard", true);
		assertHeard(scene, "the arms of a guard", 0, scene.user);
		scene.press(BAR, "mr_detector", InputEventType.PRESS_CLICK, false);
		helper.assertTrue(scene.stand() != null && !scene.stand().isArmsOnlyMode(), "Setup: the detector did not call the body");
		assertHeard(scene, "the body that the detector calls to its arms", 1, scene.user);
		scene.release(RIGHT);
		helper.succeed();
	}

	private static void assertHeard(Scene scene, String what, int times, CreatureScene.TestPlayer... listeners) {
		for (CreatureScene.TestPlayer listener : listeners) {
			int heard = scene.summonSounds(listener);
			scene.helper.assertTrue(heard == times, listener.getGameProfile().getName() + " hears the summon sound " + heard
					+ " times, not " + times + ", at " + what);
		}
	}

	/** R778 #917: whoever has let go of a guard does not look guarded on. */
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void theArmsOfAGuardGoAsSoonAsItEnds(GameTestHelper helper) {
		Scene scene = new Scene(helper, 458);
		scene.press(RIGHT, "guard", InputEventType.PRESS_HOLD, true);
		long[] letGo = new long[1];
		helper.startSequence().thenIdle(10).thenExecute(() -> {
			scene.assertArmsOut("guard", true);
			scene.restTicks = 0;
			scene.release(RIGHT);
			letGo[0] = helper.getTick();
		}).thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arms still guard"))
				.thenExecute(() -> {
					long ticks = helper.getTick() - letGo[0];
					helper.assertTrue(scene.restTicks <= 1 && ticks <= ArmsModeMotion.BACK_TICKS + 2 && !scene.bodySeen,
							"The arms of a guard rested " + scene.restTicks + " ticks and were gone " + ticks + " after it");
				}).thenSucceed();
	}

	/** Refused with the Stand there as well: nobody sees the body that was made for the question, and the arms stay arms. */
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aRefusedSkillLeavesNoStandBehind(GameTestHelper helper) {
		// a barrier needs a block to hang on, and there is none in the sky
		Scene scene = new Scene(helper, 454, "hierophant_green");
		scene.power.setResolveLevel(scene.power.getMaxResolveLevel());
		scene.user.setXRot(-90.0F);
		int before = helper.getLevel().getEntitiesOfClass(StandEntity.class, scene.user.getBoundingBox().inflate(4)).size();
		scene.press(BAR, "barrier", InputEventType.PRESS_CLICK, false);
		helper.assertTrue(scene.stand() == null &&helper.getLevel().getEntitiesOfClass(StandEntity.class,
				scene.user.getBoundingBox().inflate(4)).size() == before, "A refused skill left its Stand there");

		scene.listen(scene.user);
		scene.press(RIGHT, "guard", InputEventType.PRESS_HOLD, true);
		StandEntity arms = scene.stand();
		scene.assertArmsOut("guard", true);
		scene.press(BAR, "barrier", InputEventType.PRESS_CLICK, false);
		helper.assertTrue(scene.stand() == arms, "A refused skill took the arms away");
		assertHeard(scene, "a guard and a refused skill", 0, scene.user);
		scene.assertArmsOut("guard", true);
		scene.release(RIGHT);
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arm is still out"))
				.thenExecute(() -> helper.assertTrue(!scene.bodySeen, "The body was seen")).thenSucceed();
	}

	/** Asking is no summon: that would give Silver Chariot its lost armour back, and tell the user's client of a Stand. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void askingASkillLeavesNoTrace(GameTestHelper helper) {
		Scene scene = new Scene(helper, 457, "silver_chariot");
		scene.power.setResolveLevel(scene.power.getMaxResolveLevel());
		SilverChariotState armour = SilverChariotState.get(scene.user);
		armour.setHasArmor(false);
		scene.press(BAR, "take_off_armor", InputEventType.PRESS_CLICK, false);
		helper.assertTrue(!armour.hasArmor() && scene.stand() == null && !scene.power.isSummoned(),
				"A refused skill left something of its question behind");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSkillThatWantsItsStandIsDrawnUsable(GameTestHelper helper) {
		Scene scene = new Scene(helper, 455);
		Ability move = scene.power.getAbility("barrage");
		helper.assertTrue(StandCalledByPress.isDrawnUsable(move, ConditionCheck.NEGATIVE, scene.power)
				&& StandCalledByPress.isDrawnUsable(move, ConditionCheck.createNegative("some_stand_not_summoned"), scene.power),
				"A skill that only wants its Stand is drawn unusable");
		helper.assertTrue(!StandCalledByPress.isDrawnUsable(move, ConditionCheck.createNegative("not_enough_stamina"), scene.power),
				"A skill without its stamina is drawn usable");
		helper.assertTrue(scene.power.getPowerType().summon(scene.user, scene.power)
				&& !StandCalledByPress.isDrawnUsable(move, ConditionCheck.NEGATIVE, scene.power),
				"A skill refused with its Stand out is drawn usable");
		helper.succeed();
	}

	private static void check(Scene scene, Item item, HitResult.Type aim, boolean use, List<String> wrong) {
		for (InteractionHand hand : InteractionHand.values()) {
			scene.user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			scene.user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			scene.user.setItemInHand(hand, new ItemStack(item));
			if (UsableInHand.hasUse(scene.user, aim) != use) {
				wrong.add(item + " in the " + hand + ", aimed at " + aim + (use ? ": the arms'" : ": the item's"));
			}
		}
	}

	@GameTest(template = "empty", timeoutTicks = 100)
	public static void aLostStandOrADeathInTheMiddleLeavesNoArms(GameTestHelper helper) {
		Scene robbed = new Scene(helper, 442);
		Scene killed = new Scene(helper, 443);
		for (Scene scene : List.of(robbed, killed)) {
			scene.press(RIGHT, "guard", InputEventType.PRESS_HOLD, true);
			scene.assertArmsOut("guard", true);
		}
		StandEntity robbedArms = robbed.stand();
		StandEntity killedArms = killed.stand();
		helper.startSequence().thenIdle(5).thenExecute(() -> {
			helper.assertTrue(StandPowerTransitions.clear(robbed.power,
					new TransitionContext(JojoMod.resLoc("gametest_arms_mode"), null)).applied(), "Setup: the Stand was not taken");
			killed.user.kill();
		}).thenWaitUntil(() -> helper.assertTrue(robbedArms.isRemoved(), "The arms of a Stand that is gone are still there"))
				.thenWaitUntil(() -> helper.assertTrue(killedArms.isRemoved() || !killedArms.isAlive(), "A dead player's arms still guard"))
				.thenExecute(() -> {
					for (Scene scene : List.of(robbed, killed)) {
						helper.assertTrue(!scene.user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).isPressByArms(),
								"The mode stuck to the server's player");
					}
				}).thenSucceed();
	}

	/** Which of the core's mouse moves the arms can do; a click on any other stays the player's own. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theArmsDoWhatAStandCanDoWithoutItsBody(GameTestHelper helper) {
		Map<String, Map<String, AutoSummonMode>> expected = new TreeMap<>();
		AutoSummonMode one = AutoSummonMode.MAIN_ARM;
		AutoSummonMode both = AutoSummonMode.ARMS;
		Map<String, AutoSummonMode> humanoid = Map.of("punch", one, "barrage", both, "heavy_punch", both, "guard", both);
		expected.put("star_platinum", humanoid);
		expected.put("the_world", humanoid);
		expected.put("crazy_diamond", humanoid);
		expected.put("gold_experience", humanoid);
		expected.put("magicians_red", Map.of("punch", one, "heavy_punch", both, "guard", both));
		expected.put("silver_chariot", Map.of("light_attack", one, "melee_barrage", both, "guard", both));
		expected.put("hierophant_green", Map.of("guard", both));
		Map<String, List<String>> none = Map.of("star_platinum", List.of("grab"), "the_world", List.of("grab", "kick"),
				"crazy_diamond", List.of("grab"), "magicians_red", List.of("kick"), "silver_chariot", List.of("dash_attack"),
				"hierophant_green", List.of("string_attack", "emerald_splash"));
		CreatureScene ground = CreatureScene.open(helper, 444);
		List<String> wrong = new ArrayList<>();
		expected.forEach((stand, moves) -> {
			StandPower power = ground.stand(ground.player(stand, ground.at(0, 0)), JojoMod.resLoc(stand), false);
			moves.forEach((move, arms) -> compare(power, stand, move, arms, wrong));
			none.getOrDefault(stand, List.of()).forEach(move -> compare(power, stand, move, null, wrong));
		});
		helper.assertTrue(wrong.isEmpty(), "By the arms alone:\n  " + String.join("\n  ", wrong));
		helper.succeed();
	}

	private static void compare(StandPower power, String stand, String move, @Nullable AutoSummonMode expected, List<String> wrong) {
		if (!(power.getAbility(move) instanceof StandEntityAbility ability)) {
			wrong.add(stand + " has no move " + move);
		}
		else if (ability.armsForm(power, power.getUser()) != expected) {
			wrong.add(stand + " " + move + ": " + ability.armsForm(power, power.getUser()) + ", not " + expected);
		}
	}

	/** Variation key and summon key: into the mode from anywhere, out of it from the mode; every other way is no mode. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void onlyTheSummonKeyWithTheVariationKeyOpensTheMode(GameTestHelper helper) {
		StandHud mode = NoSummonStandType.standHudAfterArmsKey(StandHud.NONE, false, false);
		helper.assertTrue(mode.armsMode() && NoSummonStandType.standBarUp(mode, false), "The keys do not open the arms' mode");
		StandHud barAlone = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, false);
		helper.assertTrue(NoSummonStandType.standHudAfterArmsKey(barAlone, false, false).equals(mode),
				"The keys do not go over into the mode from the Stand's open bar");
		helper.assertTrue(NoSummonStandType.standHudAfterArmsKey(StandHud.NONE, true, true).equals(mode)
				&& NoSummonStandType.standHudAfterArmsKey(mode, true, true).equals(mode),
				"The keys with the whole Stand out do not go over into the mode");
		helper.assertTrue(NoSummonStandType.standHudAfterArmsKey(mode, false, false).equals(StandHud.NONE),
				"The keys pressed again do not close the bar and end the mode");
		StandHud closedOverArms = NoSummonStandType.standHudAfterArmsKey(mode, true, false);
		helper.assertTrue(!closedOverArms.armsMode() && !NoSummonStandType.standBarUp(closedOverArms, true),
				"The keys pressed again while the arms are out do not end the mode");
		helper.assertTrue(NoSummonStandType.standHudAfterClone(mode).equals(mode), "A respawn or another dimension ended the mode");

		Map<String, StandHud> noMode = new TreeMap<>();
		noMode.put("a bar a skill's own key opened", barAlone);
		noMode.put("the summon key", NoSummonStandType.standHudAfterSummonKey(null, StandHud.NONE));
		noMode.put("the summon key in the mode", NoSummonStandType.standHudAfterSummonKey(null, mode));
		noMode.put("the body called by a skill in the mode", NoSummonStandType.standHudAfterBodyCame(mode));
		noMode.put("the whole Stand's recall", NoSummonStandType.standHudAfterOwnRecall(mode));
		noMode.put("a Stand taken away by a skill", NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, true));
		noMode.put("one taken away in the mode", NoSummonStandType.standHudAfterForcedUnsummon(mode, true));
		noMode.put("a lost Stand", NoSummonStandType.standHudAfterPowerLost(PowerClass.STAND, mode));
		List<String> wrong = noMode.entrySet().stream().filter(way -> way.getValue().armsMode()).map(Map.Entry::getKey).toList();
		helper.assertTrue(wrong.isEmpty(), "The arms keep the mouse after: " + wrong);

		helper.assertTrue(StandAwayMouseButtons.armsTake(true, false, true) && !StandAwayMouseButtons.armsTake(true, true, true)
				&& !StandAwayMouseButtons.armsTake(true, false, false) && !StandAwayMouseButtons.armsTake(false, false, true),
				"The arms take the clicks in the mode alone, without the body, and only of a Stand whose arms can do one");
		helper.succeed();
	}

	/** The summon key in the mode, with the Stand away: its bar goes over to the Stand that comes, and the mode is over. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void summoningTheStandEndsTheMode(GameTestHelper helper) {
		Scene scene = new Scene(helper, 445);
		StandHud mode = NoSummonStandType.standHudAfterArmsKey(StandHud.NONE, false, false);
		StandHud summoned = NoSummonStandType.standHudAfterSummonKey(scene.power, mode);
		helper.assertTrue(!summoned.armsMode() && NoSummonStandType.standBarUp(summoned, true),
				"The summon key left the mode on or closed the Stand's bar: " + summoned);
		helper.assertTrue(!NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterOwnRecall(summoned), false),
				"The bar is still up once the Stand is back");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theOwnHandsGiveWayOnlyWhileTheArmsAreOut(GameTestHelper helper) {
		Scene scene = new Scene(helper, 446);
		helper.assertTrue(!HandVisibility.hidesHandsForStandArms(scene.user, scene.stand()), "The hands are gone with no arms out");
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, true);
		scene.release(LEFT);
		helper.assertTrue(HandVisibility.hidesHandsForStandArms(scene.user, scene.stand()), "The own hands stay beside the Stand's arm");
		scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
		scene.user.startUsingItem(InteractionHand.MAIN_HAND);
		helper.assertTrue(!HandVisibility.hidesHandsForStandArms(scene.user, scene.stand()), "The hand that uses an item is gone");
		scene.user.stopUsingItem();
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.goesBack(), "The arm does not go back"))
				.thenExecute(() -> helper.assertTrue(!HandVisibility.hidesHandsForStandArms(scene.user, scene.stand()),
						"The own hands wait until the arm is gone")).thenSucceed();
	}

	/** Another arm, a skill's: 1.16's own times, and the player's hands stay. */
	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theArmsASkillBringsGoAsBefore(GameTestHelper helper) {
		Scene scene = new Scene(helper, 447);
		scene.listen(scene.user);
		scene.press(LEFT, "punch", InputEventType.PRESS_CLICK, false);
		scene.release(LEFT);
		StandEntity stand = scene.stand();
		assertHeard(scene, "the arm a skill brings outside the mode", 1, scene.user);
		helper.assertTrue(stand != null && stand.isArmsOnlyMode() && !stand.isArmsOfMode()
				&& !HandVisibility.hidesHandsForStandArms(scene.user, stand), "Setup: the arm did not come as a skill's");
		scene.assertComeWithoutGlide("a skill");
		helper.startSequence().thenWaitUntil(() -> helper.assertTrue(scene.stand() == null, "The arm is still out"))
				.thenExecute(() -> helper.assertTrue(scene.restTicks == 0 && Math.abs(scene.backTicks - 7) <= 1,
						"A skill's arm rested " + scene.restTicks + " ticks and went back in " + scene.backTicks + ", not at once in 7"))
				.thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theArmsComeInThreeTicksAndGoInSix(GameTestHelper helper) {
		float extent = 0.0F;
		for (int tick = 1; tick <= ArmsModeMotion.OUT_TICKS; tick++) {
			helper.assertTrue(extent < 0.999F, "All out before tick " + tick);
			extent = ArmsModeMotion.next(extent, false);
		}
		helper.assertTrue(extent > 0.999F && ArmsModeMotion.next(extent, false) <= 1.0F && ArmsModeMotion.scale(1.0F) == 1.0F,
				"The arms are not all out after " + ArmsModeMotion.OUT_TICKS + " ticks: " + extent);
		for (int tick = 1; tick <= ArmsModeMotion.BACK_TICKS; tick++) {
			float before = extent;
			extent = ArmsModeMotion.next(extent, true);
			helper.assertTrue(extent < before && ArmsModeMotion.scale(extent) < ArmsModeMotion.scale(before),
					"The arms do not go on fading and shrinking in tick " + tick);
		}
		helper.assertTrue(extent < 0.001F && ArmsModeMotion.scale(0.0F) == ArmsModeMotion.SCALE_AT_SHOULDER, "Still seen: " + extent);
		helper.succeed();
	}
}
