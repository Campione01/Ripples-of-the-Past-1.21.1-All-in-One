package rotp.addons.twoh.overwrite.race;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** Absolute requested values; powerId, slot and ability identify what the player saw in the preview. */
public record RaceOrder(Operation operation, ResourceLocation powerId, int slot, String ability,
        Map<Field, Double> values) {
    public RaceOrder {
        Objects.requireNonNull(operation);
        Objects.requireNonNull(ability);
        values = Map.copyOf(values);
        if (!(operation.fields.equals(values.keySet()) || operation == Operation.PILLARMAN_STAGE
                && values.keySet().equals(Set.of(Field.STAGE, Field.MODE))) || slot < 0 || ability.length() > 512
                || (!operation.trait() && powerId == null)
                || values.entrySet().stream().anyMatch(entry -> !entry.getKey().accepts(entry.getValue()))) {
            throw new IllegalArgumentException("Invalid race overwrite order");
        }
    }

    public enum Operation {
        HAMON("race_training/hamon", Field.BREATHING, Field.STRENGTH, Field.CONTROL),
        SPIN("race_training/spin_lesson", Field.LESSON),
        VAMPIRE("race_training/vampire_full_power", Field.FULL_POWER),
        PILLARMAN_STAGE("race_training/pillarman_stage", Field.STAGE),
        PILLARMAN_MODE("race_training/pillarman_mode", Field.MODE),
        SUNLIGHT("race_trait/sunlight"), HAMON_HALF("race_trait/hamon"),
        STAND_XP("stand_training/xp", Field.XP), STAND_ABILITY("stand_training/ability", Field.TRAINING),
        STAND_RESOLVE("stand_training/resolve", Field.RESOLVE);

        private final ResourceLocation id;
        private final Set<Field> fields;

        Operation(String path, Field... fields) {
            id = TheWorldOverHeavenAddon.id(path);
            this.fields = Set.of(fields);
        }

        public ResourceLocation id() { return id; }
        public boolean trait() { return fields.isEmpty(); }
        public boolean stand() { return this == STAND_XP || this == STAND_ABILITY || this == STAND_RESOLVE; }
    }

    public enum Field {
        BREATHING(0, 100, "race_training/hamon_breathing"),
        STRENGTH(0, 60, "race_training/hamon_strength"), CONTROL(0, 60, "race_training/hamon_control"),
        LESSON(1, 5, "race_training/spin_lesson"), FULL_POWER(0, 1, "race_training/vampire_full_power"),
        STAGE(1, 4, "race_training/pillarman_stage"), MODE(0, 3, "race_training/pillarman_mode"),
        XP(0, Integer.MAX_VALUE, "stand_training/xp"), TRAINING(0, 100, "stand_training/ability"),
        RESOLVE(0, 100, "stand_training/resolve");

        private final int min;
        private final int max;
        private final ResourceLocation limit;

        Field(int min, int max, String limit) {
            this.min = min;
            this.max = max;
            this.limit = TheWorldOverHeavenAddon.id(limit);
        }

        boolean accepts(double value) { return Double.isFinite(value) && value == Math.rint(value) && value >= min && value <= max; }
        ResourceLocation limit() { return limit; }
    }
}
