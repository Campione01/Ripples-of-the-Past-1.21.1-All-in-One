package rotp.core.impl.stands.goldexperience;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.init.power.ModStandAbilities;
import rotp.core.api.creature.LifeformTier;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The menu of a Gold Experience user's lifeforms, as the server keeps it: the rows it shows him, and the one revert it
 * lets him ask for. His client only asks; this decides.
 */
public final class GoldExperienceLifeformRoster {
    public static final int MAX_ROWS = 256;

    private GoldExperienceLifeformRoster() {}

    public enum Place {
        /** Loaded where its user is: it can be reverted from the menu. */
        HERE,
        /** Still turning into the creature, where its user is: it can be reverted too. */
        FORMING,
        /** Loaded, in another dimension. */
        ELSEWHERE,
        /** In a chunk nobody has loaded: only its last known place is known. */
        UNLOADED;

        public boolean revertible() {
            return this == HERE || this == FORMING;
        }
    }

    public enum Answer {
        NONE,
        REVERTED,
        /** It died, was reverted or no longer exists, or it is not his. */
        GONE,
        /** Not loaded where he is. */
        NOT_HERE,
        /** His Revert cannot be used right now; or, to take it off the panel, it still counts. */
        REFUSED,
        /** Past its counting time it is reality: it cannot be turned back (the owner's permanence). */
        PERMANENT,
        /** Taken off his panel, the creature left as it is. */
        FORGOTTEN
    }

    public record Row(UUID id, @Nullable ResourceLocation type, @Nullable Component name, Component source,
            @Nullable ResourceLocation dimension, @Nullable Vec3 pos, int entityId, long age, boolean counts, Place place,
            @Nullable ResourceLocation standId, int standResolveLevel, int geneCopyTicksLeft, int lifeformPoints) {
        public Row {
            if (standResolveLevel < 0 || geneCopyTicksLeft < -1 || geneCopyTicksLeft > GECreatedLifeformEffect.MAX_COPY_TICKS
                    || lifeformPoints < 0 || lifeformPoints > LifeformTier.MAX_POINT_CAP) {
                throw new IllegalArgumentException("Invalid lifeform roster metadata");
            }
        }

        public Row(UUID id, @Nullable ResourceLocation type, @Nullable Component name, Component source,
                @Nullable ResourceLocation dimension, @Nullable Vec3 pos, int entityId, long age, boolean counts, Place place) {
            this(id, type, name, source, dimension, pos, entityId, age, counts, place, null, 0, -1, 0);
        }
    }

    public static List<Row> rows(LivingEntity user) {
        List<Row> rows = allRows(user);
        rows.sort(nearestFirst(user.level().dimension().location(), user.position()));
        return rows.size() > MAX_ROWS ? List.copyOf(rows.subList(0, MAX_ROWS)) : rows;
    }

    static List<Row> allRows(LivingEntity user) {
        List<Row> rows = new ArrayList<>();
        StandPower standPower = StandPower.get(user);
        if (standPower == null) {
            return rows;
        }
        long gameTime = user.level().getGameTime();
        standPower.userStandEffects.getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                .filter(effect -> !effect.isStopped() && effect.getTargetUUID() != null)
                .forEach(effect -> rows.add(row(effect, user, gameTime)));
        return rows;
    }

    /** Nearest first in the player's dimension, then the rest, nearest first by their coordinates. */
    public static Comparator<Row> nearestFirst(@Nullable ResourceLocation playerDimension, Vec3 playerPos) {
        return Comparator.comparing((Row row) -> playerDimension == null || !playerDimension.equals(row.dimension()))
                .thenComparingDouble(row -> row.pos() != null ? row.pos().distanceToSqr(playerPos) : Double.MAX_VALUE);
    }

    private static Row row(GECreatedLifeformEffect effect, LivingEntity user, long gameTime) {
        Entity target = effect.getTarget();
        Place place;
        if (target == null || !target.isAlive()) {
            place = Place.UNLOADED;
        }
        else if (target.level() != user.level()) {
            place = Place.ELSEWHERE;
        }
        else {
            place = target instanceof GETransformationEntity ? Place.FORMING : Place.HERE;
        }
        boolean loaded = place != Place.UNLOADED;
        ResourceKey<Level> dimension = loaded ? target.level().dimension() : effect.getLastDimension();
        Vec3 pos = loaded ? target.position() : effect.getLastPos();
        Entity body = target instanceof GETransformationEntity forming ? forming.getTransformationTarget() : target;
        StandPower power = body instanceof LivingEntity living ? StandPower.get(living) : null;
        boolean hasStand = power != null && power.hasPower();
        boolean counts = effect.countsTowardLimit(gameTime);
        return new Row(effect.getTargetUUID(), effect.getLifeformType(), effect.getLifeformName(), effect.getSourceName(),
                dimension != null ? dimension.location() : null, pos,
                place.revertible() ? target.getId() : -1,
                effect.getAge(gameTime), counts, place, hasStand ? power.getPowerType().getId() : effect.copyStandId(),
                hasStand ? power.getResolveLevel() : effect.copyStandResolveLevel(),
                effect.isGeneCopy() ? effect.remainingCountedTicks(gameTime) : -1, counts ? effect.lifeformPoints() : 0);
    }

    /** The user asks to revert his lifeform with this UUID from the menu. */
    public static Answer revert(LivingEntity user, UUID lifeformId) {
        StandPower standPower = StandPower.get(user);
        if (standPower == null || !standPower.hasPower()) {
            return Answer.REFUSED;
        }
        GECreatedLifeformEffect effect = standPower.userStandEffects
                .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                .filter(lifeform -> !lifeform.isStopped() && lifeformId.equals(lifeform.getTargetUUID()))
                .findFirst().orElse(null);
        if (effect == null) {
            return Answer.GONE;
        }
        if (!effect.countsTowardLimit(user.level().getGameTime())) {
            return Answer.PERMANENT;
        }
        Ability revert = revertAbility(standPower);
        if (revert == null || !revert.isAbilityUnlocked(standPower) || !revert.checkConditions(standPower).isPositive()) {
            return Answer.REFUSED;
        }
        Entity target = effect.getTarget();
        // any distance: one still counting turns back by itself past 128 blocks
        if (target == null || !target.isAlive() || target.level() != user.level()) {
            return Answer.NOT_HERE;
        }
        GoldExperienceRevertLifeformAbility.revertLifeform(standPower, effect);
        return Answer.REVERTED;
    }

    /** The user takes a permanent lifeform off his panel: its record ends and the creature stays as it is, wherever. */
    public static Answer forget(LivingEntity user, UUID lifeformId) {
        StandPower standPower = StandPower.get(user);
        GECreatedLifeformEffect effect = standPower == null ? null : standPower.userStandEffects
                .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                .filter(lifeform -> !lifeform.isStopped() && lifeformId.equals(lifeform.getTargetUUID()))
                .findFirst().orElse(null);
        if (effect == null) {
            return Answer.GONE;
        }
        if (effect.countsTowardLimit(user.level().getGameTime())) {
            return Answer.REFUSED;
        }
        effect.forget();
        return Answer.FORGOTTEN;
    }

    /** The Revert of this Stand's moveset (Gold Experience's own, or an add-on's that reuses it), if it has one. */
    @Nullable
    public static Ability revertAbility(StandPower standPower) {
        if (standPower == null || !standPower.hasPower()) {
            return null;
        }
        return standPower.getMoveset().abilities.values().stream()
                .filter(GoldExperienceRevertLifeformAbility.class::isInstance)
                .findFirst().orElse(null);
    }
}
