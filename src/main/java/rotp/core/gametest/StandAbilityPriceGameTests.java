package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.Map;

import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.api.stand.StandStaminaCostFactors.Provider;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.ability.Ability;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandAbilityPriceGameTests {
	private StandAbilityPriceGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void thePuppetKeyAsksForThePriceOfThisSkill(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 460);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 4), true);
		Ability puppet = scene.power.getAbility("puppet");
		float factor = 2.5F;
		float baseCost = puppet.getStaminaCost(scene.power);
		float cost = baseCost * factor;
		during(scene.ground, (ability, power, base, ticking) ->
				power == scene.power && ability == puppet && !ticking ? factor : 1.0F);
		var ready = helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(scene.hierophant().summonLockTicks <= 0, "Still summoning"))
				.thenExecute(() -> {
					scene.power.setStamina(cost - 1);
					scene.power.recomputeAvailableMoves();
					scene.assertRefused(cow, "not_enough_stamina");
					helper.assertTrue(scene.power.getStamina() == cost - 1 && !scene.power.isAbilityOnCooldown(puppet.name()),
							"The refused press must leave stamina and cooldown alone");
					scene.power.setStamina(cost);
					scene.power.recomputeAvailableMoves();
				});
		scene.goInto(ready, cow).thenExecute(() ->
				helper.assertTrue(scene.power.getStamina() < cost - baseCost,
						"The accepted press did not pay the adjusted cost")).thenSucceed();
	}

	// The provider registry has no public removal. Remove only this scene's entry on either test outcome.
	@SuppressWarnings("unchecked")
	private static void during(CreatureScene scene, Provider factor) {
		ResourceLocation id = JojoMod.resLoc("test/stand_ability_price");
		StandStaminaCostFactors.register(id, factor);
		scene.onClose(() -> {
			try {
				Class<?> registry = StandStaminaCostFactors.class;
				Field entries = registry.getDeclaredField("PROVIDERS");
				Field providers = registry.getDeclaredField("providers");
				Field owners = registry.getDeclaredField("owners");
				entries.setAccessible(true);
				providers.setAccessible(true);
				owners.setAccessible(true);
				Map<ResourceLocation, Provider> all = (Map<ResourceLocation, Provider>) entries.get(null);
				all.remove(id, factor);
				owners.set(null, all.keySet().toArray(ResourceLocation[]::new));
				providers.set(null, all.values().toArray(Provider[]::new));
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not restore the stamina cost providers", error);
			}
		});
	}
}
