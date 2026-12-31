package rotp.core.api.soul;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulEntity;

import net.minecraft.world.entity.LivingEntity;

/**
 * Immutable context for deciding whether a soul may award Resolve. {@code origin} is the body it rose from, on the server:
 * also once the soul let its player go ({@code soul.getOriginEntity()} is null then), who may have left it and live again.
 */
public record SoulResolveQuery(
		SoulEntity soul,
		@Nullable LivingEntity origin,
		LivingEntity target,
		StandPower targetStandPower,
		boolean resolveCanLevelUp,
		boolean defaultEligibility) {}
