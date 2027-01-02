package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.gametest.StandItemUseGameTests.Scene;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandGrabContainerGameTests {
	private static final short GRAB_KEY = 17;
	private static final int CONTENTS = 7;

	private StandGrabContainerGameTests() {}

	@GameTest(template = "empty", batch = "stand_grab_containers", timeoutTicks = 40)
	public static void grabAndPlaceKeepsShulkerContentsAndSpillsChestOnce(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "GrabContainers")) {
			scene.user.setPos(scene.user.position().add(0, 8, 0));
			scene.stand.setPos(scene.user.position());
			scene.power.setStamina(scene.power.getMaxStamina());
			StandEntity.updateStandStatAttributes(scene.stand, scene.user);
			scene.stand.updateStrengthMultipliers();
			grabAndPlace(scene, Blocks.CHEST, Items.EMERALD, Direction.SOUTH, 1);
			grabAndPlace(scene, Blocks.SHULKER_BOX, Items.DIAMOND, Direction.NORTH, 2);
		}
		helper.succeed();
	}

	private static void grabAndPlace(Scene scene, Block block, Item goods, Direction direction, long generation) {
		var level = scene.level();
		var helper = scene.helper;
		BlockPos pos = BlockPos.containing(scene.user.getEyePosition()).relative(direction, 2);
		BlockPos backing = pos.relative(direction);
		var oldBlock = level.getBlockState(pos);
		var oldBacking = level.getBlockState(backing);
		helper.assertTrue(oldBlock.isAir() && oldBacking.isAir(), "Expected an empty space for " + block);
		try {
			level.setBlockAndUpdate(backing, Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(pos, block.defaultBlockState());
			((Container) level.getBlockEntity(pos)).setItem(5, new ItemStack(goods, CONTENTS));
			scene.user.lookAt(Anchor.EYES, Vec3.atCenterOf(pos));
			var pick = scene.aimed();
			helper.assertTrue(pick.getType() == HitResult.Type.BLOCK && pick.getBlockPos().equals(pos),
					"The user's crosshair missed " + block);
			var grab = scene.power.getAbility("grab");
			helper.assertTrue(AbilityInput.withConditionCheck(grab, scene.user), "Grab was unavailable");
			var press = BufferingState.clickCanBuffer();
			AbilityInput.keyPress(GRAB_KEY, grab, scene.user, null, InputMethod.CLICK, 0, press, grab.getAbilityId());
			var actions = LivingComponentAction.getComponent(scene.stand);
			helper.assertTrue(press.isActionSuccess && actions.getAction() != null, "Grab did not start");
			for (int tick = 0; tick < 30 && actions.getAction() != null; tick++) {
				actions.tick();
			}
			AbilityInput.keyRelease(GRAB_KEY, scene.user);
			ItemStack held = scene.stand.getOffhandItem();
			helper.assertTrue(actions.getAction() == null && level.getBlockState(pos).isAir()
					&& held.is(block.asItem()) && held.getCount() == 1, "Grab did not give the Stand one " + block);
			int packed = held.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream()
					.filter(stack -> stack.is(goods)).mapToInt(ItemStack::getCount).sum();
			int spilled = block == Blocks.CHEST ? CONTENTS : 0;
			assertOutside(scene, block, goods, spilled);
			var face = scene.aimed();
			helper.assertTrue(face.getType() == HitResult.Type.BLOCK && face.getBlockPos().equals(backing)
					&& face.getDirection() == direction.getOpposite(), "The supporting face was not in view");
			scene.click(generation, face);
			helper.assertTrue(scene.stand.getOffhandItem().isEmpty() && level.getBlockState(pos).is(block)
					&& level.getBlockEntity(pos) instanceof Container, "The Stand did not place " + block);
			Container placed = (Container) level.getBlockEntity(pos);
			assertOutside(scene, block, goods, spilled);
			helper.assertTrue(packed == CONTENTS - spilled && placed.countItem(goods) == packed
					&& placed.getItem(5).getCount() == packed,
					block + " held " + packed + " and placed " + placed.countItem(goods) + " of " + CONTENTS + " " + goods);
		}
		finally {
			if (level.getBlockEntity(pos) instanceof Container container) container.clearContent();
			level.setBlockAndUpdate(pos, oldBlock);
			level.setBlockAndUpdate(backing, oldBacking);
		}
	}

	private static void assertOutside(Scene scene, Block block, Item goods, int spilled) {
		var drops = scene.entities.made(ItemEntity.class).stream().map(ItemEntity::getItem).toList();
		int ground = drops.stream().filter(stack -> stack.is(goods)).mapToInt(ItemStack::getCount).sum();
		var bag = scene.user.getInventory();
		scene.helper.assertTrue(ground == spilled && bag.countItem(goods) == 0 && bag.countItem(block.asItem()) == 0
				&& drops.stream().noneMatch(stack -> stack.is(block.asItem())) && scene.stand.getMainHandItem().isEmpty(),
				block + " left " + ground + " " + goods + " on the ground and " + bag.countItem(goods) + " in the bag");
	}
}
