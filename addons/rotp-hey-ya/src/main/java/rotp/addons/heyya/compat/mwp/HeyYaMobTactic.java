package rotp.addons.heyya.compat.mwp;

import java.util.Comparator;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.addons.heyya.Detour;
import rotp.addons.heyya.Foresight;
import rotp.addons.heyya.HeyYaAbility;
import rotp.addons.heyya.HeyYaMod;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Hey Ya! coaches the fighter. Only the creature's own body can land a hit. */
public final class HeyYaMobTactic implements MobStandTactic {
    private static final int VOICE_RANGE = 8;

    public static void register() {
        MobStandTactics.register(HeyYaMod.id("hey_ya"), new HeyYaMobTactic());
    }

    @Override
    public boolean think(MobStandTacticContext context) {
        Mob mob = context.mob();
        StandPower power = context.power();
        if (!(mob.level() instanceof ServerLevel level) || MobStandAI.think(mob) != MobStandAI.Think.PRESS
                || !MobStandAI.maySummon(mob, power)) return false;

        LivingEntity target = context.target();
        boolean fighting = context.inCombat() && target != null && canFight(mob, target);
        var bond = CreatureBonds.bondOf(mob);
        LivingEntity owner = bond == null ? null : CreatureBonds.ownerEntity(level, bond.owner());
        if (owner != null && !inVoiceRange(mob, owner)) owner = null;

        boolean cheerReady = !power.isAbilityOnCooldown("cheer_on");
        boolean pingReady = !power.isAbilityOnCooldown("foresight");
        if (!fighting && !cheerReady && !pingReady) return context.inCombat();
        LivingEntity threat = fighting ? target : owner == null ? null : threatToGroup(mob, owner);
        LivingEntity recipient = cheerReady ? chooseRecipient(mob, owner, threat != null, bond != null) : null;

        // A hint is a private observation, independent of whether its recipient has a Stand.
        ServerPlayer listener = owner instanceof ServerPlayer player ? player
                : recipient instanceof ServerPlayer ally ? ally : null;
        if (listener != null && threat != null && listener.distanceToSqr(threat) > Foresight.radius(listener) * Foresight.radius(listener)) {
            threat = null;
        }
        BlockPos treasure = listener != null && threat == null && pingReady
                ? Foresight.nearbyOpportunity(listener) : null;
        boolean hint = pingReady && listener != null && (threat != null || treasure != null);
        if (!fighting && recipient == null && !hint) return context.inCombat();
        // MWP's beginTactic expects a physical StandEntity. The core slot API also summons shoulder Stands.
        if (!power.isSummoned() && !StandSlots.summon(mob, StandSlots.slotOf(power))) return false;

        if (hint) cast(power, "foresight", listener, threat, treasure);
        boolean cheered = recipient != null && cast(power, "cheer_on", recipient, null, null);
        if (fighting && canFight(mob, target)) {
            var decision = StandCombatControl.engage(mob, target, true, false);
            if (!cheered && !cast(power, "lucky_break", mob, null, null) && Detour.canUse(mob)) {
                cast(power, "detour", mob, null, null);
            }
            if (cheered && recipient == mob && decision != StandCombatControl.Decision.RETREAT
                    && !MobStandAI.standOnly(mob) && mob.getAttribute(Attributes.ATTACK_DAMAGE) != null
                    && mob.canAttack(target) && mob.isWithinMeleeAttackRange(target) && mob.hasLineOfSight(target)) {
                mob.swing(InteractionHand.MAIN_HAND);
                mob.doHurtTarget(target);
            }
        }
        return true;
    }

    @Nullable
    private static LivingEntity threatToGroup(Mob mob, LivingEntity owner) {
        return mob.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(Foresight.RADIUS),
                other -> other.isAlive() && owner.distanceToSqr(other) <= Foresight.RADIUS * Foresight.RADIUS
                        && CreatureBonds.relation(mob, other) == Relation.HOSTILE
                        && MobStandAI.mayStandStrike(mob, other))
                .stream().min(Comparator.comparingDouble(owner::distanceToSqr)).orElse(null);
    }

    @Nullable
    private static LivingEntity chooseRecipient(Mob mob, @Nullable LivingEntity owner, boolean danger, boolean bonded) {
        if (owner != null && needsCheer(owner)) return owner;
        if (bonded) {
            LivingEntity friend = mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(VOICE_RANGE),
                    ally -> !(ally instanceof StandEntity) && inVoiceRange(mob, ally)
                            && needsCheer(ally) && CreatureBonds.relation(mob, ally) == Relation.FRIEND)
                    .stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            if (friend != null) return friend;
        }
        if (danger && owner != null) return owner;
        return danger || needsCheer(mob) ? mob : null;
    }

    private static boolean canFight(Mob mob, LivingEntity target) {
        Relation relation = CreatureBonds.relation(mob, target);
        return target.isAlive() && target.level() == mob.level() && relation != Relation.SELF
                && !relation.isFriendly() && !mob.isAlliedTo(target) && !CreatureBonds.refusesTarget(mob, target)
                && MobStandAI.target(mob) == target && MobStandAI.mayStandStrike(mob, target);
    }

    private static boolean inVoiceRange(Mob mob, LivingEntity ally) {
        return ally.isAlive() && !ally.isSpectator() && mob.level() == ally.level()
                && mob.distanceToSqr(ally) <= VOICE_RANGE * VOICE_RANGE;
    }

    private static boolean needsCheer(LivingEntity ally) {
        return ally.getHealth() < ally.getMaxHealth() || ally.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                || ally.hasEffect(MobEffects.DIG_SLOWDOWN) || ally.hasEffect(MobEffects.WEAKNESS);
    }

    private static boolean cast(StandPower power, String name, LivingEntity recipient,
            @Nullable LivingEntity threat, @Nullable BlockPos treasure) {
        var blocked = MobPowerConfig.BLOCKED_STAND_ACTIONS_FOR_MOBS.get();
        if (blocked.contains(name) || blocked.contains(HeyYaMod.MOD_ID + ":" + name)
                || !(power.getAbility(name) instanceof HeyYaAbility ability)
                || !ability.isAbilityAvailable(power) || !ability.checkConditions(power).isPositive()) return false;
        ability.advise(power, recipient, threat, treasure);
        return true;
    }
}
