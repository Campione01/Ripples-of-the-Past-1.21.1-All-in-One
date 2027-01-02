package rotp.core.mixin.creature;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Mob;
import rotp.core.mixin.EntityMixinSuperclass;
import rotp.core.subsystems.uniqueness.CreatureStands;

@Mixin(Mob.class)
abstract class MobStandRecordMixin extends EntityMixinSuperclass {
	// Listeners of the join event give creatures their Stands, and a rewind brings some back without that event.
	@Override
	public void jojo_ripples$onAddedToWorld(CallbackInfo ci) {
		super.jojo_ripples$onAddedToWorld(ci);
		CreatureStands.record((Mob) (Object) this);
	}
}
