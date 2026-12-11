package rotp.addons.twoh.overwrite.race;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.pillarman.PillarmanMode;

public final class RaceJobs {
    private static final ResourceLocation RESTORE_ID = TheWorldOverHeavenAddon.id("restore_truth");
    private RaceJobs() {}

    public sealed interface Edit permits Train, Swap, Suppress, RestoreTraining, RestoreRace, RestoreWeakness {}
    public record Train(RaceOrder order) implements Edit {}
    public record Swap(RaceChange.Order order) implements Edit {}
    public record Suppress(RaceWeaknesses.Order order) implements Edit {}
    public record RestoreTraining(Operation operation) implements Edit {}
    public record RestoreRace() implements Edit {}
    public record RestoreWeakness(ResourceLocation weakness) implements Edit {}

    public record Quote(Code code, long souls, int ticks, boolean archived, boolean beneficial,
                        Map<Field, Double> values, @Nullable Object stamp) {
        public static Quote rejected(Code code) { return new Quote(code, 0, 0, false, false, Map.of(), null); }
    }
    public record Archive(ResourceLocation power, Map<Field, Double> values) {}
    public record TargetData(ResourceLocation current, List<ResourceLocation> destinations, List<Archive> archives,
                             List<RaceWeaknesses.Entry> weaknesses, List<Edit> restores,
                             Map<Field, Double> currentTraining, List<StandTraining> standSlots) {
        public TargetData {
            currentTraining = Map.copyOf(currentTraining);
            standSlots = List.copyOf(standSlots);
        }
    }

    public record StandTraining(int slot, ResourceLocation power, int xp, @Nullable ResolveTraining resolve,
                                List<AbilityTraining> abilities) {
        public StandTraining { abilities = List.copyOf(abilities); }
    }

    public record ResolveTraining(int level, double gaugePercent) {}

    public record AbilityTraining(String ability, String trainingKey, Component name, double percent, boolean writable) {}

    public static Edit canonical(Edit edit) {
        if (edit instanceof Train train) {
            return switch (train.order().operation()) {
                case SUNLIGHT -> new Suppress(new RaceWeaknesses.Order(RaceWeaknesses.SUNLIGHT, RaceWeaknesses.FULL));
                case HAMON_HALF -> new Suppress(new RaceWeaknesses.Order(RaceWeaknesses.HAMON, RaceWeaknesses.HALF));
                default -> edit;
            };
        }
        return edit;
    }

    public static Quote preview(ServerPlayer author, LivingEntity target, Edit edit) {
        return switch (edit) {
            case Train action -> {
                var quote = RaceOverwrites.preview(author, target, action.order());
                yield new Quote(quote.code(), quote.souls(), quote.chargeTicks(), false, quote.beneficial(), quote.values(), quote);
            }
            case Swap action -> {
                var quote = RaceChange.preview(author, target, action.order());
                yield new Quote(quote.code(), quote.souls(), quote.chargeTicks(), quote.archived(), false, Map.of(), quote);
            }
            case Suppress action -> {
                var quote = RaceWeaknesses.preview(author, target, action.order());
                yield new Quote(quote.code(), quote.souls(), quote.chargeTicks(), false, true, Map.of(), quote);
            }
            case RestoreTraining action -> {
                var row = RaceRecords.find(target, action.operation())
                        .filter(record -> author.getUUID().equals(record.getUUID("Author")));
                yield restoreQuote(author, target, RaceOverwrites.restorePrice(author, target, action.operation()),
                        row.orElse(null));
            }
            case RestoreRace ignored -> {
                var store = RaceArchives.get(author.server);
                var ticket = store.planAuthorRestore(target.getUUID(), author.getUUID(), RaceChange.current(target));
                yield restoreQuote(author, target, RaceChange.restorePrice(author, target), ticket.orElse(null));
            }
            case RestoreWeakness action -> {
                var row = WeaknessWrites.get(author.server).find(target.getUUID(), action.weakness())
                        .filter(record -> author.getUUID().equals(record.author())
                                && record.applied().equals(EntityWeaknesses.recorded(target).get(action.weakness())));
                yield restoreQuote(author, target, RaceWeaknesses.restorePrice(author, target, action.weakness()),
                        row.orElse(null));
            }
        };
    }

    private static Quote restoreQuote(ServerPlayer author, LivingEntity target, long price, @Nullable Object stamp) {
        Code access = RaceOverwrites.validateTarget(author, target, RESTORE_ID, false);
        if (access != Code.OK) return Quote.rejected(access);
        if (stamp == null) return Quote.rejected(Code.OWNED_RECORD);
        int ticks = new OverwriteCost(OverwriteDefinitions.current().tuning()).requiredTicks(price);
        return new Quote(Code.OK, price, ticks, false, false, Map.of(), stamp);
    }

    /** The Stand's resolve gauge a quote of this edit was made at, for the one edit that prices against it; else null. */
    public static @Nullable ResolveDecay.Reading reading(LivingEntity target, Edit edit) {
        return edit instanceof Train action ? RaceOverwrites.reading(target, action.order()) : null;
    }

