package rotp.addons.twoh.overwrite.conversion.abilities;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.power.PowerEffectImmunity.Kind;

final class MorphMotionAbilities {
    private MorphMotionAbilities() {}

    static boolean ram(MorphAbilityContext context, MorphAbilitySpec spec) {
        double range = spec.number("range", 3.0);
        var target = context.attackTarget(range, false);
        if (target == null) return false;

        int runup = spec.integer("runup", 0);
        if (runup > 0) {
            context.after(runup, () -> {
                var current = context.attackTarget(range, false);
                if (current != null && current.owner() == target.owner()) {
                    strike(context, current, spec, true);
                }
            });
        } else {
            strike(context, target, spec, false);
        }
        return true;
    }

    private static void strike(MorphAbilityContext context, MorphAbilityContext.AttackTarget hit, MorphAbilitySpec spec, boolean goat) {
        ServerPlayer caster = context.player();
        LivingEntity target = hit.owner();
        double defaultDamage = goat ? 2.0 : caster.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float damage = (float) spec.number("damage", defaultDamage);
        if (damage <= 0 || !hit.contact().hurt(caster.damageSources().playerAttack(caster), damage)) return;

        if (goat) {
            double knockback = spec.number("knockback", 2.5);
            displace(context, target, () -> target.knockback(knockback,
                    caster.getX() - target.getX(), caster.getZ() - target.getZ()));
        } else {
            throwLikeHoglin(context, target, spec);
        }
    }

    private static void throwLikeHoglin(MorphAbilityContext context, LivingEntity target, MorphAbilitySpec spec) {
        ServerPlayer caster = context.player();
        // PlayerForms does not replace the player's base attack knockback attribute.
        double knockback = spec.number("knockback", 1.0);
        double force = knockback - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        if (force <= 0) return;

        displace(context, target, () -> {
            var random = context.level().getRandom();
            // HoglinBase passes this random offset directly to yRot.
            float yaw = random.nextInt(21) - 10;
            double horizontal = force * (random.nextFloat() * 0.5F + 0.2F);
            Vec3 away = new Vec3(target.getX() - caster.getX(), 0, target.getZ() - caster.getZ()).normalize();
            Vec3 motion = away.scale(horizontal).yRot(yaw);
            double lift = force * random.nextFloat() * 0.5;
            target.push(motion.x, lift, motion.z);
        });
    }

    static boolean toss(MorphAbilityContext context, LivingEntity target, MorphAbilitySpec spec) {
        double lift = spec.number("lift", 0.4) * Math.max(0, 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        return lift > 0 && displace(context, target, () -> target.push(0, lift, 0));
    }

    static boolean leap(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        Vec3 aim = context.direction();
        Vec3 horizontal = new Vec3(aim.x, 0, aim.z).normalize().scale(spec.number("forward", 0.0));
        Vec3 velocity = player.getDeltaMovement().add(horizontal);
        setCasterVelocity(player, new Vec3(velocity.x, spec.number("up", 1.0), velocity.z));
        return true;
    }

    static boolean dash(MorphAbilityContext context, MorphAbilitySpec spec) {
        double forward = spec.number("forward", 1.5);
        int ticks = spec.integer("ticks", 10);
        if (forward <= 0 || ticks <= 0) return false;

        Vec3 direction = context.form().entityType() == EntityType.CAMEL
                ? Vec3.directionFromRotation(0, context.player().getYRot()) : context.direction();
        Vec3 velocity = direction.scale(forward).add(0, spec.number("up", 0.0), 0);
        context.onCancel(() -> stopDash(context, velocity));
        dashTick(context, velocity, ticks);
        return true;
    }

    private static void dashTick(MorphAbilityContext context, Vec3 velocity, int remaining) {
        if (remaining == 0) {
            stopDash(context, velocity);
            return;
        }
        setCasterVelocity(context.player(), velocity);
        context.after(1, () -> dashTick(context, velocity, remaining - 1));
    }

    private static void stopDash(MorphAbilityContext context, Vec3 velocity) {
        ServerPlayer player = context.player();
        if (player.isAlive() && player.level() == context.level() && player.getDeltaMovement().equals(velocity)) {
            setCasterVelocity(player, Vec3.ZERO);
        }
    }

    private static boolean displace(MorphAbilityContext context, LivingEntity target, Runnable motion) {
        return context.canAffect(target) && context.affect(target, Kind.DISPLACEMENT, () -> {
            motion.run();
            target.hurtMarked = true;
        });
    }

    private static void setCasterVelocity(ServerPlayer player, Vec3 velocity) {
        player.setDeltaMovement(velocity);
        player.hasImpulse = true;
        player.hurtMarked = true;
    }
}
