package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.init.ModStatusEffects;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FreezeVanillaGameTests {
	private FreezeVanillaGameTests() {}

	@GameTest(template = "empty", batch = "freeze_frost")
	public static void freezeAccumulatesFrostWithoutFullFreezing(GameTestHelper helper) {
		Mob zombie = subject(helper, EntityType.ZOMBIE);
		try {
			helper.assertTrue(zombie.canFreeze() && zombie.addEffect(new MobEffectInstance(ModStatusEffects.FREEZE, 640)),
					"Expected a susceptible zombie with Freeze");
			float health = zombie.getHealth();
			// Exercise the actual vanilla thaw step as well as the effect tick.
			for (int tick = 1; tick <= 600; tick++) {
				zombie.tick();
				if (tick == 40) {
					helper.assertTrue(zombie.getTicksFrozen() > 0, "No vanilla frost after 40 ticks of Freeze I");
				}
				helper.assertTrue(!zombie.isFullyFrozen(), "Freeze reached vanilla damage threshold");
			}
			helper.assertTrue(zombie.getTicksFrozen() > 0 && zombie.getHealth() == health,
					"Long Freeze must maintain frost without causing damage");
			zombie.setTicksFrozen(0);
			ModStatusEffects.FREEZE.get().applyEffectTick(zombie, 0);
			int mild = zombie.getTicksFrozen();
			zombie.setTicksFrozen(0);
			ModStatusEffects.FREEZE.get().applyEffectTick(zombie, 3);
			helper.assertTrue(zombie.getTicksFrozen() > mild, "Higher amplifiers must add more frost");
			zombie.setTicksFrozen(zombie.getTicksRequiredToFreeze() - 1);
			ModStatusEffects.FREEZE.get().applyEffectTick(zombie, 3);
			helper.assertTrue(!zombie.isFullyFrozen(), "An amplified tick must stop short of full freezing");
			zombie.setTicksFrozen(0);
			zombie.igniteForSeconds(5);
			ModStatusEffects.FREEZE.get().applyEffectTick(zombie, 0);
			helper.assertTrue(!zombie.hasEffect(ModStatusEffects.FREEZE) && zombie.getTicksFrozen() == 0,
					"Fire must remove Freeze without adding frost");
		}
		finally {
			zombie.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "freeze_immunity")
	public static void freezeHonoursLeatherAndImmuneMobs(GameTestHelper helper) {
		Mob zombie = subject(helper, EntityType.ZOMBIE);
		Mob stray = subject(helper, EntityType.STRAY);
		try {
			zombie.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
			helper.assertTrue(!zombie.canFreeze() && !stray.canFreeze(), "Vanilla freeze immunity is absent");
			zombie.addEffect(new MobEffectInstance(ModStatusEffects.FREEZE, 80));
			stray.addEffect(new MobEffectInstance(ModStatusEffects.FREEZE, 80));
			for (int i = 0; i < 40; i++) {
				zombie.tick();
				stray.tick();
			}
			helper.assertTrue(zombie.getTicksFrozen() == 0 && stray.getTicksFrozen() == 0,
					"Leather and freeze-immune mobs must not gain frost");
			zombie.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
			zombie.tick();
			helper.assertTrue(zombie.getTicksFrozen() > 0, "Taking the boots off must allow active Freeze to work");
		}
		finally {
			zombie.discard();
			stray.discard();
		}
		helper.succeed();
	}

	private static Mob subject(GameTestHelper helper, EntityType<? extends Mob> type) {
		Mob mob = helper.spawn(type, new BlockPos(1, 2, 1));
		mob.setNoAi(true);
		mob.setNoGravity(true);
		mob.setPersistenceRequired();
		mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
		return mob;
	}
}
