package rotp.addons.stand_bearing_creatures.api;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.slf4j.Logger;

/**
 * The per-Stand tactics of the mob Stand AI (R773 STANDPOOL): one tactic per Stand id, asked by the AI at each think
 * (StandPowerMobGoal). The first registration for a Stand id stands and a second is refused (logged): only that Stand's
 * own add-on should register it, and a silent take-over would hang on mod load order. A tactic that throws is logged once
 * per Stand id and that think goes on with the normal picks; a broken tactic never breaks the mob AI. Its suits check
 * keeps a creature's random roll off a Stand its body cannot use; one that throws is logged once and counts as suiting.
 */
public final class MobStandTactics {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, MobStandTactic> BY_STAND = new ConcurrentHashMap<>();
    private static final Set<ResourceLocation> WARNED = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> WARNED_SUITS = ConcurrentHashMap.newKeySet();

    /** Registers the tactic of a Stand; false (and nothing changes) when that Stand already has one. */
    public static boolean register(ResourceLocation standId, MobStandTactic tactic) {
        Objects.requireNonNull(standId, "standId");
        Objects.requireNonNull(tactic, "tactic");
        MobStandTactic before = BY_STAND.putIfAbsent(standId, tactic);
        if (before != null && before != tactic) {
            LOGGER.warn("A mob Stand tactic for {} is already registered; the second one is refused", standId);
            return false;
        }
        return true;
    }

    /** Removes this tactic of the Stand (not another one registered for it). */
    public static boolean unregister(ResourceLocation standId, MobStandTactic tactic) {
        return BY_STAND.remove(standId, tactic);
    }

    @Nullable
    public static MobStandTactic forStand(ResourceLocation standId) {
        return BY_STAND.get(standId);
    }

    public static boolean has(@Nullable StandPower power) {
        return power != null && power.hasPower() && power.getPowerType() != null
                && BY_STAND.containsKey(power.getPowerType().getId());
    }

    /** The AI's think: true when the Stand's tactic claims it. */
    public static boolean think(Mob mob, @Nullable LivingEntity target, StandPower power, boolean inCombat) {
        if (power == null || !power.hasPower() || power.getPowerType() == null) {
            return false;
        }
        ResourceLocation standId = power.getPowerType().getId();
        MobStandTactic tactic = BY_STAND.get(standId);
        if (tactic == null) {
            return false;
        }
        try {
            return tactic.think(new MobStandTacticContext(mob, target, power, inCombat));
        }
        catch (RuntimeException exception) {
            if (WARNED.add(standId)) {
                LOGGER.warn("The mob Stand tactic of {} failed; its thinks go to the normal picks: {}", standId,
                        exception.toString());
            }
            return false;
        }
    }

    /** Whether the creature's body suits the Stand: its tactic's answer, true with no tactic or a failing one. */
    public static boolean suits(ResourceLocation standId, LivingEntity creature) {
        MobStandTactic tactic = BY_STAND.get(standId);
        if (tactic == null) {
            return true;
        }
        try {
            return tactic.suits(creature);
        }
        catch (RuntimeException exception) {
            if (WARNED_SUITS.add(standId)) {
                LOGGER.warn("The mob Stand suits check of {} failed; the Stand stays in the roll: {}", standId,
                        exception.toString());
            }
            return true;
        }
    }

    private MobStandTactics() {}
}
