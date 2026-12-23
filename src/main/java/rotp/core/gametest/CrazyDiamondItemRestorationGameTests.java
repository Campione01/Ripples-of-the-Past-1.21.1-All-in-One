package rotp.core.gametest;

import rotp.core.api.healing.CrazyDiamondItemRestoration;
import rotp.core.api.healing.CrazyDiamondItemRestorations;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * An add-on's item that Crazy Diamond puts together in a way of its own: step by step, in one hold that ends with the last
 * step, and nothing of the core's repair, which costs the enchantments, before the key is pressed again.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrazyDiamondItemRestorationGameTests {
	private static final String BREAKS = JojoMod.MOD_ID + ":restoration_test_breaks";
	private static final String REPAIR_ITEM = "repair_item";
	private static final int DAMAGE = 10;

	static {
		CrazyDiamondItemRestorations.register(JojoMod.resLoc("restoration_test"), new CrazyDiamondItemRestoration() {
			@Override
			public boolean canRestore(ItemStack stack) {
				return breaks(stack) > 0;
			}

			@Override
			public int restoreStep(LivingEntity user, StandEntity crazyDiamond, ItemStack stack) {
				setBreaks(stack, breaks(stack) - 1);
				return 50;
			}
		});
	}

	private CrazyDiamondItemRestorationGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 120)
	public static void anAddonsItemIsPutTogetherFirstAndRepairedByASecondPress(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.setDamageValue(DAMAGE);
		sword.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 1);
		setBreaks(sword, 2);
		try {
			scene.start("crazy_diamond", 0, 2, REPAIR_ITEM);
			scene.user.setItemInHand(InteractionHand.OFF_HAND, sword);
			press(scene);
		}
		catch (RuntimeException | Error failure) {
			scene.close();
			throw failure;
		}
		helper.runAfterDelay(40, () -> {
			try {
				EntityActionInstance action = scene.stand.getCurStandAction();
				helper.assertTrue(breaks(sword) == 0, "Two steps are due by now, and the sword still has breaks: " + breaks(sword));
				helper.assertTrue(action == null || action.isOver() || action.getPhase() != ActionPhase.PERFORM,
						"The hold went on after the last step: " + action);
				helper.assertTrue(sword.getDamageValue() == DAMAGE && sword.isEnchanted(),
						"The core repaired the sword in the same hold: " + sword.getComponentsPatch());
				helper.assertTrue(scene.power.getCurTypeData().getAbilityLearningProgressPoints(REPAIR_ITEM) > 0,
						"The steps trained nothing");
				AbilityInput.keyRelease(EmptyStaminaBarScene.KEY, scene.user);
				press(scene);
			}
			catch (RuntimeException | Error failure) {
				scene.close();
				throw failure;
			}
			helper.runAfterDelay(20, () -> {
				try {
					helper.assertTrue(!sword.isDamaged() && !sword.isEnchanted(),
							"The second press is the core's own repair: " + sword.getComponentsPatch());
				}
				finally {
					scene.close();
				}
				helper.succeed();
			});
		});
	}

	private static void press(EmptyStaminaBarScene scene) {
		scene.helper.assertTrue(scene.pressOnBar(REPAIR_ITEM, InputMethod.HOLD, scene.power.getMaxStamina()),
				"Crazy Diamond refused the sword");
	}

	private static int breaks(ItemStack stack) {
		return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(BREAKS);
	}

	private static void setBreaks(ItemStack stack, int breaks) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, (CompoundTag tag) -> tag.putInt(BREAKS, breaks));
	}
}
