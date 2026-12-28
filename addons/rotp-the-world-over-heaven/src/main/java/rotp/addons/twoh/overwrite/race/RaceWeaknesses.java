package rotp.addons.twoh.overwrite.race;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.overwrite.HostileWrites;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Params;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Status;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.entity.EntityWeaknesses.Definition;
import rotp.core.api.entity.EntityWeaknesses.Grade;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.powersystem.PowerClass;

/** C13 only owns the grade. The overwrite service owns authorization, prices and Restore Truth. */
public final class RaceWeaknesses {
    public static final ResourceLocation ID = TheWorldOverHeavenAddon.id("race_trait/weakness");
    static final ResourceLocation HAMON = ResourceLocation.parse("jojo_ripples:hamon");
    static final ResourceLocation SUNLIGHT = ResourceLocation.parse("jojo_ripples:sunlight");
    static final ResourceLocation HALF = ResourceLocation.parse("jojo_ripples:half");
    static final ResourceLocation FULL = ResourceLocation.parse("jojo_ripples:full");
    private static final ResourceLocation RESTORE = TheWorldOverHeavenAddon.id("restore_truth");
    private static final Set<UUID> CHANGING = new HashSet<>();
    private static final Set<ResourceLocation> SPECIAL_LIMITS = Set.of(HAMON,
            ResourceLocation.parse("rotp_ul:high_altitude_freeze"), ResourceLocation.parse("rotp_ul:environmental_power_loss"),
            ResourceLocation.parse("rotp_ul:stone_form_pickaxe"));

    public record Entry(ResourceLocation id, Component name, List<Grade> grades, @Nullable ResourceLocation current) {}
    /** @param permanent written in his own Dark Dimension it lasts, for the full price */
    public record Order(ResourceLocation weakness, ResourceLocation grade, boolean permanent) {
        public Order(ResourceLocation weakness, ResourceLocation grade) {
            this(weakness, grade, false);
        }
    }

    /** @param arena the Dark Dimension it is to end with; empty if it lasts */
    public record Quote(Code code, long souls, @Nullable ResourceLocation prior, @Nullable UUID previousWriter,
            Optional<UUID> arena) {}
    private record Plan(Quote quote, @Nullable Query immunity) {}

    private RaceWeaknesses() {}

    public static List<Entry> listFor(LivingEntity target) {
        return EntityWeaknesses.applicable(target).stream().map(definition -> new Entry(definition.id(), definition.name(),
                definition.grades(), EntityWeaknesses.activeGrade(target, definition.id()))).toList();
    }

    public static Quote preview(ServerPlayer author, LivingEntity target, Order order) { return prepare(author, target, order).quote(); }

