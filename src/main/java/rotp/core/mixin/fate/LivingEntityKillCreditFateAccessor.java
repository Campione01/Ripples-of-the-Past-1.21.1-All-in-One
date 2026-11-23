package rotp.core.mixin.fate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** The kill credit a player's blow leaves, set as LivingEntity.hurt sets it (an evaded blow names its attacker, NH-11). */
@Mixin(LivingEntity.class)
public interface LivingEntityKillCreditFateAccessor {
	@Accessor("lastHurtByPlayer")
	void rotp$setLastHurtByPlayer(Player player);

	@Accessor("lastHurtByPlayerTime")
	void rotp$setLastHurtByPlayerTime(int ticks);

	@Accessor("lastHurtByPlayerTime")
	int rotp$getLastHurtByPlayerTime();
}
