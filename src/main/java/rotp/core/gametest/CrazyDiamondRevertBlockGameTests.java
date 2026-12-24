package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDHealAbility;
import rotp.core.impl.stands.crazydiamond.CrazyDRevertEntityAndBlocksAbility.RevertStateAction;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Crazy Diamond's Revert on placed blocks: the block branch of 1.16's CrazyDiamondPreviousState, finished (owner, R775),
 * without its Resolve level: these users have Resolve level 0.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrazyDiamondRevertBlockGameTests {
	private static final String BATCH = "crazyDiamondRevertBlock";

	private CrazyDiamondRevertBlockGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aHeldRevertTurnsBlockAfterBlockAndNeverGoesOnToTheOffHand(GameTestHelper helper) {
		try (Scene s = new Scene(helper)) {
			// a book would go back at once: Repair Item has nothing to do on it
			ItemStack offHand = new ItemStack(Items.ENCHANTED_BOOK);
			s.scene.user.setItemInHand(InteractionHand.OFF_HAND, offHand);
			s.put(s.near, Blocks.SMOOTH_STONE.defaultBlockState());
			s.put(s.far, Blocks.GLASS.defaultBlockState());
			s.aim(s.near);
			helper.assertTrue(s.press(), "Revert must take a block that can go back, at Resolve level 0");

			// the pace of the item branch, CrazyDiamondRepairItem.itemTransformationTick, for every step
			int pace = (int) (10 / CrazyDHealAbility.crazyDRestorationSpeed(s.scene.stand));
			s.assertTurns(s.near, Blocks.SMOOTH_STONE, Blocks.STONE, pace);
			s.assertTurns(s.near, Blocks.STONE, Blocks.COBBLESTONE, pace);
			s.aim(s.far);
			s.assertTurns(s.far, Blocks.GLASS, Blocks.SAND, pace);
			helper.assertTrue(s.booked() < 0.0F, "the hold must cost stamina: " + s.booked());

			s.tick(pace * 3);
			helper.assertTrue(!s.isHolding(), "with no block left to turn the hold must end");
			helper.assertTrue(s.scene.user.getOffhandItem() == offHand && offHand.is(Items.ENCHANTED_BOOK),
					"a hold that worked on blocks went on to the off hand: " + s.scene.user.getOffhandItem());
			helper.assertTrue(s.level(s.near).is(Blocks.COBBLESTONE) && s.level(s.far).is(Blocks.SAND),
					"blocks changed after the last step: " + s.level(s.near) + ", " + s.level(s.far));
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void whatWouldLoseOrGainSomethingIsNoTargetAndCostsNothing(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (BlockState state : List.of(
				Blocks.CHEST.defaultBlockState(),
				// one log makes four planks, nine ingots one block of iron
				Blocks.OAK_PLANKS.defaultBlockState(), Blocks.IRON_BLOCK.defaultBlockState(),
				Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.WATERLOGGED, true),
				Blocks.DIRT.defaultBlockState())) {
			try (Scene s = new Scene(helper)) {
				s.put(s.near, state);
				if (helper.getLevel().getBlockEntity(s.near) instanceof ChestBlockEntity chest) {
					chest.setItem(0, new ItemStack(Items.DIAMOND, 3));
				}
				s.aim(s.near);
				float bar = s.scene.power.getMaxStamina();
				if (s.press()) wrong.add(state + " was taken");
				s.tick(30);
				if (s.level(s.near) != state) wrong.add(state + " became " + s.level(s.near));
				if (s.scene.power.getStamina() != bar || s.booked() != 0.0F) {
					wrong.add(state + " cost " + (bar - s.scene.power.getStamina()) + ", booked " + s.booked());
				}
				if (state.is(Blocks.CHEST) && !(helper.getLevel().getBlockEntity(s.near) instanceof ChestBlockEntity chest
						&& chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 3)) {
					wrong.add("the chest lost its contents");
				}
			}
		}
		helper.assertTrue(wrong.isEmpty(), "Revert at blocks that have no equal previous state: " + wrong);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aBlockTheStandMayNotBreakStays(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		try (Scene s = new Scene(helper)) {
			s.put(s.near, Blocks.GLASS.defaultBlockState());
			s.aim(s.near);

			s.scene.user.getAbilities().mayBuild = false;
			if (s.press()) wrong.add("Adventure mode: taken");
			s.tick(30);
			if (!s.level(s.near).is(Blocks.GLASS)) wrong.add("Adventure mode: " + s.level(s.near));
			s.scene.user.getAbilities().mayBuild = true;

			var rule = helper.getLevel().getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
			boolean oldRule = rule.get();
			try {
				rule.set(false, helper.getLevel().getServer());
				if (s.press()) wrong.add("game rule off: taken");
				s.tick(30);
				if (!s.level(s.near).is(Blocks.GLASS)) wrong.add("game rule off: " + s.level(s.near));
			}
			finally {
				rule.set(oldRule, helper.getLevel().getServer());
			}

			int[] asked = { 0 };
			Consumer<LivingDestroyBlockEvent> protection = event -> {
				if (event.getPos().equals(s.near)) {
					asked[0]++;
					event.setCanceled(true);
				}
			};
			NeoForge.EVENT_BUS.addListener(LivingDestroyBlockEvent.class, protection);
			try {
				helper.assertTrue(s.press(), "Fixture: Revert did not start on the protected glass");
				s.tick(40);
				if (!s.level(s.near).is(Blocks.GLASS)) wrong.add("protected: " + s.level(s.near));
				if (asked[0] != 1) wrong.add("the protection was asked " + asked[0] + " times");
				if (s.isHolding()) wrong.add("protected: the hold goes on");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(protection);
			}

			// control: the same press with nothing in its way
			helper.assertTrue(s.press(), "Revert must take the glass again");
			s.tick(40);
			if (!s.level(s.near).is(Blocks.SAND)) wrong.add("with permission: " + s.level(s.near));
		}
		helper.assertTrue(wrong.isEmpty(), "Revert on a block the Stand may not break: " + wrong);
		helper.succeed();
	}

	// a rewind of its own acts on the whole world
	@GameTest(template = "empty", batch = BATCH + "History")
	public static void aRewindOfTheWorldPutsTheRevertedBlockBack(GameTestHelper helper) {
		WorldHistoryScene history = new WorldHistoryScene(helper);
		Scene s = new Scene(helper);
		history.afterTest(s::close);
		s.put(s.near, Blocks.GLASS.defaultBlockState());
		WholeWorldSession session = history.open("crazy_diamond_revert_block");
		helper.runAfterDelay(1, () -> {
			s.aim(s.near);
			helper.assertTrue(s.press(), "Fixture: Revert did not start on the glass");
			s.tick(40);
			helper.assertTrue(s.level(s.near).is(Blocks.SAND), "Fixture: the glass did not go back: " + s.level(s.near));
			history.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(2, () -> {
			history.rewound();
			helper.assertTrue(s.level(s.near).is(Blocks.GLASS), "the time core did not know the change: " + s.level(s.near));
			helper.succeed();
		});
	}

	/** A Survival user with Crazy Diamond out, looking along +Z at two places at eye height; its Stand's ticks run by hand. */
	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final EmptyStaminaBarScene scene;
		final BlockPos near;
		final BlockPos far;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			scene = new EmptyStaminaBarScene(helper);
			near = helper.absolutePos(new BlockPos(2, 13, 4));
			far = near.west();
			try {
				// sand must not fall
				put(near.below(), Blocks.BEDROCK.defaultBlockState());
				put(far.below(), Blocks.BEDROCK.defaultBlockState());
				scene.start("crazy_diamond", 0, 0, "revert_state");
			}
			catch (RuntimeException | Error e) {
				close();
				throw e;
			}
		}

		void put(BlockPos pos, BlockState state) {
			helper.getLevel().setBlock(pos, state, Block.UPDATE_CLIENTS);
		}

		BlockState level(BlockPos pos) {
			return helper.getLevel().getBlockState(pos);
		}

		// what the user's client sends
		void aim(BlockPos pos) {
			LivingComponentAction.getComponent(scene.user).entityAim.setTarget(new ActionTarget(pos, Direction.NORTH));
		}

		// a new press on a full bar, whatever the last one did
		boolean press() {
			AbilityInput.keyRelease(EmptyStaminaBarScene.KEY, scene.user);
			LivingComponentAction.getComponent(scene.stand).setAction(null, scene.user, SyncType.NO_SYNC);
			return scene.pressOnBar("revert_state", InputMethod.HOLD, scene.power.getMaxStamina());
		}

		// a held action's payments wait here for the bar's next tick, which the scene never runs
		float booked() {
			try {
				Field field = StandPower.class.getDeclaredField("staminaAddNextTick");
				field.setAccessible(true);
				return field.getFloat(scene.power);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}

		void tick(int count) {
			for (int i = 0; i < count; i++) {
				LivingComponentAction.getComponent(scene.stand).tick();
			}
		}

		boolean isHolding() {
			EntityActionInstance action = scene.stand.getCurStandAction();
			return action instanceof RevertStateAction && !action.isOver() && action.getPhase() == ActionPhase.PERFORM;
		}

		void assertTurns(BlockPos pos, Block from, Block to, int ticks) {
			for (int i = 0; i < 40 && !isHolding(); i++) {
				tick(1);
			}
			int taken = 0;
			while (level(pos).is(from) && taken <= ticks + 1) {
				tick(1);
				taken++;
			}
			// the tick that starts the perform may already have been its first
			helper.assertTrue(level(pos).is(to) && taken <= ticks && taken >= ticks - 1, from + " must go back to " + to + " in "
					+ ticks + " ticks, but after " + taken + " it is " + level(pos));
		}

		@Override
		public void close() {
			scene.close();
			for (BlockPos pos : List.of(near, far, near.below(), far.below())) {
				if (helper.getLevel().getBlockEntity(pos) instanceof ChestBlockEntity chest) {
					chest.clearContent();
				}
				put(pos, Blocks.AIR.defaultBlockState());
			}
		}
	}
}
