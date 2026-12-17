package rotp.core.api.soul;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Immutable context of a death whose soul would ascend: the victim and its Stand power, the damage that killed it
 * ({@code null} when unknown) and the victim's kill credit.
 */
public record SoulAscensionQuery(
		LivingEntity victim,
		StandPower victimStandPower,
		@Nullable DamageSource source,
		@Nullable LivingEntity killer) {}
