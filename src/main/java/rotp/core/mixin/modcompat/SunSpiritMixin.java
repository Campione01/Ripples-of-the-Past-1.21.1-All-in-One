package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.damage.LimitBreakingHits;

/** Aether's Sun Spirit never takes a target, and refuses every blow that could show a fight. Its own word for one counts instead. */
@Pseudo
@Mixin(targets = "com.aetherteam.aether.entity.monster.dungeon.boss.SunSpirit", remap = false)
abstract class SunSpiritMixin implements LimitBreakingHits.CombatHistory {
	@Shadow public abstract boolean isBossFight();

	@Override
	public boolean jojo_ripples$fighting() {
		return isBossFight() && ((LivingEntity) (Object) this).canBeSeenAsEnemy();
	}
}
