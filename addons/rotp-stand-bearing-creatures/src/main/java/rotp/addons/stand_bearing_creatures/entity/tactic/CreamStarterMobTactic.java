package rotp.addons.stand_bearing_creatures.entity.tactic;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;

/**
 * Cream Starter on a creature (Hot Pants' flesh spray, which closes wounds or chokes and blinds): in combat, a hurt user
 * sprays itself (6 health), else a target within 6 blocks gets the spray in its face (blindness, slowness and a
 * little damage). One spray every 12 seconds. The add-on's own moves are player-only (CreamStandActionAbility).
 */
public final class CreamStarterMobTactic implements MobStandTactic {
    static final String COOLDOWN = "rotp_mwp:cream_starter_spray";
    static final int COOLDOWN_TICKS = 12 * 20;
    static final float SELF_HEAL = 6.0F;
    private static final float STAMINA_COST = 90.0F;
    private static final double SPRAY_RANGE = 6.0D;
    private static final ResourceLocation MEAT_PARTICLE =
            MobStandAdapters.CREAM_STARTER.withPath("meat_particle");
    private static final ResourceLocation SPRAY_SOUND =
            MobStandAdapters.CREAM_STARTER.withPath("cs_shot");

    static void sprayEffects(ServerLevel level, Mob user, LivingEntity target) {
        CompoundTag options = new CompoundTag();
        options.putString("owner_uuid", user.getStringUUID());
        BuiltInRegistries.PARTICLE_TYPE.getOptional(MEAT_PARTICLE)
                .flatMap(type -> type.codec().codec().parse(NbtOps.INSTANCE, options).result())
                .ifPresent(particle -> level.sendParticles(particle, target.getX(), target.getY(0.5D), target.getZ(),
                        12, 0.25D, 0.35D, 0.25D, 0.04D));
        BuiltInRegistries.SOUND_EVENT.getOptional(SPRAY_SOUND)
                .ifPresent(sound -> level.playSound(null, target.getX(), target.getY(), target.getZ(),
                        sound, target.getSoundSource(), 1.0F, 1.0F));
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        LivingEntity target = context.target();
        if (!context.inCombat() || target == null || !(mob.level() instanceof ServerLevel level)
                || !TacticCooldowns.ready(mob, COOLDOWN)) {
            return false;
        }
        boolean heal = needsSelfHeal(mob);
        if (!StandPowerMobGoal.beginTactic(mob, context.power(), STAMINA_COST,
                () -> heal ? needsSelfHeal(mob) : StandPowerMobGoal.canReachTacticTarget(mob, target, SPRAY_RANGE))) {
            return false;
        }
        if (heal) {
            // the flesh closes the wound itself: a heal, not regeneration, which undead creatures ignore
            mob.heal(SELF_HEAL);
        }
        else {
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0), mob);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1), mob);
            target.hurt(mob.damageSources().mobAttack(mob), 1.0F);
        }
        sprayEffects(level, mob, heal ? mob : target);
        TacticCooldowns.start(mob, COOLDOWN, COOLDOWN_TICKS);
        return true;
    }

    private static boolean needsSelfHeal(Mob mob) {
        return mob.isAlive() && mob.getHealth() < mob.getMaxHealth() * 0.6F;
    }
}
