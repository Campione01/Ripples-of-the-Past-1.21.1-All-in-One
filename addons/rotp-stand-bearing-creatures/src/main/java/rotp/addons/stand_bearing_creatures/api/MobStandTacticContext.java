package rotp.addons.stand_bearing_creatures.api;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * One think of a creature's Stand AI: the creature, its target (null when it has none), its Stand power, and whether it
 * is in combat (a live target within the Stand's reach; out of combat the target, if any, is too far).
 */
public record MobStandTacticContext(Mob mob, @Nullable LivingEntity target, StandPower power, boolean inCombat) {
}
