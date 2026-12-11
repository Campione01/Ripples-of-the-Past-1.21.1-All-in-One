package rotp.addons.stand_bearing_creatures.api;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;

/** One creature's roll as an adjuster sees it: the creature, what it rolled (null if nothing), and what gave the roll. */
public record MobStandRollQuery(LivingEntity mob, @Nullable StandType rolled, MobStandSource source, RandomSource random) {
}
