package rotp.core.mixin.entity_like_player.npc;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.core.Holder;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeMap;

@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Invoker("getDefaultDimensions") EntityDimensions jojo_ripples$defaultDimensions(Pose pose);
	@Accessor("DATA_HEALTH_ID") static EntityDataAccessor<Float> jojo_ripples$healthData() { throw new AssertionError(); }

	@Accessor("attributes") public AttributeMap getAttributes();
	@Accessor("attributes") @Mutable public void setAttributes(AttributeMap attributes);
	
	@Accessor("combatTracker") public CombatTracker getCombatTracker();
	@Accessor("combatTracker") @Mutable public void setCombatTracker(CombatTracker combatTracker);
	
	@Accessor("activeEffects") public Map<Holder<MobEffect>, MobEffectInstance> getActiveEffects();
	@Accessor("activeEffects") @Mutable public void setActiveEffects(Map<Holder<MobEffect>, MobEffectInstance> activeEffects);
}