    /**
     * Whether the quote the player confirmed still stands: the same quote now, or for a Stand's resolve the same quote
     * once the gauge is read as it was, when decay alone has moved it since, within the time of the charge of
     * {@code chargeTicks} and its grace. Else the reason it does not.
     */
    public static Code holds(ServerPlayer author, LivingEntity target, Edit edit, Quote armed,
            @Nullable ResolveDecay.Reading confirmed, int chargeTicks) {
        Quote current = preview(author, target, edit);
        if (current.code() != Code.OK) return current.code();
        return current.equals(armed) || gaugeAtConfirmation(author, target, edit, armed, confirmed, chargeTicks) != null
                ? Code.OK : Code.QUOTE_CHANGED;
    }

    /** The percent the gauge read when the confirmed quote was made, when decay alone separates it from now; else null. */
    private static @Nullable Double gaugeAtConfirmation(ServerPlayer author, LivingEntity target, Edit edit, Quote armed,
            @Nullable ResolveDecay.Reading confirmed, int chargeTicks) {
        if (confirmed == null || !(edit instanceof Train action) || !(armed.stamp() instanceof RaceOverwrites.Quote atArm)) {
            return null;
        }
        var now = RaceOverwrites.reading(target, action.order());
        if (now == null || !ResolveDecay.decayedOnly(confirmed, now, chargeTicks)) return null;
        return RaceOverwrites.previewAt(author, target, action.order(), confirmed.percent()).equals(atArm)
                ? confirmed.percent() : null;
    }

    public static Code release(ServerPlayer author, LivingEntity target, Edit edit, Quote armed) {
        return release(author, target, edit, armed, null, 0);
    }

    /**
     * {@code confirmed} is {@link #reading} when the quote was armed: it lets the price stand over a gauge that decayed
     * within the time of the charge ({@code chargeTicks}) and its grace.
     */
    public static Code release(ServerPlayer author, LivingEntity target, Edit edit, Quote armed,
            @Nullable ResolveDecay.Reading confirmed, int chargeTicks) {
        Quote current = preview(author, target, edit);
        if (current.code() != Code.OK) return current.code();
        Double gauge = null;
        if (!current.equals(armed)) {
            gauge = gaugeAtConfirmation(author, target, edit, armed, confirmed, chargeTicks);
            if (gauge == null) return Code.QUOTE_CHANGED;
        }
        return switch (edit) {
            case Train action -> RaceOverwrites.release(author, target, action.order(), (RaceOverwrites.Quote) armed.stamp(), gauge);
            case Swap action -> RaceChange.release(author, target, action.order(), (RaceChange.Quote) armed.stamp());
            case Suppress action -> RaceWeaknesses.release(author, target, action.order(), (RaceWeaknesses.Quote) armed.stamp());
            case RestoreTraining action -> RaceOverwrites.restore(author, target, action.operation());
            case RestoreRace ignored -> RaceChange.restore(author, target);
            case RestoreWeakness action -> RaceWeaknesses.restore(author, target, action.weakness());
        };
    }

    public static TargetData view(ServerPlayer author, LivingEntity target) {
        var archive = RaceArchives.get(author.server).view(target.getUUID());
        var rests = new ArrayList<Edit>();
        for (Operation op : Operation.values()) {
            if (RaceOverwrites.restorePrice(author, target, op) > 0) rests.add(new RestoreTraining(op));
        }
        if (RaceChange.restorePrice(author, target) > 0) rests.add(new RestoreRace());
        WeaknessWrites.get(author.server).forTarget(target.getUUID()).entrySet().stream()
                .filter(row -> row.getValue().author().equals(author.getUUID()))
                .map(Map.Entry::getKey).sorted().map(RestoreWeakness::new).forEach(rests::add);
        List<Archive> slots = author == target ? archive.archived().entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).map(row -> summarize(row.getValue())).toList() : List.of();
        return new TargetData(Objects.requireNonNullElse(RaceChange.current(target), RaceChange.HUMAN),
                RaceChange.installedRaces(target instanceof ServerPlayer), slots, RaceWeaknesses.listFor(target),
                List.copyOf(rests), RaceNativeValues.currentTraining(target), RaceNativeValues.standTraining(target));
    }

    private static Archive summarize(RaceArchives.Slot slot) {
        var tag = slot.data();
        var values = switch (slot.power().toString()) {
            case "jojo_ripples:hamon" -> Map.of(
                    Field.STRENGTH, (double) HamonData.levelFromPoints(tag.getInt("StrengthPoints")),
                    Field.CONTROL, (double) HamonData.levelFromPoints(tag.getInt("ControlPoints")),
                    Field.BREATHING, tag.getDouble("BreathingLevel"));
            case "jojo_ripples:vampirism" -> Map.of(Field.FULL_POWER, tag.getBoolean("VampireFullPower") ? 1D : 0D);
            case "jojo_ripples:pillarman" -> Map.of(Field.STAGE, (double) Math.max(1, tag.getInt("PillarmanStage")),
                    Field.MODE, (double) mode(tag.getString("PillarmanMode")).ordinal());
            case "rotp_spin:spin" -> Map.of(Field.LESSON, (double) Math.max(1, tag.getInt("Lesson")));
            default -> Map.<Field, Double>of();
        };
        return new Archive(slot.power(), values);
    }

    private static PillarmanMode mode(String saved) {
        for (var mode : PillarmanMode.values()) if (mode.name().equals(saved.toUpperCase(Locale.ROOT))) return mode;
        return PillarmanMode.NONE;
    }
}
