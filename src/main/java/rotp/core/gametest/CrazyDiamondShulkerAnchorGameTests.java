package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.crazydiamond.brokenblocks.BrokenBlocksChunkData;
import rotp.core.init.ModGamerules;
import rotp.core.init.ModItemDataComponents;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrazyDiamondShulkerAnchorGameTests {
	private static final short KEY = 31;

	private CrazyDiamondShulkerAnchorGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void filledShulkerSurvivesBothAnchorPresses(GameTestHelper helper) {
		roundTrip(helper, Blocks.SHULKER_BOX.defaultBlockState(), Items.DIAMOND);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void anchorLeavesEjectedDiscAndBooksOutside(GameTestHelper helper) {
		roundTrip(helper, Blocks.JUKEBOX.defaultBlockState(), Items.MUSIC_DISC_CAT);
		roundTrip(helper, Blocks.CHISELED_BOOKSHELF.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), Items.BOOK);
		helper.succeed();
	}

	private static void roundTrip(GameTestHelper helper, BlockState empty, Item content) {
		boolean shulker = empty.is(Blocks.SHULKER_BOX);
		Item blockItem = empty.getBlock().asItem();
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(2, 3, 4));
		AABB area = new AABB(pos).inflate(3);
		List<ItemEntity> before = level.getEntitiesOfClass(ItemEntity.class, area);
		FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CDShulker"));
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("crazy_diamond"));
		boolean breaking = level.getGameRules().getBoolean(ModGamerules.BREAK_BLOCKS);
		UUID tracker = null;
		StandPower power = null;
		helper.assertTrue(level.getBlockState(pos).isAir(), "Expected an empty anchor position");
		try {
			level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(true, level.getServer());
			Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(origin.x, origin.y, origin.z, 0, 0);
			user.getAbilities().instabuild = false;
			helper.assertTrue(level.addFreshEntity(user), "Could not add Crazy Diamond's user");
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Crazy Diamond");
			power.setResolveLevel(4);
			power.getCurTypeData()._lockedAbilities.remove("block_anchor_make");
			power.getCurTypeData()._lockedAbilities.remove("block_anchor");
			helper.assertTrue(type.summon(user, power), "Could not summon Crazy Diamond");
			StandEntity stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.moveTo(origin.x - 1.5, origin.y, origin.z - 1.5, 0, 0);
			power.setStamina(power.getMaxStamina());
			LivingComponentAction actions = LivingComponentAction.getComponent(stand);

			level.setBlockAndUpdate(pos, empty);
			Container container = (Container) level.getBlockEntity(pos);
			if (shulker) {
				container.setItem(17, new ItemStack(Items.DIAMOND, 7));
			}
			else {
				for (int slot = 0; slot < container.getContainerSize(); slot++) {
					container.setItem(slot, new ItemStack(content));
				}
				BlockState full = level.getBlockState(pos);
				helper.assertTrue(empty.is(Blocks.JUKEBOX) ? full.getValue(JukeboxBlock.HAS_RECORD)
						: ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.stream().allMatch(full::getValue),
						"Expected a full container before anchoring " + full);
			}
			user.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
			user.setYHeadRot(user.getYRot());
			LivingComponentAction.getComponent(user).entityAim.setTarget(new ActionTarget(pos, Direction.NORTH));
			press(helper, user, power, actions, "block_anchor_make", InputMethod.CLICK);
			AbilityInput.keyRelease(KEY, user);
			for (int tick = 0; tick < 60 && actions.getAction() != null; tick++) {
				actions.tick();
			}
			ItemStack anchor = user.getMainHandItem();
			tracker = anchor.get(ModItemDataComponents.TRACKER_ID);
			helper.assertTrue(actions.getAction() == null && level.getBlockState(pos).isAir()
					&& anchor.is(blockItem) && anchor.has(ModItemDataComponents.ORIGINAL_POS),
					"Crazy Diamond did not turn " + blockItem + " into a held anchor");
			int carried = anchor.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream()
					.filter(stack -> stack.is(content)).mapToInt(ItemStack::getCount).sum();
			if (shulker) checkOutsideBox(helper, user, area, before, 1);

			LivingComponentAction.getComponent(user).entityAim.setTarget(ActionTarget.EMPTY);
			press(helper, user, power, actions, "block_anchor", InputMethod.HOLD);
			actions.tick();
			AbilityInput.keyRelease(KEY, user);
			if (!shulker) {
				int dropped = newDrops(level, area, before, blockItem, content).stream().map(ItemEntity::getItem)
						.filter(stack -> stack.is(content)).mapToInt(ItemStack::getCount).sum();
				helper.assertTrue(carried == 0 && dropped == container.getContainerSize() && user.getMainHandItem().isEmpty(),
						"Expected all " + content + " on the ground, carried " + carried + ", dropped " + dropped);
				helper.assertTrue(level.getBlockState(pos) == empty && level.getBlockEntity(pos) instanceof Container restored
						&& restored.isEmpty(), "Anchor left stale occupancy or changed facing " + level.getBlockState(pos));
				user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(content));
				BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0.5, 0.25, 0), Direction.EAST, pos, false);
				level.getBlockState(pos).useItemOn(user.getMainHandItem(), level, user, InteractionHand.MAIN_HAND, hit);
				helper.assertTrue(((Container) level.getBlockEntity(pos)).countItem(content) == 1 && user.getMainHandItem().isEmpty(),
						"Restored " + blockItem + " did not accept " + content);
				return;
			}
			helper.assertTrue(level.getBlockEntity(pos) instanceof ShulkerBoxBlockEntity,
					"The original anchor did not place its shulker box");
			ShulkerBoxBlockEntity restored = (ShulkerBoxBlockEntity) level.getBlockEntity(pos);
			checkOutsideBox(helper, user, area, before, 0);
			int returned = restored.countItem(Items.DIAMOND);
			helper.assertTrue(carried == 7 && returned == 7 && ItemStack.matches(restored.getItem(17), new ItemStack(Items.DIAMOND, 7)),
					"Expected seven diamonds in slot 17 after the round trip, carried " + carried + ", restored " + returned);
		}
		finally {
			AbilityInput.keyRelease(KEY, user);
			if (power != null && power.isSummoned()) {
				LivingComponentAction.getComponent(power.getSummonedStandEntity()).setAction(null, user, SyncType.NO_SYNC);
				type.forceUnsummon(user, power);
			}
			if (tracker != null) ItemTracking.getItemTracking(level).stopTracking(tracker, level);
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			BrokenBlocksChunkData data = BrokenBlocksChunkData.getExistingData(level, pos);
			if (data != null) data.removeBrokenBlock(pos);
			newDrops(level, area, before, blockItem, content).forEach(ItemEntity::discard);
			level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(breaking, level.getServer());
			user.getInventory().clearContent();
			user.discard();
		}
	}

	private static void press(GameTestHelper helper, FakePlayer user, StandPower power, LivingComponentAction actions,
			String name, InputMethod method) {
		AvailableAbilities available = new AvailableAbilities();
		available.update(power, power.getMoveset());
		var slot = available.getContextVariationContainer(name);
		helper.assertTrue(slot != null && slot.ability == power.getAbility(name) && AbilityInput.withConditionCheck(slot, user, method),
				"Crazy Diamond refused " + name + " with " + (slot == null ? "no slot" : slot.conditionCheck.getWarning()));
		var held = AbilityInput.keyPress(KEY, slot.ability, user, null, method, 0, BufferingState.clickCanBuffer(), slot.ability.getAbilityId());
		EntityActionInstance action = actions.getAction();
		helper.assertTrue(held != null && held.action == action && action != null && action.ability == slot.ability,
				"The press did not start " + name);
	}

	private static void checkOutsideBox(GameTestHelper helper, FakePlayer user, AABB area, List<ItemEntity> before, int boxes) {
		int ground = newDrops(helper.getLevel(), area, before, Items.SHULKER_BOX, Items.DIAMOND).stream()
				.mapToInt(item -> item.getItem().getCount()).sum();
		int loose = user.getInventory().countItem(Items.DIAMOND);
		int bag = user.getInventory().countItem(Items.SHULKER_BOX);
		helper.assertTrue(ground == 0 && loose == 0 && bag == boxes,
				"Expected " + boxes + " boxed anchors, found " + bag + ", loose diamonds " + loose + ", ground items " + ground);
	}

	private static List<ItemEntity> newDrops(ServerLevel level, AABB area, List<ItemEntity> before, Item blockItem, Item content) {
		return level.getEntitiesOfClass(ItemEntity.class, area, item -> !before.contains(item)
				&& (item.getItem().is(content) || item.getItem().is(blockItem)));
	}
}
