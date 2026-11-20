package rotp.core.subsystems.fate;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateNode;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DeathMessageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * The damage a fated death is dealt by. Its type lets it through every defence, because the result is recorded and
 * not to be decided again; its death message is the recorded cause's, with the recorded name of whoever did it then.
 */
public final class FateDamageSource extends DamageSource {
	private final FateNode node;

	FateDamageSource(Holder<DamageType> type, @Nullable Entity attacker, FateNode node) {
		super(type, attacker, attacker);
		this.node = node;
	}

	/** The node that comes due with this damage. */
	public FateNode node() {
		return node;
	}

	@Override
	public Component getLocalizedDeathMessage(LivingEntity killed) {
		FateCause cause = node.cause();
		DamageType messageType = type();
		if (cause.damageType() != null) {
			Optional<Holder.Reference<DamageType>> recorded = killed.level().registryAccess()
					.registryOrThrow(Registries.DAMAGE_TYPE).getHolder(ResourceKey.create(Registries.DAMAGE_TYPE, cause.damageType()));
			if (recorded.isPresent()) {
				messageType = recorded.get().value();
			}
		}
		String key = "death.attack." + messageType.msgId();
		if (messageType.deathMessageType() == DeathMessageType.INTENTIONAL_GAME_DESIGN) {
			Component link = ComponentUtils.wrapInSquareBrackets(Component.translatable(key + ".link"))
					.withStyle(CombatTracker.INTENTIONAL_GAME_DESIGN_STYLE);
			return Component.translatable(key + ".message", killed.getDisplayName(), link);
		}
		if (!cause.attackerName().isEmpty()) {
			return Component.translatable(key, killed.getDisplayName(), Component.literal(cause.attackerName()));
		}
		return Component.translatable(key, killed.getDisplayName());
	}
}
