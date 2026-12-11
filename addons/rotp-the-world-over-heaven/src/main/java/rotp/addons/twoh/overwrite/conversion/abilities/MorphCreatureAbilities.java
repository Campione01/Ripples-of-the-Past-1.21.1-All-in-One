package rotp.addons.twoh.overwrite.conversion.abilities;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.net.MorphAbilityPayload.Cue;
import rotp.core.api.power.PowerEffectImmunity.Kind;

final class MorphCreatureAbilities {
    private MorphCreatureAbilities() {}

    static boolean ink(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer caster = context.player();
        double radius = spec.number("radius", 3.0);
        int blindness = spec.integer("blindness", 60);
        int selfSpeed = spec.integer("self_speed", 40);
        Vec3 center = caster.getBoundingBox().getCenter();
        if (radius > 0 && blindness > 0) {
            for (Mob target : context.level().getEntitiesOfClass(Mob.class, caster.getBoundingBox().inflate(radius),
                    mob -> caster.distanceToSqr(mob) <= radius * radius && context.canAffect(mob))) {
                context.affect(target, Kind.STATE,
                        () -> target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, blindness), caster));
            }
        }
        if (selfSpeed > 0) {
            caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, selfSpeed), caster);
        }
        context.effect(Cue.INK, null, center, center, Math.max(1, blindness), (float) radius);
        var sound = context.form().entityType() == EntityType.GLOW_SQUID ? SoundEvents.GLOW_SQUID_SQUIRT : SoundEvents.SQUID_SQUIRT;
        context.level().playSound(null, caster, sound, SoundSource.NEUTRAL, 0.4F, 1.0F);
        return true;
    }

    static boolean tongue(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer caster = context.player();
        double range = spec.number("range", 3.0);
        if (!(context.target(range) instanceof Slime target) || target.getSize() != 1
                || caster.distanceToSqr(target) > range * range || !matchesEdibleType(spec, target)) {
            return false;
        }

        context.level().playSound(null, caster, SoundEvents.FROG_TONGUE, SoundSource.NEUTRAL, 2.0F, 1.0F);
        float damage = (float) caster.getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (target.hurt(caster.damageSources().playerAttack(caster), damage)) {
            context.level().playSound(null, caster, SoundEvents.FROG_EAT, SoundSource.NEUTRAL, 2.0F, 1.0F);
            if (!target.isAlive()) {
                target.remove(Entity.RemovalReason.KILLED);
            }
        }
        return true;
    }

    private static boolean matchesEdibleType(MorphAbilitySpec spec, Slime target) {
        JsonElement targets = spec.parameters().get("targets");
        if (targets == null) return Frog.canEat(target);
        if (!targets.isJsonArray()) return false;

        EntityType<?> entityType = target.getType();
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entityType);
        for (JsonElement entry : targets.getAsJsonArray()) {
            if (!(entry instanceof JsonPrimitive value) || !value.isString()) continue;
            String key = value.getAsString();
            boolean tag = key.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? key.substring(1) : key);
            if (id != null && (tag ? entityType.is(TagKey.create(Registries.ENTITY_TYPE, id)) : id.equals(entityId))) {
                return true;
            }
        }
        return false;
    }
}
