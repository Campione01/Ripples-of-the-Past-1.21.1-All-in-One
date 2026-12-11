package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;

public record MorphAbilitySpec(Type type, int slot, int cooldownTicks, JsonObject parameters) {
    public static final int PASSIVE = -1;

    public enum Type {
        EXPLODE, SHOOT_PROJECTILE, TELEPORT, SUMMON_FANGS, BEAM, SONIC_BOOM, AREA_EFFECT,
        ROAR, RAM, TOSS, LEAP, DASH, SELF_EFFECT, PLAY_DEAD, CLEAR_EFFECTS, SATURATE,
        LAY_ITEM, DIG, GRAZE, INK, PUFF, TONGUE, CALL_FRIENDS, INFECT;

        private final String key = name().toLowerCase(Locale.ROOT);
        private final ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_twoh", key);

        public ResourceLocation id() {
            return id;
        }

        ResourceLocation scopeId() {
            return id.withPrefix("morph_ability/");
        }

        public static Optional<Type> fromId(ResourceLocation id) {
            for (Type type : values()) {
                if (type.id.equals(id)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }

        public boolean passive() {
            return this == INFECT || this == TOSS;
        }
    }

    public MorphAbilitySpec {
        Objects.requireNonNull(type);
        parameters = Objects.requireNonNull(parameters).deepCopy();
        if (cooldownTicks < 0 || (type.passive() ? slot != PASSIVE : slot < 0 || slot > 1)) {
            throw new IllegalArgumentException("Invalid morph ability slot or cooldown");
        }
    }

    @Override
    public JsonObject parameters() {
        return parameters.deepCopy();
    }

    public String text(String key, String fallback) {
        return parameters.get(key) instanceof JsonPrimitive value && value.isString()
                ? value.getAsString() : fallback;
    }

    public boolean flag(String key, boolean fallback) {
        return parameters.get(key) instanceof JsonPrimitive value && value.isBoolean()
                ? value.getAsBoolean() : fallback;
    }

    public double number(String key, double fallback) {
        if (parameters.get(key) instanceof JsonPrimitive value && value.isNumber()) {
            double number = value.getAsDouble();
            if (Double.isFinite(number)) {
                return number;
            }
        }
        return fallback;
    }

    public int integer(String key, int fallback) {
        double number = number(key, fallback);
        return number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE && number == Math.rint(number)
                ? (int) number : fallback;
    }
}
