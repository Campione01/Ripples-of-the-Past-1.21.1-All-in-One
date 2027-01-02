package rotp.addons.twoh.client.overwrite.race;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The race and training overwrites (ADDENDUM-57) as the Truth Page reads them: the server's details of one target
 * (rotp_twoh:overwrite_race_details, race-details-4), its quotes and charge (overwrite_race_status), and the edits the
 * page sends (overwrite_race_request). Only the hooks adapter reads the payload records; everything here is this
 * client's own shape, named as the server's race payload names its fields.
 */
public final class RaceModel {
    private RaceModel() {}

    // the core's and add-ons' power types the page names (RaceChange's own constants)
    public static final ResourceLocation HUMAN = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "human");
    public static final ResourceLocation HAMON = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "hamon");
    public static final ResourceLocation VAMPIRE = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "vampirism");
    public static final ResourceLocation PILLAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "pillarman");
    public static final ResourceLocation ULTIMATE = ResourceLocation.fromNamespaceAndPath("rotp_ul", "ultimate_lifeform");

    /** RaceOrder.Field: a value an overwrite writes, with the bounds the server accepts. */
    public enum Field {
        BREATHING(0, 100), STRENGTH(0, 60), CONTROL(0, 60), LESSON(1, 5), FULL_POWER(0, 1), STAGE(1, 4), MODE(0, 3),
        XP(0, Integer.MAX_VALUE), TRAINING(0, 100), RESOLVE(0, 100);

        public final int min;
        public final int max;

        Field(int min, int max) {
            this.min = min;
            this.max = max;
        }

        public String key() {
            return "gui.rotp_twoh.race.field." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** RaceOrder.Operation: its id under rotp_twoh and the fields an order of it carries. */
    public enum Operation {
        HAMON("race_training/hamon", Field.BREATHING, Field.STRENGTH, Field.CONTROL),
        SPIN("race_training/spin_lesson", Field.LESSON),
        VAMPIRE("race_training/vampire_full_power", Field.FULL_POWER),
        PILLARMAN_STAGE("race_training/pillarman_stage", Field.STAGE),
        PILLARMAN_MODE("race_training/pillarman_mode", Field.MODE),
        SUNLIGHT("race_trait/sunlight"), HAMON_HALF("race_trait/hamon"),
        STAND_XP("stand_training/xp", Field.XP), STAND_ABILITY("stand_training/ability", Field.TRAINING),
        STAND_RESOLVE("stand_training/resolve", Field.RESOLVE);

        public final String path;
        public final Set<Field> fields;

        Operation(String path, Field... fields) {
            this.path = path;
            this.fields = fields.length == 0 ? Set.of() : Set.copyOf(List.of(fields));
        }

        public ResourceLocation id() {
            return ResourceLocation.fromNamespaceAndPath("rotp_twoh", path);
        }

        public boolean stand() {
            return this == STAND_XP || this == STAND_ABILITY || this == STAND_RESOLVE;
        }
    }

    /** overwrite_race_request's action. */
    public enum Action {
        VIEW, PREVIEW, ARM, DISARM, DISCARD
    }

    /** overwrite_race_status's phase. */
    public enum Phase {
        QUOTE, ARMED, DISARMED, START, UPDATE, END, CANCELLED, INTERRUPTED
    }

    /** RaceOverwrites.Code. */
    public enum Code {
        OK, UNAVAILABLE, TARGET_LOST, NEEDS_MARK, OUT_OF_REACH, WRONG_POWER, CORPSE_LIMIT, PVP_OFF, IMMUNE, NO_CHANGE,
        OWNED_RECORD, PROTECTED, NOT_ENOUGH_SOULS, QUOTE_CHANGED
    }

    /** What the page asks the server to write; RaceJobs.Edit's six kinds. */
    public sealed interface Edit permits Train, Swap, Suppress, RestoreTraining, RestoreRace, RestoreWeakness {}

    /** A training value written as an absolute value; powerId, slot and ability name what the page showed. */
    public record Train(Operation operation, ResourceLocation powerId, int slot, String ability, Map<Field, Double> values)
            implements Edit {
        public Train {
            values = Map.copyOf(values);
        }
    }

    /**
     * A change of race: a power it holds now (null for a human), the one wanted (null for a human), how it starts, whether
     * it lasts though he writes it in his own Dark Dimension, and whether only that power goes and nothing comes.
     */
    public record Swap(@Nullable ResourceLocation expected, @Nullable ResourceLocation destination, boolean fullVampire,
            int pillarStage, int mode, boolean permanent, boolean alone) implements Edit {}

    /** One of its weaknesses taken away to a grade (the core's C13); {@code permanent} as for {@link Swap}. */
    public record Suppress(ResourceLocation weakness, ResourceLocation grade, boolean permanent) implements Edit {}

    public record RestoreTraining(Operation operation) implements Edit {}

    public record RestoreRace() implements Edit {}

    public record RestoreWeakness(ResourceLocation weakness) implements Edit {}

    /** A training kept aside (the reader's own archive). */
    public record Archive(ResourceLocation power, Map<Field, Double> values) {}

    public record Grade(ResourceLocation id, Component name) {}

    /** A weakness it has: its name and grades as the core or the add-on registered them, the grade taken (or null). */
    public record Weakness(ResourceLocation id, Component name, List<Grade> grades, @Nullable ResourceLocation current) {}

    /** StandTraining.resolve: the resolve level now and the gauge in percent. */
    public record Resolve(int level, double gaugePercent) {}

    /** A move with a training cap: its moveset key, the key its training is written under, its name and percent. */
    public record Skill(String ability, String trainingKey, Component name, double percent, boolean writable) {}

    /** An occupied Stand slot: its core slot number, the Stand, its experience, resolve and moves. */
    public record StandSlot(int slot, ResourceLocation power, int xp, @Nullable Resolve resolve, List<Skill> skills) {}

    /**
     * TargetData: everything the page shows of one target. {@code current} is its main power, {@code held} every one it
     * holds in the order it got them, {@code trainings} the values of those that have any, {@code along} what goes with one
     * it holds or comes with another.
     */
    public record Details(ResourceLocation current, List<ResourceLocation> held, List<ResourceLocation> destinations,
            List<Archive> archives, List<Weakness> weaknesses, List<Edit> restores,
            Map<ResourceLocation, Map<Field, Double>> trainings, Map<ResourceLocation, List<ResourceLocation>> along,
            List<StandSlot> stands) {
        public static final Details EMPTY = new Details(HUMAN, List.of(), List.of(), List.of(), List.of(), List.of(),
                Map.of(), Map.of(), List.of());

        /** The powers with a training, in the order it got them. */
        public List<ResourceLocation> trained() {
            return held.stream().filter(trainings::containsKey).toList();
        }

        public Map<Field, Double> training(ResourceLocation power) {
            return trainings.getOrDefault(power, Map.of());
        }

        public boolean archived(ResourceLocation power) {
            return archives.stream().anyMatch(a -> a.power().equals(power));
        }
    }

    /** A quote for the page's target, or the answer to a write on it (RaceOverwritePayloads.Status). */
    public record Quote(Phase phase, Code code, long souls, boolean affordable, boolean archived, boolean beneficial,
            Map<Field, Double> values) {
        public Quote {
            values = Map.copyOf(values);
        }
    }

    /** The operation that writes a training, by the fields it reports; null when there is none to write. */
    @Nullable
    public static Operation trainingOperation(Map<Field, Double> training) {
        if (training.containsKey(Field.STRENGTH)) {
            return Operation.HAMON;
        }
        if (training.containsKey(Field.LESSON)) {
            return Operation.SPIN;
        }
        if (training.containsKey(Field.FULL_POWER)) {
            return Operation.VAMPIRE;
        }
        if (training.containsKey(Field.STAGE)) {
            return Operation.PILLARMAN_STAGE;
        }
        return null;
    }

    /**
     * The training order for one power it holds from the values chosen; null when nothing would change. A Pillar Man's
     * stage carries its mode from stage 3 up; a mode alone is its own operation.
     */
    @Nullable
    public static Train trainingOrder(Details details, ResourceLocation power, Map<Field, Double> chosen) {
        Map<Field, Double> now = details.training(power);
        Operation op = trainingOperation(now);
        if (op == null) {
            return null;
        }
        if (op == Operation.PILLARMAN_STAGE) {
            double stage = chosen.getOrDefault(Field.STAGE, now.getOrDefault(Field.STAGE, 1.0));
            double mode = chosen.getOrDefault(Field.MODE, now.getOrDefault(Field.MODE, 0.0));
            boolean stageChanged = stage != now.getOrDefault(Field.STAGE, 1.0);
            boolean modeChanged = mode != now.getOrDefault(Field.MODE, 0.0);
            if (stageChanged) {
                Map<Field, Double> values = new EnumMap<>(Field.class);
                values.put(Field.STAGE, stage);
                if (stage >= 3) {
                    values.put(Field.MODE, mode);
                }
                return new Train(Operation.PILLARMAN_STAGE, power, 0, "", values);
            }
            return modeChanged && stage >= 3 ? new Train(Operation.PILLARMAN_MODE, power, 0, "",
                    Map.of(Field.MODE, mode)) : null;
        }
        Map<Field, Double> values = new EnumMap<>(Field.class);
        boolean changed = false;
        for (Field f : op.fields) {
            double was = now.getOrDefault(f, (double) f.min);
            double v = chosen.getOrDefault(f, was);
            changed |= v != was;
            values.put(f, v);
        }
        return changed ? new Train(op, power, 0, "", values) : null;
    }

    /** A Stand order on a slot: the slot's Stand and number, the move's training key for a move's training. */
    public static Train standOrder(StandSlot slot, Operation op, @Nullable Skill skill, double value) {
        Field field = op.fields.iterator().next();
        return new Train(op, slot.power(), slot.slot(), op == Operation.STAND_ABILITY && skill != null
                ? skill.trainingKey() : "", Map.of(field, value));
    }

    /**
     * A change of race to {@code destination} starting as chosen: a full vampire only for a vampire, a Pillar Man's
     * stage only for one, a mode for the Ultimate Lifeform or a Pillar Man from stage 3 (RaceChange.Order's rule).
     */
    public static Swap swap(Details details, ResourceLocation destination, boolean fullVampire, int pillarStage,
            int mode, boolean permanent) {
        boolean vampire = VAMPIRE.equals(destination);
        boolean pillar = PILLAR.equals(destination);
        int stage = pillar ? Math.max(1, Math.min(4, pillarStage)) : 1;
        boolean moded = ULTIMATE.equals(destination) || pillar && stage >= 3;
        return new Swap(HUMAN.equals(details.current()) ? null : details.current(),
                HUMAN.equals(destination) ? null : destination, vampire && fullVampire, stage,
                moded ? Math.max(0, Math.min(3, mode)) : 0, permanent, false);
    }

    /** Takes one power it holds and leaves the others. */
    public static Swap taking(ResourceLocation power, boolean permanent) {
        return new Swap(power, null, false, 1, 0, permanent, true);
    }
}
