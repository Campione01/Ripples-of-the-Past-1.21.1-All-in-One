package rotp.core.impl.powers.hamon;

import rotp.core.api.control.LiquidWalkingProviders;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.material.FluidState;

public final class HamonMovementHelper {
	private enum Carrier { HAMON, ADD_ON, NONE }

	private HamonMovementHelper() {}

	// Called from collision-shape queries: never mutate movement or spend resources here.
	public static boolean onLiquidWalkingEvent(LivingEntity entity, FluidState fluidState) {
		if (entity == null || fluidState == null || fluidState.isEmpty()) {
			return false;
		}
		HamonData hamon = PlayerPower.getPowerData(entity, ModPlayerPowers.HAMON).orElse(null);
		return carrier(entity, hamon, fluidState) != Carrier.NONE;
	}

	public static boolean onLiquidWalkingContact(LivingEntity entity, FluidState fluidState) {
		if (entity == null || fluidState == null || fluidState.isEmpty()) {
			return false;
		}
		HamonData hamon = PlayerPower.getPowerData(entity, ModPlayerPowers.HAMON).orElse(null);
		Carrier carrier = carrier(entity, hamon, fluidState);
		if (carrier != Carrier.HAMON) {
			if (carrier == Carrier.ADD_ON) {
				LiquidWalkingProviders.onContact(entity, fluidState);
			}
			return carrier == Carrier.ADD_ON;
		}
		if (hamon.claimWaterWalkingContact(entity.tickCount) && !entity.level().isClientSide()) {
			if (fluidState.is(FluidTags.LAVA) && !entity.fireImmune() && !hasFrostWalker(entity)) {
				entity.hurt(entity.damageSources().hotFloor(), 1.0F);
			}
			hamon.consumeEnergy(hamon.waterWalkingTickCost(), entity);
		}
		return true;
	}

	/** Whether Liquid Walking, or an add-on's ({@link LiquidWalkingProviders}), carried the entity in this tick or the one before. */
	public static boolean stoodOnLiquid(LivingEntity entity) {
		HamonData hamon = PlayerPower.getPowerData(entity, ModPlayerPowers.HAMON).orElse(null);
		return hamon != null && (hamon.hasWaterWalkingContact(entity.tickCount)
				|| hamon.hasWaterWalkingContact(entity.tickCount - 1))
				|| LiquidWalkingProviders.wasCarriedIn(entity, entity.tickCount)
				|| LiquidWalkingProviders.wasCarriedIn(entity, entity.tickCount - 1);
	}

	// Whoever can pay Hamon's walks by Hamon's rules alone, as with 1.16's add-ons; the double press lets them down from either.
	private static Carrier carrier(LivingEntity entity, HamonData hamon, FluidState fluidState) {
		if (hamon != null && hamon.isSkillLearned(ModHamonSkills.LIQUID_WALKING.get())) {
			if (StandManualInput.isShiftHeld(entity) && hamon.getDoubleShiftPress()) {
				return Carrier.NONE;
			}
			// Supporting-block queries can repeat after the movement's last affordable debit.
			// A tick an add-on's walking has paid for stays its own, though the energy has come back since.
			if (hamon.hasWaterWalkingContact(entity.tickCount) || !LiquidWalkingProviders.wasCarriedIn(entity, entity.tickCount)
					&& hamon.hasEnergy(hamon.waterWalkingTickCost(), entity)) {
				return fluidState.is(FluidTags.WATER) && entity.isOnFire() ? Carrier.NONE : Carrier.HAMON;
			}
		}
		return LiquidWalkingProviders.carries(entity, fluidState) ? Carrier.ADD_ON : Carrier.NONE;
	}

	public record FluidContact(double verticalDisplacement, FluidState fluidState) {}

	private static boolean hasFrostWalker(LivingEntity entity) {
		return EnchantmentHelper.getEnchantmentLevel(entity.registryAccess()
				.lookupOrThrow(Registries.ENCHANTMENT)
				.getOrThrow(Enchantments.FROST_WALKER), entity) > 0;
	}
}
