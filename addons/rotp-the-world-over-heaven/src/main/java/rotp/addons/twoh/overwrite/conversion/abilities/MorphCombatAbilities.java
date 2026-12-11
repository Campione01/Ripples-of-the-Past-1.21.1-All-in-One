package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.function.Predicate;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

import rotp.addons.twoh.net.MorphAbilityPayload.Effect;
import rotp.addons.twoh.net.MorphAbilityPayload.Cue;
import rotp.core.api.power.PowerEffectImmunity.Kind;

final class MorphCombatAbilities {
    private static final int BEAM_PROGRESS_INTERVAL = 5;
    private MorphCombatAbilities() {}

    static boolean beam(MorphAbilityContext context, MorphAbilitySpec spec) {
        double range = spec.number("range", 15.0);
        LivingEntity target = context.target(range);
        if (target == null || !context.canAffect(target)) return false;

        ServerPlayer player = context.player();
        int lockTicks = Math.max(1, spec.integer("lock_ticks", 80));
        long finishAt = context.level().getGameTime() + lockTicks;
        float magicDamage = (float) spec.number("damage", 6.0);
        Vec3 lockedPosition = target.getEyePosition();
        context.effect(Cue.BEAM_START, target, player.getEyePosition(), lockedPosition, lockTicks);
        context.onCancel(() -> context.effect(Cue.BEAM_END, null, player.getEyePosition(), lockedPosition,
                Effect.BEAM_CANCELLED_TICKS));

        if (lockTicks > BEAM_PROGRESS_INTERVAL) {
            context.after(BEAM_PROGRESS_INTERVAL, () -> syncBeamProgress(context, target, lockedPosition, finishAt));
        }
        context.after(lockTicks, () -> {
            // The lock follows the original target, even if the caster aims elsewhere.
            if (context.canAffect(target) && player.distanceToSqr(target) <= range * range && player.hasLineOfSight(target)) {
                context.effect(Cue.BEAM_END, target, player.getEyePosition(), target.getEyePosition(), 0);
                applyBeamDamage(player, target, magicDamage);
            } else {
                context.cancel();
            }
        });
        return true;
    }

    private static void syncBeamProgress(MorphAbilityContext context, LivingEntity target, Vec3 lockedPosition, long finishAt) {
        int remaining = (int) (finishAt - context.level().getGameTime());
        if (remaining <= 0) {
            return;
        }
        boolean present = target.level() == context.level() && !target.isRemoved();
        context.effect(Cue.BEAM_PROGRESS, present ? target : null, context.player().getEyePosition(),
                present ? target.getEyePosition() : lockedPosition, remaining);
        if (remaining > BEAM_PROGRESS_INTERVAL) {
            context.after(BEAM_PROGRESS_INTERVAL, () -> syncBeamProgress(context, target, lockedPosition, finishAt));
        }
    }

    private static void applyBeamDamage(ServerPlayer player, LivingEntity target, float magicDamage) {
        float attack = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        int previousFrames = target.invulnerableTime;
        boolean hit = magicDamage > 0 && target.hurt(player.damageSources().indirectMagic(player, player), magicDamage);
        if (attack <= 0 || !target.isAlive()) return;

        var attackSource = player.damageSources().playerAttack(player);
        int magicFrames = target.invulnerableTime;
        if (hit && previousFrames <= 10 && magicFrames > 10 && !attackSource.is(DamageTypeTags.BYPASSES_COOLDOWN)) {
            // Let both parts of this hit land while keeping the greater cooldown afterwards.
            target.invulnerableTime = previousFrames;
            try {
                target.hurt(attackSource, attack);
            } finally {
                target.invulnerableTime = Math.max(magicFrames, target.invulnerableTime);
            }
        } else {
            target.hurt(attackSource, attack);
        }
    }

    static boolean sonicBoom(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        double range = spec.number("range", 15.0);
        LivingEntity target = context.target(range, true);
        Vec3 from = player.position().add(0.0, 1.6, 0.0);
        Vec3 to = target == null ? from.add(context.direction().scale(range)) : target.getEyePosition();

        context.effect(Cue.SONIC_BOOM, target, from, to, 1);
        playSound(context, SoundEvents.WARDEN_SONIC_BOOM, 3.0F);
        if (target != null && context.canAffect(target)
                && target.hurt(player.damageSources().sonicBoom(player), (float) spec.number("damage", 10.0))) {
            double resistance = 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            Vec3 direction = to.subtract(from).normalize();
            double horizontal = spec.number("knockback_h", 2.5) * resistance;
            double vertical = spec.number("knockback_v", 0.5) * resistance;
            context.affect(target, Kind.DISPLACEMENT,
                    () -> target.push(direction.x * horizontal, direction.y * vertical, direction.z * horizontal));
        }
        darknessPulse(context, spec.number("darkness_radius", 0.0), spec.integer("darkness_duration", 260));
        return true;
    }

    private static void darknessPulse(MorphAbilityContext context, double radius, int duration) {
        if (radius <= 0 || duration <= 0) return;
        ServerPlayer caster = context.player();
        int refreshThreshold = Math.min(duration, 200) - 1;
        for (ServerPlayer target : context.level().getPlayers(player -> player.gameMode.isSurvival()
                && caster.position().closerThan(player.position(), radius) && context.canAffect(player))) {
            MobEffectInstance existing = target.getEffect(MobEffects.DARKNESS);
            if (existing == null || existing.endsWithin(refreshThreshold)) {
                context.affect(target, Kind.STATE,
                        () -> target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0, false, false), caster));
            }
        }
    }

    static boolean roar(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        double radius = spec.number("radius", 4.0);
        float damage = (float) spec.number("damage", 6.0);
        double knockback = spec.number("knockback", 4.0);
        Predicate<LivingEntity> excluded = roarExclusion(spec.text("exclude", "illagers"));
        var source = player.damageSources().mobAttack(player);
        playSound(context, SoundEvents.RAVAGER_ROAR, 1.0F);
        for (LivingEntity target : context.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                entity -> player.distanceToSqr(entity) <= radius * radius && !(entity instanceof Ravager)
                        && !excluded.test(entity) && context.canAffect(entity))) {
            if (target.hurt(source, damage)) {
                double dx = target.getX() - player.getX();
                double dz = target.getZ() - player.getZ();
                double distanceSquared = Math.max(dx * dx + dz * dz, 0.001);
                context.affect(target, Kind.DISPLACEMENT,
                        () -> target.push(dx / distanceSquared * knockback, 0.2, dz / distanceSquared * knockback));
            }
        }
        Vec3 center = player.getBoundingBox().getCenter();
        context.level().sendParticles(ParticleTypes.POOF, center.x, center.y, center.z, 40, 0, 0, 0, 0.2);
        player.gameEvent(GameEvent.ENTITY_ACTION);
        return true;
    }

    private static Predicate<LivingEntity> roarExclusion(String exclude) {
        if (exclude.equals("illagers")) return AbstractIllager.class::isInstance;
        if (exclude.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(exclude.substring(1));
            if (id != null) {
                var tag = TagKey.create(Registries.ENTITY_TYPE, id);
                return entity -> entity.getType().is(tag);
            }
        } else {
            ResourceLocation id = ResourceLocation.tryParse(exclude);
            if (id != null) return entity -> id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        }
        return entity -> false;
    }

    private static void playSound(MorphAbilityContext context, SoundEvent sound, float volume) {
        ServerPlayer player = context.player();
        ServerLevel level = context.level();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.HOSTILE, volume, 1.0F);
    }
}
