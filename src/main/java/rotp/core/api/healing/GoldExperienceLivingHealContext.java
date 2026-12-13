package rotp.core.api.healing;

import java.util.Objects;

import net.minecraft.world.entity.LivingEntity;

/** For body tissue the healer is its creator, or the recipient for tissue without creator data. */
public record GoldExperienceLivingHealContext(
		LivingEntity target,
		LivingEntity healer,
		GoldExperienceHealKind kind) {
	public GoldExperienceLivingHealContext {
		Objects.requireNonNull(target, "target");
		Objects.requireNonNull(healer, "healer");
		Objects.requireNonNull(kind, "kind");
	}
}
