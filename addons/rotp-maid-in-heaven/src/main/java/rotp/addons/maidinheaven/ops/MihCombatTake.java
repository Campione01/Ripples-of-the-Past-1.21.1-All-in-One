package rotp.addons.maidinheaven.ops;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.whitesnake.ability.WhitesnakeRemoveStandDiscAbility;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Kind;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Outcome;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class MihCombatTake {
    public static final ResourceLocation WHITESNAKE =
            ResourceLocation.fromNamespaceAndPath(MaidInHeavenAddon.WHITESNAKE_ID, "whitesnake");
    private static final ResourceLocation SOURCE = MaidInHeavenAddon.id("combat_take");

    private static final Map<UUID, StandEntity> SHOWS = new HashMap<>();
    private static final Map<UUID, UUID> TARGETS = new HashMap<>();
    private static final Map<UUID, Long> READY_AT = new HashMap<>();

    private MihCombatTake() {}

    public static boolean think(Mob maid, @Nullable LivingEntity candidate, StandPower power, boolean inCombat) {
        if (!inCombat || maid.level().isClientSide() || !maid.isAlive()) {
            return false;
        }

        UUID maidId = maid.getUUID();
        StandEntity running = SHOWS.get(maidId);
        if (running != null) {
            if (!enabled(maid) || MihDiscStands.isPageOpen(maid)) {
                cancel(maid);
                return false;
            }
            return true;
        }

        if (!enabled(maid)) {
            return false;
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (MihOperations.isBusy(maid) || WhitesnakeDiscShows.isPlaying(stand) || MihDiscStands.isPageOpen(maid)
                || maid.level().getGameTime() < READY_AT.getOrDefault(maidId, 0L)
                || power.isAbilityOnCooldown(WhitesnakeDiscShows.ABILITY)
                || !WHITESNAKE.equals(power.getPowerType().getId())
                || power.getAbility(WhitesnakeDiscShows.ABILITY) == null
                || (stand != null && LivingComponentAction.getCurEntityAction(stand, PowerClass.STAND) != null)) {
            return false;
        }

        LivingEntity target = candidate instanceof StandEntity manifestation ? manifestation.getUser() : candidate;
        if (!validTarget(maid, target)) {
            return false;
        }
        StandInstance original = MihMaids.standOf(target).orElse(null);
        if (original == null || TARGETS.containsKey(target.getUUID())) {
            return false;
        }
        if (!hostileTarget(maid, target) || !WhitesnakeDiscShows.inRange(maid, target)) {
            return false;
        }
        return start(maid, power, stand, target, original);
    }

    private static boolean enabled(Mob maid) {
        return DiscBackpack.fight(maid) && MihConfig.combatDiscTheft();
    }

    private static boolean validTarget(Mob maid, @Nullable LivingEntity target) {
        return target instanceof Mob && target.isAlive() && !target.isRemoved() && target.level() == maid.level()
                && !BossLikeEntities.is(target);
    }

    // never a creature of a player her owner may not harm (with PvP off, unless it hurt her side lately), as her Stands
    // strike none
    private static boolean hostileTarget(Mob maid, LivingEntity target) {
        return CreatureBonds.relation(maid, target) == Relation.HOSTILE
                && !CreatureBonds.isProtectedCreature(maid, target);
    }

    private static boolean start(Mob maid, StandPower power, @Nullable StandEntity stand, LivingEntity target,
            StandInstance original) {
        boolean summonedHere = stand == null;
        if (summonedHere && MobStandAI.maySummon(maid, power) && power.getPowerType() instanceof EntityStandType type
                && type.summon(maid, power)) {
            stand = power.getSummonedStandEntity();
        }
        if (stand == null) {
            return false;
        }

        StandEntity performer = stand;
        UUID maidId = maid.getUUID();
        UUID targetId = target.getUUID();
        TARGETS.put(targetId, maidId);
        SHOWS.put(maidId, performer);
        boolean started = false;
        try {
            started = WhitesnakeDiscShows.play(performer, target, Kind.TAKE, WhitesnakeDiscShows.DEFAULT_WINDUP_TICKS,
                    outcome -> finish(maid, power, performer, target, original, summonedHere, outcome));
            return started;
        }
        finally {
            if (!started) {
                TARGETS.remove(targetId, maidId);
                SHOWS.remove(maidId, performer);
                if (summonedHere) {
                    MihOperations.putAway(maid);
                }
            }
        }
    }

    private static void finish(Mob maid, StandPower power, StandEntity performer, LivingEntity target,
            StandInstance original, boolean summonedHere, Outcome outcome) {
        UUID maidId = maid.getUUID();
        UUID targetId = target.getUUID();
        SHOWS.remove(maidId, performer);
        int ticks = MihConfig.combatDiscTheftCooldownSeconds() * 20;
        if (ticks > 0) {
            READY_AT.put(maidId, maid.level().getGameTime() + ticks);
        }
        if (summonedHere) {
            MihScheduler.later(MihOperations.PUT_AWAY_TICKS, () -> {
                if (power.getSummonedStandEntity() == performer) {
                    MihOperations.putAway(maid);
                }
            });
        }
        try {
            if (outcome == Outcome.PERFORMED) {
                power.setAbilityCooldown(WhitesnakeDiscShows.ABILITY, WhitesnakeRemoveStandDiscAbility.COOLDOWN_TICKS);
                power.setAbilityCooldown(WhitesnakeRemoveStandDiscAbility.MEMORY_REMOVAL_ABILITY,
                        WhitesnakeRemoveStandDiscAbility.COOLDOWN_TICKS);
                take(maid, target, original);
            }
        }
        finally {
            TARGETS.remove(targetId, maidId);
        }
    }

    private static void take(Mob maid, LivingEntity target, StandInstance original) {
        if (!enabled(maid) || MihDiscStands.isPageOpen(maid) || !validTarget(maid, target)) {
            return;
        }
        StandPower targetPower = StandPower.get(target);
        if (targetPower == null || targetPower.getStandInstance().orElse(null) != original
                || !maid.getUUID().equals(TARGETS.get(target.getUUID()))) {
            return;
        }
        if (!hostileTarget(maid, target) || !WhitesnakeDiscShows.inRange(maid, target)) {
            return;
        }
        var result = StandPowerTransitions.extract(targetPower, original.getStandId(), new TransitionContext(SOURCE, maid));
        if (result.applied()) {
            ItemStack disc = StandDiscItem.withStand(result.previous().orElseThrow());
            StandDiscItem.markPutOut(target, disc);
            DiscBackpack.add(maid, disc, null);
            MihDiscStands.requestTakeUp(maid);
        }
    }

    public static void cancel(Mob maid) {
        WhitesnakeDiscShows.cancel(SHOWS.get(maid.getUUID()));
    }

    public static void reset() {
        SHOWS.clear();
        TARGETS.clear();
        READY_AT.clear();
    }
}
