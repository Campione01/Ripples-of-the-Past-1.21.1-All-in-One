package rotp.addons.twoh.overwrite.race;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandSlots;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerData;
import rotp.core.powersystem.ability.TrainableAbility;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;
import rotp.core.subsystems.timestop.TimeStopLearning;

final class RaceNativeValues {
    private static final ResourceLocation SPIN = ResourceLocation.parse("rotp_spin:spin");
    private static final String[] PRACTICE = {"BallHits", "Hijacks", "GoldenHits"};

    private RaceNativeValues() {}

    static @Nullable Access open(LivingEntity target, RaceOrder order) {
        if (order.operation().stand()) return stand(target, order);
        PlayerPower power = PlayerPower.get(target);
        if (power == null || power.getRetainedTemporaryType() != null) return null;
        PowerData data = power.getDataForPowerType(order.powerId());
        return switch (order.operation()) {
            case HAMON -> data instanceof HamonData hamon ? hamon(target, order, hamon) : null;
            case VAMPIRE -> target instanceof ServerPlayer && data instanceof VampirismData vampire
                    ? progress(target, order, data, Field.FULL_POWER, vampireTier(vampire)) : null;
            case PILLARMAN_STAGE -> target instanceof ServerPlayer && data instanceof PillarmanData pillar
                    ? pillarStage(target, order, pillar) : null;
            case PILLARMAN_MODE -> target instanceof ServerPlayer && data instanceof PillarmanData pillar
                    && pillar.getEvolutionStage() >= 3 ? progress(target, order, data, Field.MODE, pillar.getMode().ordinal()) : null;
            case SPIN -> target instanceof ServerPlayer && data != null && SPIN.equals(order.powerId())
                    ? spin(target, order, data) : null;
            default -> null;
        };
    }

    /** Of every power he holds that has a training. */
    static Map<ResourceLocation, Map<Field, Double>> trainings(LivingEntity target) {
        var found = new HashMap<ResourceLocation, Map<Field, Double>>();
        var power = PlayerPower.get(target);
        if (power == null) return found;
        for (var type : power.heldTypes()) {
            var training = training(target, type.getId(), power.getDataForPowerType(type.getId()));
            if (!training.isEmpty()) found.put(type.getId(), training);
        }
        return found;
    }

    /**
     * What comes or goes along with a power, by that power: with one he holds what he would lose beside it, with another what
     * he would get beside it. Only the Ultimate Lifeform does that: it brings Hamon, and takes back what it has only lent
     * ("HamonBefore" in its data). One that he became by himself ("CoreHamon" without it) leaves his Hamon alone.
     *
     * @param kept the Ultimate Lifeform that would come back to him, null when it would be a new one
     */
    static Map<ResourceLocation, List<ResourceLocation>> along(LivingEntity target, @Nullable RaceArchives.Slot kept) {
        var held = RaceHeld.of(target);
        var hamon = ModPlayerPowers.HAMON.get().getId();
        boolean moves;
        if (held.has(RaceChange.ULTIMATE)) {
            var data = PlayerPower.get(target).getDataForPowerType(RaceChange.ULTIMATE).serializeNBT(target.registryAccess());
            moves = held.has(hamon) && data.contains("HamonBefore") && !data.getCompound("HamonBefore").getBoolean("Held");
        } else {
            moves = !held.has(hamon)
                    && (kept == null || !kept.data().getBoolean("CoreHamon") || kept.data().contains("HamonBefore"));
        }
        return moves ? Map.of(RaceChange.ULTIMATE, List.of(hamon)) : Map.of();
    }

    private static Map<Field, Double> training(LivingEntity target, ResourceLocation power, @Nullable PowerData data) {
        if (data instanceof HamonData hamon) return hamonTraining(hamon);
        if (data instanceof VampirismData vampire) return Map.of(Field.FULL_POWER, vampireTier(vampire));
        if (data instanceof PillarmanData pillar) return pillarTraining(pillar);
        if (data != null && SPIN.equals(power)) {
            var lesson = spinLesson(target, data);
            if (lesson.isPresent()) return Map.of(Field.LESSON, (double) lesson.getAsInt());
        }
        return Map.of();
    }

    static List<RaceJobs.StandTraining> standTraining(LivingEntity target) {
        return StandSlots.powers(target).stream()
                .filter(power -> power.getPowerType() != null && power.getCurTypeData() != null)
                .map(power -> StandSlots.inSlot(target, StandSlots.slotOf(power), () -> standTraining(power)))
                .toList();
    }