    public static Code release(ServerPlayer author, LivingEntity target, Order order, Quote atArm) {
        var plan = prepare(author, target, order);
        if (plan.quote().code() != Code.OK) return plan.quote().code();
        if (!plan.quote().equals(atArm)) return Code.QUOTE_CHANGED;
        long price = plan.quote().souls();
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, ID, target, price)).isCanceled()) return Code.PROTECTED;
        plan = prepare(author, target, order);
        if (plan.quote().code() != Code.OK) return plan.quote().code();
        if (!plan.quote().equals(atArm)) return Code.QUOTE_CHANGED;
        if (PowerEffectImmunity.resolve(plan.immunity()) != Verdict.PASS) return Code.IMMUNE;
        if (!CHANGING.add(target.getUUID())) return Code.TARGET_LOST;
        try {
            if (!TwohSoulEnergy.trySpend(author, price)) return Code.NOT_ENOUGH_SOULS;
            var writes = WeaknessWrites.get(author.server);
            var before = plan.quote().prior();
            var previous = writes.find(target.getUUID(), order.weakness()).filter(row -> Objects.equals(row.applied(), before));
            try {
                if (!EntityWeaknesses.setSuppression(target, order.weakness(), order.grade())) {
                    TwohSoulEnergy.add(author, price);
                    return Code.WRONG_POWER;
                }
                var over = ArenaBound.over(previous, WeaknessWrites.Row::arena, plan.quote().arena());
                var base = over.former().isPresent() ? over.former().get().previous() : before;
                long total = OverwriteCost.sumAssignmentSouls(over.added().map(WeaknessWrites.Row::paid).orElse(0L), price);
                writes.put(target.getUUID(), order.weakness(), new WeaknessWrites.Row(UUID.randomUUID(), author.getUUID(), base, order.grade(), total,
                        author.server.overworld().getGameTime(), over.bound()));
            } catch (RuntimeException failure) {
                TwohSoulEnergy.add(author, price);
                if (order.grade().equals(EntityWeaknesses.recorded(target).get(order.weakness()))) {
                    try { writeGrade(target, order.weakness(), before); }
                    catch (RuntimeException rollback) { failure.addSuppressed(rollback); }
                }
                throw failure;
            }
        } finally { CHANGING.remove(target.getUUID()); }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, ID, target, price));
        return Code.OK;
    }

    private static Plan prepare(ServerPlayer author, LivingEntity target, Order order) {
        Code access = RaceOverwrites.validateTarget(author, target, ID, false);
        if (access != Code.OK) return reject(access);
        if (HostileWrites.hasWholeCorpse(author, target)) return reject(Code.PROTECTED);
        if (CHANGING.contains(target.getUUID())) return reject(Code.TARGET_LOST);
        var definition = EntityWeaknesses.definition(order.weakness());
        if (definition == null || !definition.hasGrade(order.grade()) || !definition.applies().test(target)) return reject(Code.WRONG_POWER);
        var before = EntityWeaknesses.recorded(target).get(order.weakness());
        if (gradeIndex(definition, order.grade()) <= gradeIndex(definition, before)) return reject(Code.NO_CHANGE);
        if (!TwohCorpseLimits.limitsFor(author, ID).enabled("race_stage_two")) return reject(Code.UNAVAILABLE);
        if (target != author && !RaceOverwrites.owns(author, target)
                && TwohCorpseLimits.check(author, ID, new Params(1, "marked_other", 1)).status() == Status.DENY) return reject(Code.CORPSE_LIMIT);
        if (SPECIAL_LIMITS.contains(order.weakness())) {
            var id = limitId(order.weakness());
            if (!TwohCorpseLimits.limitsFor(author, id).enabled("race_stage_two")) return reject(Code.UNAVAILABLE);
            if (TwohCorpseLimits.check(author, id, new Params(1, order.grade().toString(), 1)).status() == Status.DENY) {
                return reject(Code.CORPSE_LIMIT);
            }
        }
        var query = new Query(target, author, PowerClass.STAND, ID, Kind.STATE, Intent.BENEFICIAL, false, null);
        if (PowerEffectImmunity.test(query) != Verdict.PASS) return reject(Code.IMMUNE);
        var realm = RealmPricing.written(author, RealmPrice.BOUND, target, null, order.permanent());
        long price = realm.of(RacePricing.quote(author, target, base(order, before), true));
        var currentWrite = WeaknessWrites.get(author.server).find(target.getUUID(), order.weakness());
        return new Plan(new Quote(Code.OK, price, before,
                currentWrite.map(WeaknessWrites.Row::id).orElse(null), realm.binding()), query);
    }

    static ResourceLocation limitId(ResourceLocation weakness) {
        return ID.withSuffix("/" + weakness.getNamespace() + "/" + weakness.getPath());
    }

    private static int gradeIndex(Definition definition, @Nullable ResourceLocation grade) {
        for (int i = 0; i < definition.grades().size(); i++) if (definition.grades().get(i).id().equals(grade)) return i;
        return -1;
    }

    private static double base(Order order, @Nullable ResourceLocation prior) {
        if (!HAMON.equals(order.weakness())) return 250;
        if (!FULL.equals(order.grade())) return 320;
        return HALF.equals(prior) ? 330 : 650;
    }

    private static Plan reject(Code code) { return new Plan(new Quote(code, 0, null, null, Optional.empty()), null); }

    public static Code restore(ServerPlayer author, LivingEntity target, ResourceLocation weakness) {
        var restore = TheWorldOverHeavenAddon.id("restore_truth");
        Code access = RaceOverwrites.validateTarget(author, target, restore, false);
        if (access != Code.OK) return access;
        var writes = WeaknessWrites.get(author.server);
        var row = writes.find(target.getUUID(), weakness);
        if (row.isEmpty() || !row.get().author().equals(author.getUUID())) return Code.OWNED_RECORD;
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(author, restore, target, 0)).isCanceled()) return Code.PROTECTED;
        var query = new Query(target, author, PowerClass.STAND, restore, Kind.RESTORE, Intent.NEUTRAL, false, null);
        if (PowerEffectImmunity.resolve(query) != Verdict.PASS) return Code.IMMUNE;
        if (!writes.find(target.getUUID(), weakness).equals(row) || !currentMatches(target, weakness, row.get())) return Code.QUOTE_CHANGED;
        if (!restoreOne(writes, target, weakness, row.get())) return Code.WRONG_POWER;
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(author, restore, target, 0));
        return Code.OK;
    }

    private static boolean currentMatches(LivingEntity target, ResourceLocation weakness, WeaknessWrites.Row row) {
        return row.applied().equals(EntityWeaknesses.recorded(target).get(weakness));
    }

    private static boolean restoreOne(WeaknessWrites writes, LivingEntity target, ResourceLocation weakness, WeaknessWrites.Row row) {
        if (!currentMatches(target, weakness, row) || !CHANGING.add(target.getUUID())) return false;
        try {
            if (!writeGrade(target, weakness, row.previous())) return false;
            covered(row).ifPresentOrElse(lasting -> writes.put(target.getUUID(), weakness, lasting),
                    () -> writes.remove(target.getUUID(), weakness));
            return true;
        } finally { CHANGING.remove(target.getUUID()); }
    }

    private static Optional<WeaknessWrites.Row> covered(WeaknessWrites.Row row) {
        return row.arena().flatMap(ArenaBound::covered);
    }

    private static boolean writeGrade(LivingEntity target, ResourceLocation weakness, @Nullable ResourceLocation grade) {
        return grade == null ? EntityWeaknesses.clearSuppression(target, weakness) : EntityWeaknesses.setSuppression(target, weakness, grade);
    }

    /** An operator's undo. Where something else has set the grade since, only the record is left to end. */
    static boolean revoke(LivingEntity target, ResourceLocation weakness, WeaknessWrites.Row row) {
        var writes = WeaknessWrites.get(((ServerLevel) target.level()).getServer());
        if (currentMatches(target, weakness, row)) return restoreOne(writes, target, weakness, row);
        writes.remove(target.getUUID(), weakness);
        return true;
    }

    static void restoreSystem(LivingEntity target, ServerLevel level, Predicate<UUID> ofWriter) {
        var writes = WeaknessWrites.get(level.getServer());
        writes.forTarget(target.getUUID()).forEach((weakness, row) -> {
            if (ofWriter.test(row.author()) && restoreOne(writes, target, weakness, row)) {
                covered(row).filter(lasting -> ofWriter.test(lasting.author()))
                        .ifPresent(lasting -> restoreOne(writes, target, weakness, lasting));
            }
        });
    }

    /** Gives back the weaknesses that were taken away until this arena closes. */
    static void endRealm(LivingEntity target, UUID session) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var writes = WeaknessWrites.existing(level.getServer());
        if (writes == null) return;
        writes.forTarget(target.getUUID()).forEach((weakness, row) -> {
            if (row.arena().filter(arena -> arena.session().equals(session)).isPresent()) revoke(target, weakness, row);
        });
    }

    /** Whether a weakness of this being is overwritten. */
    public static boolean knows(MinecraftServer server, UUID being) {
        return !WeaknessWrites.get(server).forTarget(being).isEmpty();
    }

    /** Ends the rows of a being that will not come back. */
    public static void forget(MinecraftServer server, UUID being) {
        WeaknessWrites.get(server).drop(being);
    }

    /** For a being that was just read from the disk: it and its rows can be from different moments if the server died. */
    static void settle(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var writes = WeaknessWrites.existing(level.getServer());
        if (writes != null) writes.settle(target.getUUID(), EntityWeaknesses.recorded(target));
    }

    static void registerForHistory() { WeaknessWrites.registerForHistory(); }
}
