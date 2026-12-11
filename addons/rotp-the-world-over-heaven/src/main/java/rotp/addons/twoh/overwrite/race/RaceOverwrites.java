package rotp.addons.twoh.overwrite.race;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Params;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Status;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.Humanoids;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandSlots;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Server backend for an already selected living target. Both preview and release use the same planner. */
public final class RaceOverwrites {
    public enum Code { OK, UNAVAILABLE, TARGET_LOST, NEEDS_MARK, OUT_OF_REACH, WRONG_POWER, CORPSE_LIMIT,
        PVP_OFF, IMMUNE, NO_CHANGE, OWNED_RECORD, PROTECTED, NOT_ENOUGH_SOULS, QUOTE_CHANGED }

    public record Quote(Code code, long souls, int chargeTicks, boolean beneficial, Map<Field, Double> values) {}

    private record Prepared(Quote quote, @Nullable RaceNativeValues.Access access, @Nullable Query immunity,
            Optional<CompoundTag> record) {}

    private RaceOverwrites() {}

    public static Quote preview(ServerPlayer author, LivingEntity target, RaceOrder order) {
        return prepare(author, target, order, null).quote();
    }

    /** The quote as it was when the Stand's resolve gauge read {@code gauge} percent: what a confirmed price was made from. */
    static Quote previewAt(ServerPlayer author, LivingEntity target, RaceOrder order, double gauge) {
        return prepare(author, target, order, gauge).quote();
    }

    /**
     * The Stand's resolve gauge as the order reads it now, with the rate of its holder's own clock as the core runs it (the
     * server's, 1, when no individual time stands in force); null for an order of anything else.
     */
    static @Nullable ResolveDecay.Reading reading(LivingEntity target, RaceOrder order) {
        if (order.operation() != Operation.STAND_RESOLVE) return null;
        var access = RaceNativeValues.open(target, order);
        if (access == null) return null;
        float clock = IndividualTimeOverwrite.nominalRate(target);
        return new ResolveDecay.Reading(target.level().getGameTime(), access.current().get(Field.RESOLVE), access.span(),
                Float.isNaN(clock) ? 1 : clock);
    }

    public static long restorePrice(ServerPlayer author, LivingEntity target, Operation operation) {
        return RaceRecords.find(target, operation).filter(row -> row.getUUID("Author").equals(author.getUUID()))
                .map(row -> new OverwriteCost(OverwriteDefinitions.current().tuning()).restoreTruth(row.getLong("Paid")).souls())
                .orElse(0L);
    }