    private static RaceJobs.StandTraining standTraining(StandPower power) {
        var data = power.getCurTypeData();
        var moveset = power.getMoveset();
        var abilities = new ArrayList<RaceJobs.AbilityTraining>();
        for (var entry : moveset.abilities.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            if (!(entry.getValue() instanceof TrainableAbility trainable)) continue;
            String trainingKey = trainable.getLearningAbilityName();
            float maxPoints = trainable.getMaxTrainingPoints(power);
            if (trainingKey == null || !(maxPoints > 0)) continue;
            boolean writable = data.getAbilityLearningProgressPoints(trainingKey) >= 0
                    && moveset.getAbility(trainingKey) instanceof TrainableAbility saved
                    && saved.getMaxTrainingPoints(power) > 0;
            double percent = 100.0 * data.getAbilityLearningProgressRatio(trainingKey, maxPoints);
            int timeStopTicks = trainable instanceof TimeStopAbility ? TimeStopLearning.getTimeStopTicks(power, trainingKey) : 0;
            abilities.add(new RaceJobs.AbilityTraining(entry.getKey(), trainingKey, percent, writable, timeStopTicks));
        }
        var resolve = power.usesResolve() ? new RaceJobs.ResolveTraining(power.getResolveLevel(), resolvePercent(power)) : null;
        return new RaceJobs.StandTraining(StandSlots.slotOf(power), power.getPowerType().getId(), data.getExp(), resolve, abilities);
    }

    private static double resolvePercent(StandPower power) {
        float span = power.resolveCounter.getMaxResolveValue(power);
        return span > 0 ? 100.0 * power.resolveCounter.getResolveValue() / span : 0;
    }

    private static Map<Field, Double> hamonTraining(HamonData data) {
        return Map.of(Field.BREATHING, (double) data.getBreathingLevel(),
                Field.STRENGTH, (double) data.getHamonStrengthLevel(), Field.CONTROL, (double) data.getHamonControlLevel());
    }

    private static Map<Field, Double> pillarTraining(PillarmanData data) {
        return Map.of(Field.STAGE, (double) data.getEvolutionStage(), Field.MODE, (double) data.getMode().ordinal());
    }

    private static double vampireTier(VampirismData data) {
        return data.isVampireAtFullPower() ? 1 : 0;
    }

    private static Access hamon(LivingEntity target, RaceOrder order, HamonData data) {
        return new Access(target, order,
                hamonTraining(data),
                Map.of(Field.BREATHING, (double) data.getBreathingLevel(),
                        Field.STRENGTH, (double) data.getStatPoints(HamonStat.STRENGTH),
                        Field.CONTROL, (double) data.getStatPoints(HamonStat.CONTROL)), data, null, 0);
    }

    private static Access progress(LivingEntity target, RaceOrder order, PowerData data, Field field, double current) {
        return new Access(target, order, Map.of(field, current), Map.of(field, current), data, null, 0);
    }

    private static Access pillarStage(LivingEntity target, RaceOrder order, PillarmanData data) {
        if (!order.values().containsKey(Field.MODE)) return progress(target, order, data, Field.STAGE, data.getEvolutionStage());
        var values = pillarTraining(data);
        return new Access(target, order, values, values, data, null, 0);
    }

    private static @Nullable Access spin(LivingEntity target, RaceOrder order, PowerData data) {
        var lesson = spinLesson(target, data);
        return lesson.isPresent() ? progress(target, order, data, Field.LESSON, lesson.getAsInt()) : null;
    }

    private static OptionalInt spinLesson(LivingEntity target, PowerData data) {
        CompoundTag nbt = data.serializeNBT(target.registryAccess());
        int lesson = nbt.getInt("Lesson");
        return nbt.contains("Lesson", Tag.TAG_INT) && lesson >= 1 && lesson <= 5
                ? OptionalInt.of(lesson) : OptionalInt.empty();
    }

    private static @Nullable Access stand(LivingEntity target, RaceOrder order) {
        StandPower power = StandSlots.power(target, order.slot());
        if (power == null || power.getPowerType() == null || !power.getPowerType().getId().equals(order.powerId())) return null;
        StandTypePersistentData data = power.getCurTypeData();
        if (data == null) return null;
        return switch (order.operation()) {
            case STAND_XP -> standProgress(target, order, power, Field.XP, data.getExp(), 0);
            case STAND_ABILITY -> power.getAbility(order.ability()) instanceof TrainableAbility trainable
                    && data.getAbilityLearningProgressPoints(order.ability()) >= 0 && trainable.getMaxTrainingPoints(power) > 0
                    ? standProgress(target, order, power, Field.TRAINING,
                            100.0 * data.getAbilityLearningProgressRatio(order.ability(), trainable.getMaxTrainingPoints(power)),
                            trainable.getMaxTrainingPoints(power)) : null;
            case STAND_RESOLVE -> power.usesResolve() && power.resolveCounter.getMaxResolveValue(power) > 0
                    ? standProgress(target, order, power, Field.RESOLVE, resolvePercent(power),
                            power.resolveCounter.getMaxResolveValue(power)) : null;
            default -> null;
        };
    }

    private static Access standProgress(LivingEntity target, RaceOrder order, StandPower power,
            Field field, double current, float span) {
        return new Access(target, order, Map.of(field, current), Map.of(field, current), null, power, span);
    }