    /** Other targets have no self-withdrawal route. The original author uses Restore Truth. */
    public static Code restore(ServerPlayer author, LivingEntity target, Operation operation) {
        Code targetRule = validateTarget(author, target, operation);
        if (targetRule != Code.OK) return targetRule;
        var row = RaceRecords.find(target, operation);
        if (row.isEmpty() || !row.get().getUUID("Author").equals(author.getUUID())) return Code.OWNED_RECORD;
        var id = TheWorldOverHeavenAddon.id("restore_truth");
        var query = new Query(target, author, PowerClass.STAND, id, Kind.RESTORE, Intent.NEUTRAL, false, null);
        if (PowerEffectImmunity.resolve(query) != Verdict.PASS) return Code.IMMUNE;
        long price = restorePrice(author, target, operation);
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, id, target, price)).isCanceled()) return Code.PROTECTED;
        if (!RaceRecords.find(target, operation).equals(row)) return Code.TARGET_LOST;
        if (!TwohSoulEnergy.trySpend(author, price)) return Code.NOT_ENOUGH_SOULS;
        try {
            endRecord(target, operation, row.get());
        } catch (RuntimeException failure) {
            TwohSoulEnergy.add(author, price);
            throw failure;
        }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, id, target, price));
        return Code.OK;
    }

    static void endRecord(LivingEntity target, Operation operation, CompoundTag row) {
        if (!operation.trait()) {
            var delta = row.getCompound("Delta");
            var template = new EnumMap<Field, Double>(Field.class);
            for (String name : delta.getAllKeys()) {
                var field = Field.valueOf(name);
                template.put(field, field == Field.STAGE || field == Field.LESSON ? 1D : 0D);
            }
            var order = new RaceOrder(operation, ResourceLocation.parse(row.getString("Power")), 0, "", template);
            var access = RaceNativeValues.open(target, order);
            if (access != null) {
                var restored = new EnumMap<Field, Double>(Field.class);
                for (var field : access.raw().keySet()) {
                    restored.put(field, restoreValue(field, access.raw().get(field), delta.getDouble(field.name())));
                }
                if (operation == Operation.PILLARMAN_MODE && row.contains("AppliedMode")) {
                    int live = access.raw().get(Field.MODE).intValue();
                    restored.put(Field.MODE, (double) (live == row.getInt("AppliedMode") ? row.getInt("OriginalMode") : live));
                }
                if (operation == Operation.SPIN && row.contains("Practice")) {
                    int lesson = restored.get(Field.LESSON).intValue();
                    // Lessons have distinct goals. An undo must not award a golden hit lesson by arithmetic alone.
                    if (delta.getDouble(Field.LESSON.name()) < 0) {
                        lesson = Math.max(row.getInt("OriginalLesson"), access.raw().get(Field.LESSON).intValue());
                    }
                    access.writeSpin(lesson, row.getCompound("Practice"));
                } else {
                    access.apply(restored);
                    int originalMode = row.getInt("OriginalMode");
                    if (operation == Operation.PILLARMAN_STAGE && access.body() instanceof PillarmanData pillar
                            && pillar.getEvolutionStage() >= 3 && pillar.getMode() == PillarmanMode.NONE
                            && originalMode > 0 && originalMode < PillarmanMode.values().length) {
                        pillar.setMode(PillarmanMode.values()[originalMode], target);
                    }
                }
            }
        }
        RaceRecords.remove(target, operation);
    }

    /** Call at release, after the common charge scheduler has finished. Holds no quote state across ticks. */
    public static Code release(ServerPlayer author, LivingEntity target, RaceOrder order) {
        return release(author, target, order, null);
    }

    public static Code release(ServerPlayer author, LivingEntity target, RaceOrder order, @Nullable Quote atArm) {
        return release(author, target, order, atArm, null);
    }

    /** {@code gauge}: the percent the Stand's resolve gauge read when {@code atArm} was made, when only decay has moved it since. */
    static Code release(ServerPlayer author, LivingEntity target, RaceOrder order, @Nullable Quote atArm,
            @Nullable Double gauge) {
        Prepared prepared = prepare(author, target, order, gauge);
        if (prepared.quote().code() != Code.OK) return prepared.quote().code();
        if (atArm != null && !prepared.quote().equals(atArm)) return Code.QUOTE_CHANGED;
        long quoted = prepared.quote().souls();
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, order.operation().id(), target, quoted)).isCanceled()) {
            return Code.PROTECTED;
        }
        prepared = prepare(author, target, order, gauge);
        if (prepared.quote().code() != Code.OK) return prepared.quote().code();
        if (prepared.quote().souls() != quoted || atArm != null && !prepared.quote().equals(atArm)) return Code.QUOTE_CHANGED;
        if (PowerEffectImmunity.resolve(prepared.immunity()) != Verdict.PASS) return Code.IMMUNE;
        if (!TwohSoulEnergy.trySpend(author, quoted)) return Code.NOT_ENOUGH_SOULS;
        var access = prepared.access();
        var values = access.rawAfter(prepared.quote().values());
        var operation = order.operation();
        CompoundTag practiceBefore = operation == Operation.SPIN ? access.spinPractice() : null;
        var pillarMode = access.body() instanceof PillarmanData pillar ? pillar.getMode() : null;
        try {
            if (!operation.trait()) access.apply(values);
            if (!operation.stand()) {
                var record = makeRecord(prepared, order, values, practiceBefore, pillarMode, quoted);
                RaceRecords.put(target, operation, author.getUUID(), record);
            }
            if (operation == Operation.SUNLIGHT) {
                target.removeEffect(rotp.core.init.ModStatusEffects.VAMPIRE_SUN_BURN);
                RaceTraits.refreshSunlight(target);
            }
        } catch (RuntimeException failure) {
            TwohSoulEnergy.add(author, quoted);
            try {
                if (operation == Operation.SPIN) access.restoreSpin(access.raw().get(Field.LESSON).intValue(), practiceBefore);
                else if (!operation.trait()) access.apply(access.raw());
                if (pillarMode != null) ((PillarmanData) access.body()).setMode(pillarMode, target);
                if (!operation.stand()) {
                    if (prepared.record().isPresent()) RaceRecords.put(target, operation, author.getUUID(), prepared.record().get());
                    else RaceRecords.remove(target, operation);
                }
            } catch (RuntimeException rollbackFailure) {
                failure.addSuppressed(rollbackFailure);
            }
            throw failure;
        }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, order.operation().id(), target, quoted));
        return Code.OK;
    }

    private static Prepared prepare(ServerPlayer author, LivingEntity target, RaceOrder order, @Nullable Double gauge) {
        var operation = order.operation();
        Code targetRule = validateTarget(author, target, operation);
        if (targetRule != Code.OK) return reject(targetRule);
        var opened = RaceNativeValues.open(target, order);
        if (opened == null || operation.trait() && !RaceTraits.susceptible(target, operation)) return reject(Code.WRONG_POWER);
        var access = gauge != null && operation == Operation.STAND_RESOLVE
                ? opened.withCurrent(Map.of(Field.RESOLVE, gauge)) : opened;
        var record = RaceRecords.find(target, operation);
        if (operation.trait() && record.isPresent()) return reject(Code.NO_CHANGE);

        boolean selfOrFollower = target == author || owns(author, target);
        String branch = selfOrFollower ? "self_or_follower" : "marked_other";
        if (operation.trait() && !TwohCorpseLimits.limitsFor(author, operation.id()).enabled("race_stage_one")) return reject(Code.UNAVAILABLE);
        if (operation.trait() && TwohCorpseLimits.check(author, operation.id(), new Params(1, branch, 1)).status() == Status.DENY) {
            return reject(Code.CORPSE_LIMIT);
        }
        var bounded = new EnumMap<Field, Double>(Field.class);
        for (var entry : order.values().entrySet()) {
            Field field = entry.getKey();
            if (!TwohCorpseLimits.limitsFor(author, field.limit()).enabled("race_stage_one")) return reject(Code.UNAVAILABLE);
            double before = access.current().get(field);
            double requested = entry.getValue();
            if (field == Field.MODE && operation == Operation.PILLARMAN_STAGE && order.values().get(Field.STAGE) < 3) {
                requested = 0;
            }
            if ((field == Field.XP || field == Field.RESOLVE) && requested < before) return reject(Code.NO_CHANGE);
            String variant = field == Field.FULL_POWER && requested > before ? "full" : branch;
            if (field == Field.MODE && requested != before) variant = requested > 0 ? "mode" : branch;
            // Validate the target gate separately because strength gates may also select a variant.
            if (TwohCorpseLimits.check(author, field.limit(), new Params(before, branch, 1)).status() == Status.DENY) {
                return reject(Code.CORPSE_LIMIT);
            }
            var outcome = TwohCorpseLimits.check(author, field.limit(), new Params(requested, variant, 1));
            if (outcome.status() == Status.DENY) return reject(Code.CORPSE_LIMIT);
            bounded.put(field, requested > before ? Math.max(before, outcome.params().magnitude()) : requested);
        }
        var after = access.nativeLimits(bounded);
        double base = RacePricing.base(operation, access.current(), after);
        if (base == 0) return reject(Code.NO_CHANGE);
        boolean beneficial = after.entrySet().stream().allMatch(entry -> entry.getValue() >= access.current().get(entry.getKey()));
        if (operation == Operation.PILLARMAN_MODE && access.current().get(Field.MODE) != 0) beneficial = false;
        if (!beneficial && target instanceof ServerPlayer player && target != author
                && (!TwohConfig.overwriteHostileOnPlayers() || !author.server.isPvpAllowed() || !author.canHarmPlayer(player))) {
            return reject(Code.PVP_OFF);
        }
        var query = new Query(target, author, PowerClass.STAND, operation.id(), operation.trait() ? Kind.STATE : Kind.POWER,
                beneficial ? Intent.BENEFICIAL : Intent.HARMFUL, false, null);
        if (PowerEffectImmunity.test(query) != Verdict.PASS) return reject(Code.IMMUNE);
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        var kind = OverwriteCost.livingKind(BossLikeEntities.is(target), StandSlots.holdsAnyStand(target),
                target instanceof ServerPlayer, target instanceof Npc || Humanoids.is(target.getType(), author.serverLevel()),
                target instanceof Enemy);
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
        long cost = RacePricing.quote(costs, base, kind, target.getMaxHealth(), selfOrFollower || beneficial, multiplier);
        return new Prepared(new Quote(Code.OK, cost, costs.requiredTicks(cost), beneficial, after), access, query, record);
    }

    private static Code validateTarget(ServerPlayer author, LivingEntity target, Operation op) {
        return validateTarget(author, target, op.id(), op.stand());
    }

    static Code validateTarget(ServerPlayer author, LivingEntity target, ResourceLocation operation, boolean stand) {
        if (!author.server.isSameThread() || !TwohConfig.enabled() || !TheWorldOverHeavenAddon.isTwoh(author)
                || TwohConfig.value(TwohConfig.DISABLED_OPERATIONS).contains(operation.toString())
                || TwohConfig.value(TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS).contains(author.level().dimension().location().toString())) {
            return Code.UNAVAILABLE;
        }
        if (!author.isAlive() || !target.isAlive() || author.level() != target.level() || target instanceof StandEntity
                || target.isSpectator() || BossLikeEntities.is(target)
                || target instanceof ServerPlayer player && player != author
                        && author.server.getPlayerList().getPlayer(player.getUUID()) != player) return Code.TARGET_LOST;
        if (target instanceof ServerPlayer && TwohConfig.disabledOperationsOnPlayers().contains(operation.toString())) {
            return Code.UNAVAILABLE;
        }
        if (target != author && !OverwriteMarks.hasMark(author, target)) return Code.NEEDS_MARK;
        double maxDistance = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
        if (maxDistance > 0 && author.distanceToSqr(target) > maxDistance * maxDistance) return Code.OUT_OF_REACH;
        if (!stand && target instanceof Mob) {
            var owner = CreatureBonds.ownerOf(target);
            if (owner != null && !owner.equals(author.getUUID())) return Code.TARGET_LOST;
        }
        return Code.OK;
    }

    static boolean owns(ServerPlayer author, LivingEntity target) {
        return target instanceof OwnableEntity owned && author.getUUID().equals(owned.getOwnerUUID())
                || CreatureBonds.isBondedTo(target, author.getUUID());
    }

    private static Prepared reject(Code code) {
        return new Prepared(new Quote(code, 0, 0, false, Map.of()), null, null, Optional.empty());
    }

    private static CompoundTag makeRecord(Prepared prepared, RaceOrder order, Map<Field, Double> rawAfter,
            @Nullable CompoundTag practiceBefore, @Nullable PillarmanMode pillarMode, long paid) {
        var existing = prepared.record().map(CompoundTag::copy).orElseGet(CompoundTag::new);
        var delta = existing.getCompound("Delta");
        var raw = prepared.access().raw();
        for (var entry : rawAfter.entrySet()) {
            String field = entry.getKey().name();
            delta.putDouble(field, delta.getDouble(field) + entry.getValue() - raw.get(entry.getKey()));
        }
        if (order.powerId() != null) existing.putString("Power", order.powerId().toString());
        existing.put("Delta", delta);
        existing.putLong("Paid", OverwriteCost.sumAssignmentSouls(existing.getLong("Paid"), paid));
        if (practiceBefore != null && rawAfter.get(Field.LESSON) < raw.get(Field.LESSON)) {
            var removed = existing.getCompound("Practice");
            for (String key : practiceBefore.getAllKeys()) {
                removed.putInt(key, (int) Math.min(Integer.MAX_VALUE, (long) removed.getInt(key) + practiceBefore.getInt(key)));
            }
            existing.put("Practice", removed);
        }
        if (practiceBefore != null && !existing.contains("OriginalLesson")) existing.putInt("OriginalLesson", raw.get(Field.LESSON).intValue());
        if (pillarMode != null && !existing.contains("OriginalMode")) existing.putInt("OriginalMode", pillarMode.ordinal());
        if (rawAfter.containsKey(Field.MODE)) existing.putInt("AppliedMode", rawAfter.get(Field.MODE).intValue());
        return existing;
    }

    static double restoreValue(Field field, double live, double delta) {
        return switch (field) {
            case STRENGTH, CONTROL -> Math.clamp(live - delta, 0, HamonData.MAX_HAMON_POINTS);
            case BREATHING -> Math.clamp(live - delta, 0, 100);
            case LESSON -> Math.clamp(live - delta, 1, 5);
            case FULL_POWER -> Math.clamp(live - delta, 0, 1);
            case STAGE -> Math.clamp(live - delta, 1, 4);
            case MODE -> Math.clamp(live - delta, 0, 3);
            default -> throw new IllegalArgumentException("Event-only stand training");
        };
    }
}