    record Access(LivingEntity target, RaceOrder order, Map<Field, Double> current, Map<Field, Double> raw,
            @Nullable PowerData body, @Nullable StandPower stand, float span) {
        /** The same access priced against the values as another moment read them; what it writes is unchanged. */
        Access withCurrent(Map<Field, Double> priced) {
            return new Access(target, order, Map.copyOf(priced), raw, body, stand, span);
        }

        Map<Field, Double> nativeLimits(Map<Field, Double> bounded) {
            var result = new EnumMap<Field, Double>(Field.class);
            result.putAll(bounded);
            if (body instanceof HamonData) {
                int gap = JojoModConfig.getCommonConfigInstance(false).breathingHamonStatGap.get();
                if (gap >= 0) {
                    double cap = Math.min(60, Math.floor(bounded.get(Field.BREATHING)) + gap);
                    for (Field stat : new Field[] {Field.STRENGTH, Field.CONTROL}) {
                        if (bounded.get(stat) > current.get(stat)) {
                            result.put(stat, Math.max(current.get(stat), Math.min(bounded.get(stat), cap)));
                        }
                    }
                }
            }
            if (order.operation() == RaceOrder.Operation.PILLARMAN_STAGE && result.containsKey(Field.MODE)
                    && result.get(Field.STAGE) < 3) result.put(Field.MODE, 0D);
            return Map.copyOf(result);
        }

        /** Actual stored differences for later restoration, including Hamon's fractional level progress. */
        Map<Field, Double> rawAfter(Map<Field, Double> after) {
            var result = new EnumMap<Field, Double>(Field.class);
            for (var entry : after.entrySet()) {
                Field field = entry.getKey();
                double value = entry.getValue();
                if (Double.compare(value, current.get(field)) == 0) result.put(field, raw.get(field));
                else result.put(field, field == Field.STRENGTH || field == Field.CONTROL
                        ? (double) HamonData.pointsAtLevel((int) value) : value);
            }
            return Map.copyOf(result);
        }

        void apply(Map<Field, Double> values) {
            float health = target.getHealth();
            switch (order.operation()) {
                case HAMON -> {
                    HamonData hamon = (HamonData) body;
                    float energy = hamon.getEnergy();
                    float stability = hamon.getBreathStability();
                    hamon.setBreathingLevel(values.get(Field.BREATHING).floatValue());
                    hamon.setHamonStatPoints(HamonStat.STRENGTH, values.get(Field.STRENGTH).intValue(), true, true);
                    hamon.setHamonStatPoints(HamonStat.CONTROL, values.get(Field.CONTROL).intValue(), true, true);
                    hamon.setBreathStability(stability);
                    hamon.setEnergy(energy);
                    if (target instanceof ServerPlayer player) hamon.syncToPlayer(player);
                }
                case VAMPIRE -> ((VampirismData) body).setVampireFullPower(values.get(Field.FULL_POWER) != 0, target);
                case PILLARMAN_STAGE -> {
                    PillarmanData pillar = (PillarmanData) body;
                    int stage = values.get(Field.STAGE).intValue();
                    pillar.setEvolutionStage(stage, target);
                    if (stage < 3) pillar.setMode(PillarmanMode.NONE, target);
                    else if (values.containsKey(Field.MODE)) pillar.setMode(PillarmanMode.values()[values.get(Field.MODE).intValue()], target);
                }
                case PILLARMAN_MODE -> ((PillarmanData) body).setMode(PillarmanMode.values()[values.get(Field.MODE).intValue()], target);
                case SPIN -> writeSpin(values.get(Field.LESSON).intValue(), null);
                case STAND_XP -> stand.getCurTypeData().setExp(values.get(Field.XP).floatValue(), stand);
                case STAND_ABILITY -> stand.getCurTypeData().setAbilityLearningProgressPoints(order.ability(),
                        values.get(Field.TRAINING).floatValue() / 100F * span, span, stand);
                case STAND_RESOLVE -> stand.resolveCounter.setResolveValue(stand, values.get(Field.RESOLVE).floatValue() / 100F * span);
                default -> throw new IllegalStateException("Traits have no native value");
            }
            if (target.isAlive() && target.getHealth() != health) target.setHealth(Math.min(health, target.getMaxHealth()));
        }

        CompoundTag spinPractice() {
            CompoundTag result = new CompoundTag();
            CompoundTag live = body.serializeNBT(target.registryAccess());
            for (String key : PRACTICE) result.putInt(key, live.getInt(key));
            return result;
        }

        void writeSpin(int lesson, @Nullable CompoundTag returnedPractice) {
            var tag = body.serializeNBT(target.registryAccess());
            int oldLesson = tag.getInt("Lesson");
            tag.putInt("Lesson", lesson);
            for (String key : PRACTICE) {
                if (returnedPractice != null) tag.putInt(key, (int) Math.min(Integer.MAX_VALUE,
                        (long) tag.getInt(key) + returnedPractice.getInt(key)));
                else if (lesson < oldLesson) tag.putInt(key, 0);
            }
            body.deserializeNBT(target.registryAccess(), tag);
            body.syncToPlayer((ServerPlayer) target);
        }

        void restoreSpin(int lesson, CompoundTag exactPractice) {
            var tag = body.serializeNBT(target.registryAccess());
            tag.putInt("Lesson", lesson);
            for (String key : PRACTICE) tag.putInt(key, exactPractice.getInt(key));
            body.deserializeNBT(target.registryAccess(), tag);
            body.syncToPlayer((ServerPlayer) target);
        }
    }
}
